package vn.phuc.pscore.settings;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;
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

    public MobSpawnSettingsListener(
            SettingsService settingsService,
            int activationRadius
    ) {
        this.settingsService = Objects.requireNonNull(settingsService);
        this.activationRadius = Math.max(8, activationRadius);
    }

    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onSpawnEggUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Action action = event.getAction();

        if (action != Action.RIGHT_CLICK_AIR
                && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        ItemStack item = event.getItem();

        if (item == null || item.getType().isAir()) {
            return;
        }

        Material material = item.getType();

        if (!material.name().endsWith("_SPAWN_EGG")) {
            return;
        }

        if (settingsService.isSpawnEggAllowed(
                player.getUniqueId(),
                material.name()
        )) {
            return;
        }

        event.setCancelled(true);

        if (!settingsService.isMobSpawningEnabled(
                player.getUniqueId()
        )) {
            player.sendMessage(
                    "§cBạn đang tắt chức năng sinh mob."
            );
        } else {
            player.sendMessage(
                    "§cBạn đã chặn loại Spawn Egg này trong cài đặt."
            );
        }
    }

    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        String reason = event.getSpawnReason().name();

        if (!MANAGED_SPAWN_REASONS.contains(reason)) {
            return;
        }

        World world = event.getLocation().getWorld();

        if (world == null) {
            return;
        }

        double radiusSquared =
                activationRadius * activationRadius;

        boolean hasEnabledPlayer = false;

        for (Entity entity : world.getPlayers()) {
            if (!(entity instanceof Player player)) {
                continue;
            }

            if (player.getLocation().distanceSquared(
                    event.getLocation()
            ) > radiusSquared) {
                continue;
            }

            if (settingsService.isMobSpawningEnabled(
                    player.getUniqueId()
            )) {
                hasEnabledPlayer = true;
                break;
            }
        }

        if (!hasEnabledPlayer) {
            event.setCancelled(true);
        }
    }
}
