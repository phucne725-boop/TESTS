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
import vn.phuc.pscore.settings.RespawnPreferenceService;
import vn.phuc.pscore.settings.RespawnSettingFeatureModule;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.spawn.SpawnFeatureModule;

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
        countdownService.cancel(
                event.getEntity().getUniqueId()
        );
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        if (plugin == null) {
            return;
        }

        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        /*
         * Per-player choice has priority over the server-wide Death RTP setting.
         */
        RespawnSettingFeatureModule preferenceModule =
                plugin.getFeature(RespawnSettingFeatureModule.class);

        if (preferenceModule != null) {
            RespawnPreferenceService preferenceService =
                    preferenceModule.getPreferenceService();

            if (preferenceService.isSpawnEnabled(playerId)) {
                SpawnFeatureModule spawnModule =
                        plugin.getFeature(SpawnFeatureModule.class);

                if (spawnModule != null) {
                    event.setRespawnLocation(
                            spawnModule.getSpawnService().getSpawnLocation()
                    );

                    sendRespawnNotice(playerId, true);
                    return;
                }

                plugin.getLogger().warning(
                        "Player selected Spawn respawn, but Spawn module is unavailable."
                );
            }
        }

        DeathRtpSettings settings =
                DeathRtpSettings.from(plugin.getConfig());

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

        RtpCommand rtpCommand =
                plugin.getFeature(RtpCommand.class);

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
                    "Death RTP failed for " + player.getName()
                            + ": " + exception.getMessage()
            );
            return;
        }

        if (destination.isEmpty()) {
            plugin.getLogger().warning(
                    "Death RTP found no safe destination for "
                            + player.getName()
                            + "; keeping the normal respawn location."
            );
            return;
        }

        event.setRespawnLocation(destination.get());
        sendRespawnNotice(playerId, false);
    }

    private void sendRespawnNotice(
            UUID playerId,
            boolean atSpawn
    ) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = Bukkit.getPlayer(playerId);

            if (player == null || !player.isOnline()) {
                return;
            }

            player.sendMessage(
                    atSpawn
                            ? "§aBạn đã hồi sinh tại Spawn theo cài đặt cá nhân."
                            : "§aBạn đã được đưa đến một vị trí ngẫu nhiên sau khi hồi sinh."
            );

            plugin.getSoundService().play(
                    player,
                    atSpawn ? SoundCue.TELEPORT : SoundCue.RTP
            );
        });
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
