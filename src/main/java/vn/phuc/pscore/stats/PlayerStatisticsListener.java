
package vn.phuc.pscore.stats;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.teleport.CombatLogDeathEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/** Tracks lifetime statistics and independent cluster statistics. */
public final class PlayerStatisticsListener implements Listener {

    private static final long ONE_SECOND_NANOS = 1_000_000_000L;
    private static final long CLUSTER_PLAYTIME_INTERVAL_TICKS = 20L;
    private static final long GLOBAL_PLAYTIME_CHECKPOINT_INTERVAL_TICKS = 20L * 60L;

    private final PSCore plugin;
    private final EconomyService economy;
    private final StatisticsManager statistics;
    private final ClusterStatisticsRepository clusterStatistics;

    private final Map<UUID, ClusterPlaytimeSession> clusterSessions =
            new HashMap<>();

    /**
     * Whole seconds remain here until the database transaction succeeds.
     * A temporary SQLite failure therefore cannot silently discard playtime.
     */
    private final Map<ClusterPlayerKey, Long> pendingClusterSeconds =
            new HashMap<>();

    private final BukkitTask clusterPlaytimeTask;
    private final BukkitTask globalPlaytimeCheckpointTask;

    public PlayerStatisticsListener(
            PSCore plugin,
            EconomyService economy,
            StatisticsManager statistics
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.economy = Objects.requireNonNull(economy, "economy");
        this.statistics = Objects.requireNonNull(statistics, "statistics");
        this.clusterStatistics = new ClusterStatisticsRepository(
                plugin.getDatabaseManager()
        );

        this.clusterPlaytimeTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::tickClusterPlaytime,
                CLUSTER_PLAYTIME_INTERVAL_TICKS,
                CLUSTER_PLAYTIME_INTERVAL_TICKS
        );

        this.globalPlaytimeCheckpointTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::checkpointGlobalPlaytime,
                GLOBAL_PLAYTIME_CHECKPOINT_INTERVAL_TICKS,
                GLOBAL_PLAYTIME_CHECKPOINT_INTERVAL_TICKS
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        startSession(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        try {
            statistics.getPlaytimePersistence().stopSession(playerId);
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not save lifetime playtime for " + player.getName(),
                    exception
            );
        }

