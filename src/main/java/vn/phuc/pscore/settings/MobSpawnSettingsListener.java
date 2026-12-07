package vn.phuc.pscore.settings;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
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
import java.util.UUID;

/**
 * Applies the per-player natural mob-spawn area and Spawn Egg preferences.
 * Existing entities are never removed by this listener.
 */
public final class MobSpawnSettingsListener implements Listener {

    /** Spawn reasons controlled by the area-wide Mob Spawn setting. */
    private static final Set<String> AREA_CONTROLLED_REASONS = Set.of(
            "NATURAL",
            "CHUNK_GEN",
            "JOCKEY",
            "REINFORCEMENTS",
            "PATROL",
            "RAID",
            "VILLAGE_INVASION"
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
     * Spawn Eggs are governed only by their individual egg setting. They are
     * player-created spawns, so the area-wide natural-spawn toggle does not
     * block an allowed egg.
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
     * Blocks natural and world-generation spawns only when no nearby player
     * has enabled Mob Spawn. Breeding, Spawn Eggs, commands, golem/snowman
     * construction and other player-created spawns are intentionally left
     * alone.
     */
    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        String reason = event.getSpawnReason().name();
        if (!AREA_CONTROLLED_REASONS.contains(reason)) {
            return;
        }

        if (!hasEnabledPlayerNearby(event.getLocation())) {
            event.setCancelled(true);
        }
    }

    /**
     * Player-placed spawners are marked on their tile state and remain
     * exempt. Unmarked world-generated spawners follow the same nearby-player
     * area rule as natural mob spawning.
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

        if (!hasEnabledPlayerNearby(event.getLocation())) {
            event.setCancelled(true);
        }
    }

    /** Persist a marker so a spawner placed by a player stays exempt. */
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
     * A natural spawn is permitted when at least one player in this world's
     * configured radius has enabled Mob Spawn in their personal settings.
     */
    private boolean hasEnabledPlayerNearby(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }

        for (Player player : location.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(location)
                    > activationRadiusSquared) {
                continue;
            }

            UUID playerId = player.getUniqueId();
            if (settingsService.isMobSpawningEnabled(playerId)) {
                return true;
            }
        }

        return false;
    }

    public int getActivationRadius() {
        return activationRadius;
    }
                                           }
