
package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.npc.NpcManagementFeatureModule;
import vn.phuc.pscore.npc.NpcType;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

/** Special tools, Eco NPC shop and Survival crafting NPC integration. */
public final class SpecialToolFeatureModule
        implements PSCore.FeatureModule {

    private SpecialToolMenuController menuController;
    private SurvivalToolMenuController survivalToolMenu;
    private SpecialToolExpiryService expiryService;
    private NpcManagementFeatureModule npcManager;
    private BukkitTask playerAndItemExpiryTask;
    private BukkitTask loadedContainerExpiryTask;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        RoleDisplayService roles =
                plugin.requireFeature(RoleDisplayService.class);

        ClusterFeatureModule clusters =
                plugin.requireFeature(ClusterFeatureModule.class);

        npcManager =
                plugin.requireFeature(NpcManagementFeatureModule.class);

        SpecialToolKeys keys = new SpecialToolKeys(plugin);
        SpecialToolItemService items =
                new SpecialToolItemService(keys);
        SpecialToolFactory factory =
                new SpecialToolFactory(keys);

        SpecialToolDurabilityService durability =
                new SpecialToolDurabilityService();

        SpecialToolPurchaseService purchases =
                new SpecialToolPurchaseService(
                        plugin.getEconomyService(),
                        factory,
                        roles
                );

        menuController = new SpecialToolMenuController(
                purchases,
                roles
        );

        SurvivalToolCraftLimitService craftLimit =
                new SurvivalToolCraftLimitService(
                        plugin.getDatabaseManager()
                );

        survivalToolMenu = new SurvivalToolMenuController(
                plugin,
                clusters,
                roles,
                factory,
                craftLimit
        );

        AreaMiningService mining = new AreaMiningService(
                new AreaMiningProtection(),
                durability
        );

        TreeFellingService treeFelling = new TreeFellingService(
                new TreeDetectionService(),
                durability
        );

        ChestSellService chestSelling = new ChestSellService(
                plugin.getSellPriceCatalog(),
                plugin.getEconomyService(),
                items
        );

        expiryService = new SpecialToolExpiryService(items);

        PluginManager manager =
                plugin.getServer().getPluginManager();

        manager.registerEvents(menuController, plugin);
        manager.registerEvents(survivalToolMenu, plugin);

        manager.registerEvents(
                new AreaMiningListener(items, mining),
                plugin
        );

        manager.registerEvents(
                new TreeAxeListener(items, treeFelling),
                plugin
        );

        manager.registerEvents(
                new ChestSellListener(
                        items,
                        chestSelling,
                        durability
                ),
                plugin
        );

        manager.registerEvents(
                new SpecialToolExpiryListener(
                        plugin,
                        items,
                        expiryService
                ),
                plugin
        );

        npcManager.registerInteractionHandler(
                NpcType.ECO_TOOL,
                menuController::open
        );

        npcManager.registerInteractionHandler(
                NpcType.ECO_AH,
                player -> runExistingCommand(player, "ah")
        );

        npcManager.registerInteractionHandler(
                NpcType.ECO_ORDER,
                player -> runExistingCommand(player, "order")
        );

        npcManager.registerInteractionHandler(
                NpcType.SURVIVAL_TOOL,
                survivalToolMenu::open
        );

        npcManager.registerInteractionHandler(
                NpcType.SURVIVAL_KIT,
                player -> runExistingCommand(player, "kit")
        );

        expiryService.cleanOnlinePlayers();
        expiryService.cleanLoadedContainers();
        expiryService.cleanExpiredItemEntities();

        playerAndItemExpiryTask =
                Bukkit.getScheduler().runTaskTimer(
                        plugin,
                        () -> {
                            expiryService.cleanOnlinePlayers();
                            expiryService.cleanExpiredItemEntities();
                        },
                        1_200L,
                        1_200L
                );

        loadedContainerExpiryTask =
                Bukkit.getScheduler().runTaskTimer(
                        plugin,
                        expiryService::cleanLoadedContainers,
                        6_000L,
                        6_000L
                );

        plugin.getLogger().info(
                "Special tools enabled. Eco Tool, AH, Order "
                        + "and Survival Tool/Kit NPC handlers registered."
        );
    }

    private void runExistingCommand(
            Player player,
            String command
    ) {
        if (!player.performCommand(command)) {
            player.sendMessage(
                    "§cKhông thể mở chức năng /"
                            + command + " lúc này."
            );
        }
    }

    @Override
    public void disable() {
        if (playerAndItemExpiryTask != null) {
            playerAndItemExpiryTask.cancel();
            playerAndItemExpiryTask = null;
        }

        if (loadedContainerExpiryTask != null) {
            loadedContainerExpiryTask.cancel();
            loadedContainerExpiryTask = null;
        }

        if (npcManager != null) {
            npcManager.unregisterInteractionHandler(NpcType.ECO_TOOL);
            npcManager.unregisterInteractionHandler(NpcType.ECO_AH);
            npcManager.unregisterInteractionHandler(NpcType.ECO_ORDER);
            npcManager.unregisterInteractionHandler(NpcType.SURVIVAL_TOOL);
            npcManager.unregisterInteractionHandler(NpcType.SURVIVAL_KIT);

            npcManager = null;
        }

        menuController = null;
        survivalToolMenu = null;
        expiryService = null;
    }
}
