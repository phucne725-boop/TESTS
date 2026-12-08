package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

public final class SpecialToolFeatureModule implements PSCore.FeatureModule {

    private SpecialToolMenuController menuController;
    private SpecialToolExpiryService expiryService;
    private BukkitTask playerAndItemExpiryTask;
    private BukkitTask loadedContainerExpiryTask;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");
        RoleDisplayService roles = plugin.requireFeature(RoleDisplayService.class);

        SpecialToolKeys keys = new SpecialToolKeys(plugin);
        SpecialToolItemService items = new SpecialToolItemService(keys);
        SpecialToolFactory factory = new SpecialToolFactory(keys);
        SpecialToolDurabilityService durability = new SpecialToolDurabilityService();

        SpecialToolPurchaseService purchases = new SpecialToolPurchaseService(
                plugin.getEconomyService(), factory, roles);
        menuController = new SpecialToolMenuController(purchases, roles);

        AreaMiningService mining = new AreaMiningService(
                new AreaMiningProtection(), durability);
        TreeFellingService treeFelling = new TreeFellingService(
                new TreeDetectionService(), durability);
        ChestSellService chestSelling = new ChestSellService(
                plugin.getSellPriceCatalog(), plugin.getEconomyService(), items);

        expiryService = new SpecialToolExpiryService(items);
        PluginManager manager = plugin.getServer().getPluginManager();
        manager.registerEvents(menuController, plugin);
        manager.registerEvents(new AreaMiningListener(items, mining), plugin);
        manager.registerEvents(new TreeAxeListener(items, treeFelling), plugin);
        manager.registerEvents(
                new ChestSellListener(items, chestSelling, durability), plugin);
        manager.registerEvents(new SpecialToolExpiryListener(plugin, items, expiryService), plugin);

        PluginCommand command = plugin.getCommand("toolshop");
        if (command == null) {
            throw new IllegalStateException("Command 'toolshop' is missing from plugin.yml.");
        }
        command.setExecutor(new SpecialToolCommand(menuController, roles));

        // Clean inventories/containers loaded before this module was enabled.
        expiryService.cleanOnlinePlayers();
        expiryService.cleanLoadedContainers();
        expiryService.cleanExpiredItemEntities();

        // Refresh remaining-time lore and remove expired dropped items regularly.
        playerAndItemExpiryTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> {
                    expiryService.cleanOnlinePlayers();
                    expiryService.cleanExpiredItemEntities();
                },
                1_200L,
                1_200L
        );

        // Only loaded chunks are scanned; unloaded chunks are cleaned on ChunkLoadEvent.
        loadedContainerExpiryTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                expiryService::cleanLoadedContainers,
                6_000L,
                6_000L
        );

        plugin.getLogger().info(
                "Special tools enabled: 4 tools, 12-hour real-time expiry, loaded-container and AH expiry guards."
        );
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
        menuController = null;
        expiryService = null;
    }
}
