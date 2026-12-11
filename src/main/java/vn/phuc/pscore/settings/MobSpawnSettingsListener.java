package vn.phuc.pscore.settings;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.PSCore;

import java.util.Objects;
import java.util.Set;

public final class MobSpawnSettingsListener implements Listener {

    private static final Set<String> AREA_CONTROLLED_REASONS = Set.of(
            "NATURAL",
            "CHUNK_GEN",
            "JOCKEY",
            "REINFORCEMENTS",
            "PATROL",
            "RAID",
            "VILLAGE_INVASION",
            "TRIAL_SPAWNER"
    );

    private final SettingsService settingsService;
    private final int activationRadius;
    private final double activationRadiusSquared;

    public MobSpawnSettingsListener(
            PSCore plugin,
            SettingsService settingsService,
            int activationRadius
    ) {
        Objects.requireNonNull(plugin, "plugin");

        this.settingsService = Objects.requireNonNull(
                settingsService,
                "settingsService"
        );

        this.activationRadius = Math.max(
                8,
                Math.min(256, activationRadius)
        );

        this.activationRadiusSquared =
                (double) this.activationRadius * this.activationRadius;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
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

        if (settingsService.isSpawnEggAllowed(
                player.getUniqueId(),
                material.name()
        )) {
            return;
        }

        event.setCancelled(true);

        player.sendMessage(
                "§cBạn đã chặn loại Spawn Egg này trong cài đặt Mob Eggs."
        );
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!AREA_CONTROLLED_REASONS.contains(
                event.getSpawnReason().name()
        )) {
            return;
        }

        boolean hostile = event.getEntity() instanceof Enemy;

        if (!hasNearbyPlayerAllowingSpawn(
                event.getLocation(),
                hostile
        )) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawnerSpawn(SpawnerSpawnEvent event) {
        boolean hostile = event.getEntity() instanceof Enemy;

        if (!hasNearbyPlayerAllowingSpawn(
                event.getLocation(),
                hostile
        )) {
            event.setCancelled(true);
        }
    }

    private boolean hasNearbyPlayerAllowingSpawn(
            Location location,
            boolean hostileMob
    ) {
        if (location == null || location.getWorld() == null) {
            return false;
        }

        for (Player player : location.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(location)
                    > activationRadiusSquared) {
                continue;
            }

            if (settingsService.allowsNaturalMobSpawn(
                    player.getUniqueId(),
                    hostileMob
            )) {
                return true;
            }
        }

        return false;
    }

    public int getActivationRadius() {
        return activationRadius;
    }
    }
