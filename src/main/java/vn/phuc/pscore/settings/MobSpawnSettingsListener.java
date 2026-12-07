package vn.phuc.pscore.settings;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

public final class MobSpawnSettingsListener implements Listener {

    /*
     * These reasons are intentionally exempt:
     * - CUSTOM: entities explicitly created by other plugins.
     * - COMMAND: administrator /summon actions.
     * - DEFAULT: unknown/missing reason; do not block an ambiguous source.
     * - REANIMATE: cancelling this event can still remove a Copper Golem
     *   Statue block, so it must not be cancelled here.
     *
     * Every other vanilla spawn reason follows the nearby-player policy.
     */
    private static final Set<CreatureSpawnEvent.SpawnReason> EXEMPT_REASONS =
            EnumSet.of(
                    CreatureSpawnEvent.SpawnReason.CUSTOM,
                    CreatureSpawnEvent.SpawnReason.COMMAND,
                    CreatureSpawnEvent.SpawnReason.DEFAULT,
                    CreatureSpawnEvent.SpawnReason.REANIMATE
            );

    private final SettingsService settingsService;
    private final double activationRadiusSquared;
    private final int activationRadius;

    public MobSpawnSettingsListener(
            SettingsService settingsService,
            int activationRadius
    ) {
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

    /**
     * Applies the per-player Spawn Egg restriction and the area-wide
     * mob-spawn rule before a player can use an egg in either hand.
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
        PlayerSettings settings = settingsService.get(
                player.getUniqueId()
        );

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
     * Handles every vanilla creature-spawn reason, not only the small
     * subset that happened to be listed in the previous implementation.
     */
    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (EXEMPT_REASONS.contains(event.getSpawnReason())) {
            return;
        }

        if (!hasEnabledPlayerNearby(event.getLocation())) {
            event.setCancelled(true);
        }
    }

    /**
     * Paper no longer fires CHUNK_GEN for newly generated chunk entities.
     * Remove generated mobs from a brand-new chunk when no nearby player
     * has enabled mob spawning.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onNewChunkLoad(ChunkLoadEvent event) {
        if (!event.isNewChunk()) {
            return;
        }

        Chunk chunk = event.getChunk();

        for (Entity entity : chunk.getEntities()) {
            if (!(entity instanceof Mob)) {
                continue;
            }

            if (!hasEnabledPlayerNearby(entity.getLocation())) {
                entity.remove();
            }
        }
    }

    /**
     * A spawn is allowed when at least one player within the configured
     * radius has enabled mob spawning in their personal settings.
     */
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
        return activationRadius;
    }
}
