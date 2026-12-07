package vn.phuc.pscore.settings;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;

import java.util.Objects;
import java.util.Set;

/**
 * Enforces the three independent Mob Spawn settings:
 * All Mob Spawn, hostile mob spawning, and individual Spawn Egg rules.
 * Existing mobs are never removed or hidden by this listener.
 */
public final class MobSpawnSettingsListener implements Listener {

    /** Natural/world-generated spawn reasons controlled by area preferences. */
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

    private static final String PLAYER_PLACED_SPAWNER_KEY =
            "player_placed_spawner";

    private final SettingsService settingsService;
    private final int activationRadius;
    private final double activationRadiusSquared;
    private final NamespacedKey playerPlacedSpawnerKey;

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

        this.activationRadius = Math.max(8, Math.min(256, activationRadius));
        this.activationRadiusSquared =
                (double) this.activationRadius * this.activationRadius;
        this.playerPlacedSpawnerKey = new NamespacedKey(
                plugin,
                PLAYER_PLACED_SPAWNER_KEY
        );
    }

    /**
     * Spawn Eggs are controlled only by their individual egg switches.
     * They remain independent of All Mob Spawn and Monster.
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
        if (settingsService.isSpawnEggAllowed(
                player.getUniqueId(),
                material.name()
        )) {
            return;
        }

        event.setCancelled(true);
        player.sendMessage(
                "§cBạn đã chặn loại Spawn Egg này trong cài đặt."
        );
    }

    /**
     * For natural spawning, at least one nearby player must allow the relevant
     * category. BREEDING, BUILD_IRONGOLEM, BUILD_SNOWMAN, SPAWN_EGG, COMMAND,
     * and other player-created reasons are not included here.
     */
    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!AREA_CONTROLLED_REASONS.contains(
                event.getSpawnReason().name()
        )) {
            return;
        }

        boolean hostileMob = event.getEntity() instanceof Enemy;
        if (!hasNearbyPlayerAllowingSpawn(
                event.getLocation(),
                hostileMob
        )) {
            event.setCancelled(true);
        }
    }

    /**
     * Natural spawners obey the same area settings. Spawners placed by players
     * are marked in their tile-state PDC and intentionally remain exempt.
     */
    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onSpawnerSpawn(SpawnerSpawnEvent event) {
        CreatureSpawner spawner = event.getSpawner();
        if (spawner != null && isPlayerPlacedSpawner(spawner)) {
            return;
        }

        boolean hostileMob = event.getEntity() instanceof Enemy;
        if (!hasNearbyPlayerAllowingSpawn(
                event.getLocation(),
                hostileMob
        )) {
            event.setCancelled(true);
        }
    }

    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onSpawnerPlace(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() != Material.SPAWNER) {
            return;
        }

        BlockState state = event.getBlockPlaced().getState();
        if (!(state instanceof CreatureSpawner spawner)) {
            return;
        }

        spawner.getPersistentDataContainer().set(
                playerPlacedSpawnerKey,
                PersistentDataType.BYTE,
                (byte) 1
        );
        spawner.update(true);
    }

    private boolean isPlayerPlacedSpawner(CreatureSpawner spawner) {
        Byte marker = spawner.getPersistentDataContainer().get(
                playerPlacedSpawnerKey,
                PersistentDataType.BYTE
        );
        return marker != null && marker == (byte) 1;
    }

    /**
     * A natural spawn is allowed only when a player in the configured radius
     * has All Mob Spawn enabled; hostile monsters additionally require that
     * same player's Monster setting to be enabled.
     */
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

            PlayerSettings settings = settingsService.get(
                    player.getUniqueId()
            );

            if (!settings.mobSpawningEnabled()) {
                continue;
            }

            if (hostileMob && !settings.monsterSpawningEnabled()) {
                continue;
            }

            return true;
        }

        return false;
    }

    public int getActivationRadius() {
        return activationRadius;
    }
            }
