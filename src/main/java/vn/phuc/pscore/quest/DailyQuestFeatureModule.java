
package vn.phuc.pscore.quest;

import io.papermc.paper.event.block.VaultChangeStateEvent;
import org.bukkit.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.block.data.type.Vault;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.npc.NpcManagementFeatureModule;
import vn.phuc.pscore.npc.NpcType;

import java.util.Objects;
import java.util.stream.Collectors;

/** Tracks Survival quest objectives and connects the Survival Quest NPC. */
public final class DailyQuestFeatureModule
        implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private ClusterFeatureModule clusters;
    private NpcManagementFeatureModule npcManager;
    private DailyQuestService quests;
    private NamespacedKey playerDroppedKey;
    private DailyQuestMenuController menu;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.clusters =
                plugin.requireFeature(ClusterFeatureModule.class);
        this.npcManager =
                plugin.requireFeature(NpcManagementFeatureModule.class);

        DailyQuestRepository repository =
                new DailyQuestRepository(plugin.getDatabaseManager());

        this.quests = new DailyQuestService(repository, clusters);
        this.menu = new DailyQuestMenuController(quests);
        this.playerDroppedKey =
                new NamespacedKey(plugin, "quest_player_dropped");

        plugin.getServer().getPluginManager()
                .registerEvents(this, plugin);
        plugin.getServer().getPluginManager()
                .registerEvents(menu, plugin);

        npcManager.registerInteractionHandler(
                NpcType.SURVIVAL_QUEST,
                menu::open
        );

        plugin.getLogger().info(
                "Survival daily quest system enabled with "
                        + DailyQuestDefinition.values().length
                        + " individual random quests."
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        if (isSurvival(player)) {
            quests.getToday(player);
        }
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();

        if (killer == null || !isSurvival(killer)) {
            return;
        }

        quests.record(
                killer,
                DailyQuestDefinition.Objective.KILL_ENTITY,
                event.getEntity().getType().name(),
                1
        );
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();

        if (!isSurvival(player)) {
            return;
        }

        quests.record(
                player,
                DailyQuestDefinition.Objective.BREAK_BLOCK,
                event.getBlock().getType().name(),
                1
        );
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onItemPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || !isSurvival(player)) {
            return;
        }

        Entity itemEntity = event.getItem();

        // Items dropped by players cannot be dropped and picked up again
        // to artificially increase collection progress.
        if (itemEntity.getPersistentDataContainer().has(
                playerDroppedKey,
                PersistentDataType.BYTE
        )) {
            return;
        }

        ItemStack stack = event.getItem().getItemStack();

        quests.record(
                player,
                DailyQuestDefinition.Objective.PICKUP_ITEM,
                stack.getType().name(),
                stack.getAmount()
        );

        if (stack.getType() == Material.ENCHANTED_BOOK
                && stack.getItemMeta() instanceof EnchantmentStorageMeta meta) {

            String signature = meta.getStoredEnchants().keySet().stream()
                    .map(enchantment ->
                            enchantment.getKey().toString()
                    )
                    .sorted()
                    .collect(Collectors.joining(","));

            if (!signature.isBlank()) {
                quests.recordUnique(
                        player,
                        DailyQuestDefinition.Objective.UNIQUE_ENCHANTED_BOOK,
                        "ENCHANTED_BOOK",
                        signature
                );
            }
        }
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onPlayerDrop(PlayerDropItemEvent event) {
        event.getItemDrop().getPersistentDataContainer().set(
                playerDroppedKey,
                PersistentDataType.BYTE,
                (byte) 1
        );
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onVaultOpened(VaultChangeStateEvent event) {
        Player player = event.getPlayer();

        if (player == null
                || !isSurvival(player)
                || event.getNewState() != Vault.State.EJECTING
                || !(event.getBlock().getBlockData() instanceof Vault vaultData)
                || !vaultData.isOminous()) {
            return;
        }

        var block = event.getBlock();

        String locationKey = block.getWorld().getUID()
                + ":" + block.getX()
                + ":" + block.getY()
                + ":" + block.getZ();

        quests.recordUnique(
                player,
                DailyQuestDefinition.Objective.UNIQUE_VAULT,
                "OMINOUS_VAULT",
                locationKey
        );
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)
                || !isSurvival(player)) {
            return;
        }

        ItemStack result = event.getRecipe().getResult();

        if (result.getType() != Material.BEACON) {
            return;
        }

        quests.record(
                player,
                DailyQuestDefinition.Objective.CRAFT_ITEM,
                result.getType().name(),
                Math.max(1, result.getAmount())
        );
    }

    private boolean isSurvival(Player player) {
        return clusters.getCluster(player).orElse(null)
                == ClusterId.SURVIVAL;
    }

    @Override
    public void disable() {
        if (npcManager != null) {
            npcManager.unregisterInteractionHandler(
                    NpcType.SURVIVAL_QUEST
            );
        }

        plugin = null;
        clusters = null;
        npcManager = null;
        quests = null;
        playerDroppedKey = null;
        menu = null;
    }
}
