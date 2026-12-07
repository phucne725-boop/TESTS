package vn.phuc.pscore.settings;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.Set;

public final class MobSpawnSettingsListener implements Listener {

    private static final Set<String> MANAGED_SPAWN_REASONS = Set.of(
            "NATURAL",
            "CHUNK_GEN",
            "SPAWNER",
            "REINFORCEMENTS",
            "RAID",
            "PATROL",
            "VILLAGE_INVASION",
            "TRIAL_SPAWNER",
            "SPAWNER_EGG"
    );

    private final SettingsService settingsService;
    private final double activationRadius;
    private final double activationRadiusSquared;

    public MobSpawnSettingsListener(
            SettingsService settingsService,
            int activationRadius
    ) {
        this.settingsService = Objects.requireNonNull(
                settingsService,
                "settingsService"
        );

        int safeRadius = Math.max(
                8,
                Math.min(256, activationRadius)
        );

        this.activationRadius = safeRadius;
        this.activationRadiusSquared =
                (double) safeRadius * safeRadius;
    }

    /**
     * Checks both hands so a disabled Spawn Egg cannot bypass
     * the player's individual egg rules by being held offhand.
     */
    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onSpawnEggUse(PlayerInteractEvent event) {
        Action action = event.getAction();

        if (action != Action.RIGHT_CLICK_AIR
                && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        ItemStack item = event.getItem();

        if (item == null || item.getType().isAir()) {
            return;
        }

        Material material = item.getType();

        if (!material.name().endsWith("_SPAWN_EGG")) {
            return;
        }

        Player player = event.getPlayer();

        PlayerSettings settings =
                settingsService.get(player.getUniqueId());

        if (settings.isSpawnEggDisabled(material.name())) {
            event.setCancelled(true);

            player.sendMessage(
                    "§cBạn đã chặn loại Spawn Egg này trong cài đặt."
            );

            return;
        }

        if (!hasEnabledPlayerNearby(player.getLocation())) {
            event.setCancelled(true);

            player.sendMessage(
                    "§cKhông có người chơi nào gần đây bật sinh mob."
            );
        }
    }

    /**
     * A managed mob spawn is allowed when at least one player
     * within the configured radius has mob spawning enabled.
     */
    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        String reason = event.getSpawnReason().name();

        if (!MANAGED_SPAWN_REASONS.contains(reason)) {
            return;
        }

        if (!hasEnabledPlayerNearby(event.getLocation())) {
            event.setCancelled(true);
        }
    }

    private boolean hasEnabledPlayerNearby(Location location) {
        if (location == null) {
            return false;
        }

        World world = location.getWorld();

        if (world == null) {
            return false;
        }

        for (Player player : world.getPlayers()) {
            if (player.getLocation().distanceSquared(location)
                    > activationRadiusSquared) {
                continue;
            }

            if (settingsService.isMobSpawningEnabled(
                    player.getUniqueId()
            )) {
                return true;
            }
        }

        return false;
    }

    public int getActivationRadius() {
        return (int) activationRadius;
    }
}