        try {
            flushClusterSession(playerId, System.nanoTime());
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not save cluster playtime for " + player.getName()
                            + "; queued seconds will be retried while PSCore is running.",
                    exception
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        // Lifetime counters do not depend on cluster-stat writes succeeding.
        try {
            ensureStatistics(victim);
            statistics.recordDeath(victim.getUniqueId());
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not update lifetime death statistics for "
                            + victim.getName(),
                    exception
            );
        }

        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            try {
                ensureStatistics(killer);
                statistics.recordKill(killer.getUniqueId());
            } catch (RuntimeException exception) {
                logFailure(
                        "Could not update lifetime kill statistics for "
                                + killer.getName(),
                        exception
                );
            }
        } else {
            killer = null;
        }

        ClusterFeatureModule clusters = plugin.getFeature(
                ClusterFeatureModule.class
        );
        if (clusters == null) {
            return;
        }

        ClusterId victimCluster = clusters.getCluster(victim).orElse(null);
        if (victimCluster == null) {
            return;
        }

        try {
            clusterStatistics.recordDeath(
                    victimCluster.key(),
                    victim.getUniqueId()
            );

            if (killer != null
                    && clusters.getCluster(killer).orElse(null) == victimCluster) {
                clusterStatistics.recordKill(
                        victimCluster.key(),
                        killer.getUniqueId(),
                        victim.getUniqueId()
                );
            }
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not update cluster death/kill statistics for "
                            + victim.getName(),
                    exception
            );
        }
    }

    /**
     * CombatTagListener already updates lifetime counters before publishing
     * this event. This handler updates only cluster counters to avoid doubles.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCombatLogDeath(CombatLogDeathEvent event) {
        Location deathLocation = event.getDeathLocation();
        if (deathLocation == null || deathLocation.getWorld() == null) {
            return;
        }

        ClusterFeatureModule clusters = plugin.getFeature(
                ClusterFeatureModule.class
        );
        if (clusters == null) {
            return;
        }

        ClusterId deathCluster = clusterForWorld(clusters, deathLocation);
        if (deathCluster == null) {
            return;
        }

        try {
            clusterStatistics.recordDeath(
                    deathCluster.key(),
                    event.getVictimId()
            );
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not update cluster death statistics for combat-log victim "
                            + event.getVictimName(),
                    exception
            );
        }

        UUID killerId = event.getKillerId();
        if (killerId == null || killerId.equals(event.getVictimId())) {
            return;
        }

        ClusterId killerCluster = clusters.getCluster(killerId).orElse(null);
        if (killerCluster != deathCluster) {
            return;
        }

        try {
            clusterStatistics.recordKill(
                    deathCluster.key(),
                    killerId,
                    event.getVictimId()
            );
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not update cluster kill statistics for combat-log victim "
                            + event.getVictimName(),
                    exception
            );
        }
    }

    private ClusterId clusterForWorld(
            ClusterFeatureModule clusters,
            Location location
    ) {
        for (ClusterId cluster : ClusterId.values()) {
            if (clusters.isWorldAllowed(cluster, location.getWorld())) {
                return cluster;
            }
        }
        return null;
    }

    /** Saves online lifetime playtime once per minute. */
    private void checkpointGlobalPlaytime() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                statistics.getPlaytimePersistence().checkpoint(
                        player.getUniqueId()
                );
            } catch (RuntimeException exception) {
                logFailure(
                        "Could not checkpoint playtime for " + player.getName(),
                        exception
                );
            }
        }
    }

    /** Starts the legacy all-cluster statistics session for this player. */
    public void startSession(Player player) {
        try {
            ensureStatistics(player);
            statistics.getPlaytimePersistence().startSession(
                    player.getUniqueId()
            );
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not start statistics session for "
                            + player.getName(),
                    exception
            );
        }
    }

    /** Samples active cluster membership once per second. */
    private void tickClusterPlaytime() {
        ClusterFeatureModule clusters = plugin.getFeature(
                ClusterFeatureModule.class
        );
        if (clusters == null) {
            return;
        }

        long now = System.nanoTime();
        Set<UUID> onlineIds = new HashSet<>();

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID playerId = player.getUniqueId();
            onlineIds.add(playerId);

            ClusterId activeCluster = clusters.getCluster(player).orElse(null);
            ClusterPlaytimeSession session = clusterSessions.get(playerId);

            if (activeCluster == null) {
                if (session != null) {
                    accrue(session, now);
                    queueWholeSeconds(playerId, session);
                    clusterSessions.remove(playerId);
                }
                continue;
            }

            if (session == null) {
                clusterSessions.put(
                        playerId,
                        new ClusterPlaytimeSession(activeCluster, now)
                );
                continue;
            }

            accrue(session, now);

            if (session.cluster() != activeCluster) {
                queueWholeSeconds(playerId, session);
                clusterSessions.put(
                        playerId,
                        new ClusterPlaytimeSession(activeCluster, now)
                );
                continue;
            }

            queueWholeSeconds(playerId, session);
        }

        // Recover sessions if a disconnect skipped PlayerQuitEvent.
        for (UUID playerId : new ArrayList<>(clusterSessions.keySet())) {
            if (onlineIds.contains(playerId)) {
                continue;
            }

            ClusterPlaytimeSession session = clusterSessions.remove(playerId);
            if (session != null) {
                accrue(session, now);
                queueWholeSeconds(playerId, session);
            }
        }

        persistPendingClusterPlaytime();
    }

    private void flushClusterSession(UUID playerId, long now) {
        ClusterPlaytimeSession session = clusterSessions.remove(playerId);
        if (session != null) {
            accrue(session, now);
            queueWholeSeconds(playerId, session);
        }
        persistPendingClusterPlaytime();
    }

    private void accrue(ClusterPlaytimeSession session, long now) {
        long elapsed = Math.max(0L, now - session.lastSampleNanos());
        session.addPendingNanos(elapsed);
        session.setLastSampleNanos(now);
    }

    /** Moves whole seconds to a retry queue while retaining the fractional second. */
    private void queueWholeSeconds(
            UUID playerId,
            ClusterPlaytimeSession session
    ) {
        long seconds = session.pendingNanos() / ONE_SECOND_NANOS;
        if (seconds <= 0L) {
            return;
        }

        ClusterPlayerKey key = new ClusterPlayerKey(
                session.cluster().key(),
                playerId
        );

        pendingClusterSeconds.merge(key, seconds, Math::addExact);

        session.setPendingNanos(
                session.pendingNanos() - seconds * ONE_SECOND_NANOS
        );
    }

    /** Clears the retry queue only after the batch transaction succeeds. */
    private void persistPendingClusterPlaytime() {
        if (pendingClusterSeconds.isEmpty()) {
            return;
        }

        List<ClusterStatisticsRepository.PlaytimeUpdate> updates =
                new ArrayList<>(pendingClusterSeconds.size());

        pendingClusterSeconds.forEach((key, seconds) ->
                updates.add(new ClusterStatisticsRepository.PlaytimeUpdate(
                        key.clusterId(),
                        key.playerId(),
                        seconds
                ))
        );

        try {
            clusterStatistics.addPlaytimeBatch(updates);
            pendingClusterSeconds.clear();
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not persist cluster playtime batch; "
                            + pendingClusterSeconds.size()
                            + " player update(s) remain queued for retry.",
                    exception
            );
        }
    }

    private void ensureStatistics(Player player) {
        economy.getOrCreateAccount(
                player.getUniqueId(),
                player.getName()
        );
        statistics.getStatistics(player.getUniqueId());
    }

    private void logFailure(String message, RuntimeException exception) {
        plugin.getLogger().log(Level.WARNING, message, exception);
    }

    private record ClusterPlayerKey(String clusterId, UUID playerId) { }

    private static final class ClusterPlaytimeSession {
        private final ClusterId cluster;
        private long lastSampleNanos;
        private long pendingNanos;

        private ClusterPlaytimeSession(ClusterId cluster, long startedAtNanos) {
            this.cluster = Objects.requireNonNull(cluster, "cluster");
            this.lastSampleNanos = startedAtNanos;
        }

        private ClusterId cluster() {
            return cluster;
        }

        private long lastSampleNanos() {
            return lastSampleNanos;
        }

        private void setLastSampleNanos(long lastSampleNanos) {
            this.lastSampleNanos = lastSampleNanos;
        }

        private long pendingNanos() {
            return pendingNanos;
        }

        private void addPendingNanos(long value) {
            pendingNanos = Math.addExact(pendingNanos, value);
        }

        private void setPendingNanos(long pendingNanos) {
            this.pendingNanos = pendingNanos;
        }
    }
}
