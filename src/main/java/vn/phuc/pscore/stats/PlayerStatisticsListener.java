
package vn.phuc.pscore.stats;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.economy.EconomyService;

import java.util.Objects;
import java.util.logging.Level;

public final class PlayerStatisticsListener implements Listener {

    private final PSCore plugin;
    private final EconomyService economy;
    private final StatisticsManager statistics;

    public PlayerStatisticsListener(
            PSCore plugin,
            EconomyService economy,
            StatisticsManager statistics
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.economy = Objects.requireNonNull(economy);
        this.statistics = Objects.requireNonNull(statistics);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        startSession(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        try {
            statistics.getPlaytimePersistence().stopSession(
                    event.getPlayer().getUniqueId()
            );
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not save playtime for "
                            + event.getPlayer().getName(),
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

            if (killer != null
                    && !killer.getUniqueId().equals(victim.getUniqueId())) {
                ensureStatistics(killer);
                statistics.recordKill(killer.getUniqueId());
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
     * Starts a session for players already online when the plugin is enabled.
     */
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

    private void ensureStatistics(Player player) {
        economy.getOrCreateAccount(
                player.getUniqueId(),
                player.getName()
        );

        statistics.getStatistics(player.getUniqueId());
    }

    private void logFailure(
            String message,
            RuntimeException exception
    ) {
        plugin.getLogger().log(
                Level.WARNING,
                message,
                exception
        );
    }
}
