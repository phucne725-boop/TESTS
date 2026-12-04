package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import vn.phuc.pscore.PSCore;

public final class TeleportListener
        implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private TeleportCountdownService countdownService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        this.countdownService = new TeleportCountdownService(plugin);

        Bukkit.getPluginManager().registerEvents(
                this,
                plugin
        );
    }

    public TeleportCountdownService getCountdownService() {
        if (countdownService == null) {
            throw new IllegalStateException(
                    "TeleportListener has not been enabled."
            );
        }

        return countdownService;
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onMove(PlayerMoveEvent event) {
        if (!plugin.getConfig().getBoolean(
                "teleport.cancel-on-movement",
                true
        )) {
            return;
        }

        Player player = event.getPlayer();

        if (!countdownService.isPending(
                player.getUniqueId()
        )) {
            return;
        }

        Location from = event.getFrom();
        Location to = event.getTo();

        if (to == null) {
            return;
        }

        boolean changedWorld =
                from.getWorld() != to.getWorld();

        boolean changedPosition = !changedWorld
                && from.distanceSquared(to) > 0.0001;

        if (changedWorld || changedPosition) {
            countdownService.cancel(
                    player,
                    "Bạn đã di chuyển khỏi vị trí ban đầu."
            );
        }
    }

    @EventHandler(
            priority = EventPriority.MONITOR
    )
    public void onDeath(PlayerDeathEvent event) {
        countdownService.cancel(
                event.getEntity().getUniqueId()
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        countdownService.cancel(
                event.getPlayer().getUniqueId()
        );
    }

    @Override
    public void disable() {
        if (countdownService != null) {
            countdownService.shutdown();
            countdownService = null;
        }

        plugin = null;
    }
                }
