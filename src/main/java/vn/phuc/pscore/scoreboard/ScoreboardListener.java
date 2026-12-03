package vn.phuc.pscore.scoreboard;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

/** Owns the scoreboard update loop and player join/quit lifecycle. */
public final class ScoreboardListener implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private ScoreboardRenderer renderer;
    private BukkitTask updateTask;

    public ScoreboardListener() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        RoleDisplayService roleDisplay = plugin.requireFeature(
                RoleDisplayService.class
        );
        renderer = new ScoreboardRenderer(plugin, roleDisplay);

        Bukkit.getPluginManager().registerEvents(this, plugin);

        long interval = plugin.getConfig().getLong(
                "scoreboard.update-interval-ticks",
                20L
        );
        interval = Math.max(1L, Math.min(interval, 1_200L));
        long updateInterval = interval;

        updateTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::updateOnlinePlayers,
                1L,
                updateInterval
        );

        for (Player player : Bukkit.getOnlinePlayers()) {
            renderer.render(player);
        }
    }

    private void updateOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            renderer.render(player);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(
                plugin,
                () -> renderer.render(event.getPlayer())
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        renderer.clear(event.getPlayer());
    }

    @Override
    public void disable() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }

        if (renderer != null) {
            renderer.clearAll();
        }

        if (plugin != null) {
            var manager = Bukkit.getScoreboardManager();
            if (manager != null) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    player.setScoreboard(manager.getMainScoreboard());
                }
            }
        }
    }
}
