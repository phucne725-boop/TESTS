package vn.phuc.pscore.history;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.teleport.CombatLogDeathEvent;

import java.util.Objects;

public final class HistoryTrackingListener
        implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private HistoryService historyService;
    private HistoryMenuController menuController;

    public HistoryTrackingListener() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");

        historyService = new HistoryService(
                plugin.getDatabaseManager(),
                new SqliteHistoryRepository()
        );

        /*
         * Sell được khởi tạo trước FeatureModule nên có thể
         * nhận chung HistoryService tại đây.
         */
        plugin.getSellMenuController().setHistoryService(
                historyService
        );

        menuController = new HistoryMenuController(
                plugin,
                historyService
        );

        PluginCommand historyCommand = plugin.getCommand("history");

        if (historyCommand == null) {
            throw new IllegalStateException(
                    "Command 'history' is missing from plugin.yml."
            );
        }

        historyCommand.setExecutor(menuController);

        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(
                menuController,
                plugin
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        try {
            historyService.recordDeathAndKill(
                    victim.getUniqueId(),
                    victim.getName(),
                    killer == null ? null : killer.getUniqueId(),
                    killer == null ? null : killer.getName()
            );
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not save death/kill history for "
                            + victim.getName(),
                    exception
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCombatLogDeath(CombatLogDeathEvent event) {
        try {
            historyService.recordCombatLogDeath(
                    event.getVictimId(),
                    event.getVictimName(),
                    event.getKillerId(),
                    event.getKillerName()
            );
        } catch (RuntimeException exception) {
            logFailure(
                    "Could not save combat-log history for "
                            + event.getVictimName(),
                    exception
            );
        }
    }

    public HistoryService getHistoryService() {
        if (historyService == null) {
            throw new IllegalStateException(
                    "HistoryTrackingListener has not been enabled."
            );
        }

        return historyService;
    }

    private void logFailure(
            String message,
            RuntimeException exception
    ) {
        if (plugin != null) {
            plugin.getLogger().warning(
                    message + ": " + exception.getMessage()
            );
        }
    }

    @Override
    public void disable() {
        if (plugin != null
                && plugin.getSellMenuController() != null) {
            plugin.getSellMenuController().setHistoryService(null);
        }

        historyService = null;
        menuController = null;
        plugin = null;
    }
        }
