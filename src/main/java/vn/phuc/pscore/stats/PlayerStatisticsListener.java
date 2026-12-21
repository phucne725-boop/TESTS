
package vn.phuc.pscore.stats;

import org.bukkit.Bukkit;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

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

        // The Cluster module is loaded immediately after this listener is
        // registered. The first scheduled sample runs after module startup.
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
        try {
            statistics.getPlaytimePersistence().stopSession(
                    player.getUniqueId()
            );
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not save playtime for " + player.getName(),
                    exception
            );
        }

        try {
            flushClusterSession(player.getUniqueId(), System.nanoTime());
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not save cluster playtime for " + player.getName(),
                    exception
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        try {
            ensureStatistics(victim);
            statistics.recordDeath(victim.getUniqueId());

            Player killer = victim.getKiller();
            if (killer == null
                    || killer.getUniqueId().equals(victim.getUniqueId())) {
                return;
            }

            ensureStatistics(killer);
            statistics.recordKill(killer.getUniqueId());

            ClusterFeatureModule clusters = plugin.getFeature(
                    ClusterFeatureModule.class
            );
            if (clusters == null) {
                return;
            }

            ClusterId killerCluster = clusters.getCluster(killer).orElse(null);
            ClusterId victimCluster = clusters.getCluster(victim).orElse(null);
            if (killerCluster != null && killerCluster == victimCluster) {
                clusterStatistics.recordKill(
                        killerCluster.key(),
                        killer.getUniqueId(),
                        victim.getUniqueId()
                );
            }
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not update death/kill statistics for "
                            + victim.getName(),
                    exception
            );
        }
    }

    /**
     * Saves online lifetime playtime once per minute. Previously the global
     * counter was written mainly on quit or clean shutdown, so a crash could
     * lose the uncheckpointed part of a long session.
     */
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

    /**
     * Samples active cluster membership once per second. Auth Lobby time is not
     * counted, and switching clusters changes which independent counter grows.
     */
    private void tickClusterPlaytime() {
        if (plugin == null) {
            return;
        }

        ClusterFeatureModule clusters = plugin.getFeature(
                ClusterFeatureModule.class
        );
        if (clusters == null) {
            return;
        }

        long now = System.nanoTime();
        List<ClusterStatisticsRepository.PlaytimeUpdate> updates =
                new ArrayList<>();
        Set<UUID> onlineIds = new HashSet<>();

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID playerId = player.getUniqueId();
            onlineIds.add(playerId);
            ClusterId activeCluster = clusters.getCluster(player).orElse(null);
            ClusterPlaytimeSession session = clusterSessions.get(playerId);

            if (activeCluster == null) {
                if (session != null) {
                    accrue(session, now);
                    appendWholeSeconds(updates, playerId, session);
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
                appendWholeSeconds(updates, playerId, session);
                clusterSessions.put(
                        playerId,
                        new ClusterPlaytimeSession(activeCluster, now)
                );
                continue;
            }

            appendWholeSeconds(updates, playerId, session);
        }

        // A quit or disconnect event can be missed during an abrupt kick. Flush
        // any stale session before dropping it from the in-memory tracker.
        for (UUID playerId : new ArrayList<>(clusterSessions.keySet())) {
            if (onlineIds.contains(playerId)) {
                continue;
            }
            ClusterPlaytimeSession session = clusterSessions.remove(playerId);
            if (session != null) {
                appendWholeSeconds(updates, playerId, session);
            }
        }

        if (!updates.isEmpty()) {
            try {
                clusterStatistics.addPlaytimeBatch(updates);
            } catch (RuntimeException exception) {
                logFailure(
                        "Could not persist cluster playtime batch",
                        exception
                );
            }
        }
    }

    private void flushClusterSession(UUID playerId, long now) {
        ClusterPlaytimeSession session = clusterSessions.remove(playerId);
        if (session == null) {
            return;
        }
        accrue(session, now);
        List<ClusterStatisticsRepository.PlaytimeUpdate> updates =
                new ArrayList<>(1);
        appendWholeSeconds(updates, playerId, session);
        if (!updates.isEmpty()) {
            clusterStatistics.addPlaytimeBatch(updates);
        }
    }

    private void accrue(ClusterPlaytimeSession session, long now) {
        long elapsed = Math.max(0L, now - session.lastSampleNanos());
        session.addPendingNanos(elapsed);
        session.setLastSampleNanos(now);
    }

    private void appendWholeSeconds(
            List<ClusterStatisticsRepository.PlaytimeUpdate> updates,
            UUID playerId,
            ClusterPlaytimeSession session
    ) {
        long seconds = session.pendingNanos() / ONE_SECOND_NANOS;
        if (seconds <= 0) {
            return;
        }
        updates.add(new ClusterStatisticsRepository.PlaytimeUpdate(
                session.cluster().key(),
                playerId,
                seconds
        ));
        session.setPendingNanos(
                session.pendingNanos() - seconds * ONE_SECOND_NANOS
        );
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
