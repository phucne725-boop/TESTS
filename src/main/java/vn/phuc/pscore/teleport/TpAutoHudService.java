package vn.phuc.pscore.teleport;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class TpAutoHudService implements Listener {

    private final PSCore plugin;
    private final TeleportRequestManager requestManager;
    private final TeleportCountdownService countdownService;

    private final Set<UUID> displayed = new HashSet<>();

    private BukkitTask task;

    public TpAutoHudService(
            PSCore plugin,
            TeleportRequestManager requestManager,
            TeleportCountdownService countdownService
    ) {
        this.plugin = plugin;
        this.requestManager = requestManager;
        this.countdownService = countdownService;
    }

    public void start() {
        if (task != null) {
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, plugin);

        task = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::refresh,
                1L,
                10L
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        displayed.remove(event.getPlayer().getUniqueId());
    }

    private void refresh() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID playerId = player.getUniqueId();

            if (countdownService.isPending(playerId)) {
                continue;
            }

            if (requestManager.isAutoAcceptEnabled(playerId)) {
                player.sendActionBar(TpAutoHudText.enabled());
                displayed.add(playerId);

            } else if (displayed.remove(playerId)) {
                player.sendActionBar(Component.empty());
            }
        }
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }

        for (UUID playerId : displayed) {
            Player player = Bukkit.getPlayer(playerId);

            if (player != null && player.isOnline()) {
                player.sendActionBar(Component.empty());
            }
        }

        displayed.clear();
    }
}
