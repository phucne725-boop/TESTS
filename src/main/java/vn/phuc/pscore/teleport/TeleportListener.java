package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.Optional;
import java.util.UUID;

public final class TeleportListener
        implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private TeleportCountdownService countdownService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        this.countdownService = new TeleportCountdownService(plugin);

        Bukkit.getPluginManager().registerEvents(this, plugin);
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

        if (!countdownService.isPending(player.getUniqueId())) {
            return;
        }

        Location from = event.getFrom();
        Location to = event.getTo();

        if (to == null) {
            return;
        }

        boolean changedWorld = from.getWorld() != to.getWorld();

        boolean changedPosition = !changedWorld
                && from.distanceSquared(to) > 0.0001;

        if (changedWorld || changedPosition) {
            countdownService.cancel(
                    player,
                    "Bạn đã di chuyển khỏi vị trí ban đầu."
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        countdownService.cancel(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        if (plugin == null || !plugin.getConfig().getBoolean(
                "teleport.death-rtp.enabled",
                true
        )) {
            return;
        }

        DeathRtpSettings settings = DeathRtpSettings.from(
                plugin.getConfig()
        );

        if (!settings.enabled()) {
            return;
        }

        if (settings.onlyWhenNoBedOrAnchor()
                && (event.isBedSpawn() || event.isAnchorSpawn())) {
            return;
        }

        Location normalRespawn = event.getRespawnLocation();

        World respawnWorld = normalRespawn == null
                ? null
                : normalRespawn.getWorld();

        if (respawnWorld == null) {
            return;
        }

        RtpCommand rtpCommand = plugin.getFeature(RtpCommand.class);

        if (rtpCommand == null) {
            plugin.getLogger().warning(
                    "Death RTP skipped: RTP module is unavailable."
            );
            return;
        }

        Optional<Location> destination;

        try {
            destination = rtpCommand.getRtpService().findDeathDestination(
                    respawnWorld.getEnvironment(),
                    settings.sameEnvironment()
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Death RTP failed for " + event.getPlayer().getName()
                            + ": " + exception.getMessage()
            );
            return;
        }

        if (destination.isEmpty()) {
            plugin.getLogger().warning(
                    "Death RTP found no safe destination for "
                            + event.getPlayer().getName()
                            + "; keeping the normal respawn location."
            );
            return;
        }

        event.setRespawnLocation(destination.get());

        UUID playerId = event.getPlayer().getUniqueId();

        Bukkit.getScheduler().runTask(
                plugin,
                () -> {
                    Player player = Bukkit.getPlayer(playerId);

                    if (player == null || !player.isOnline()) {
                        return;
                    }

                    player.sendMessage(
                            "§aBạn đã được đưa đến một vị trí ngẫu nhiên sau khi hồi sinh."
                    );

                    plugin.getSoundService().play(
                            player,
                            SoundCue.RTP
                    );
                }
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        countdownService.cancel(event.getPlayer().getUniqueId());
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
