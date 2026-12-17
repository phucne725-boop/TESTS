package vn.phuc.pscore.scoreboard;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Locale;

/** Owns the sidebar update loop, Tab TPS footer and player lifecycle. */
public final class ScoreboardListener
        implements PSCore.FeatureModule, Listener {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private PSCore plugin;
    private ScoreboardRenderer renderer;
    private BukkitTask updateTask;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;

        RoleDisplayService roleDisplay =
                plugin.requireFeature(RoleDisplayService.class);

        renderer = new ScoreboardRenderer(
                plugin,
                roleDisplay
        );

        Bukkit.getPluginManager().registerEvents(
                this,
                plugin
        );

        long interval = plugin.getConfig().getLong(
                "scoreboard.update-interval-ticks",
                20L
        );

        interval = Math.max(
                1L,
                Math.min(interval, 1_200L)
        );

        long updateInterval = interval;

        updateTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::updateOnlinePlayers,
                1L,
                updateInterval
        );

        for (Player player : Bukkit.getOnlinePlayers()) {
            renderer.render(player);
            updateTab(player);
        }
    }

    private void updateOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            renderer.render(player);
            updateTab(player);
        }
    }

    private void updateTab(Player player) {
        double tps = 20.0;

        try {
            double[] values = Bukkit.getServer().getTPS();

            if (values.length > 0) {
                tps = Math.max(
                        0.0,
                        Math.min(20.0, values[0])
                );
            }
        } catch (RuntimeException ignored) {
            // Keep a stable Tab header if a server implementation lacks TPS data.
        }

        String header =
                "§b§lPS-Smp ☺\n"
                        + "§7Chào mừng đến với PhutSmileSmp";

        String footer =
                "§7Người chơi: §f"
                        + Bukkit.getOnlinePlayers().size()
                        + "§8/§f"
                        + Bukkit.getMaxPlayers()
                        + "\n§7TPS: "
                        + tpsColor(tps)
                        + String.format(Locale.ROOT, "%.1f", tps);

        player.sendPlayerListHeaderAndFooter(
                LEGACY.deserialize(header),
                LEGACY.deserialize(footer)
        );
    }

    private String tpsColor(double tps) {
        if (tps >= 18.0) {
            return "§a";
        }

        if (tps >= 15.0) {
            return "§e";
        }

        return "§c";
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            renderer.render(event.getPlayer());
            updateTab(event.getPlayer());
        });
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
                    player.setScoreboard(
                            manager.getMainScoreboard()
                    );

                    player.sendPlayerListHeaderAndFooter(
                            LEGACY.deserialize(""),
                            LEGACY.deserialize("")
                    );
                }
            }
        }

        plugin = null;
    }
    }
