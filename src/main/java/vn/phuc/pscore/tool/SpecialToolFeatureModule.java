package vn.phuc.pscore.tool;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

public final class SpecialToolFeatureModule
        implements PSCore.FeatureModule {

    private SpecialToolMenuController menuController;
    private SpecialToolExpiryService expiryService;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        RoleDisplayService roles = plugin.requireFeature(RoleDisplayService.class);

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

        menuController =
                new SpecialToolMenuController(purchases, roles);

        AreaMiningService mining =
                new AreaMiningService(
                        new AreaMiningProtection(),
                        durability
                );

        TreeFellingService treeFelling =
                new TreeFellingService(
                        new TreeDetectionService(),
                        durability
                );

        ChestSellService chestSelling =
                new ChestSellService(
                        plugin.getSellPriceCatalog(),
                        plugin.getEconomyService(),
                        items
                );

        expiryService =
                new SpecialToolExpiryService(items);

        PluginManager manager =
                plugin.getServer().getPluginManager();

        manager.registerEvents(menuController, plugin);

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
                        items,
                        expiryService
                ),
                plugin
        );

        PluginCommand command =
                plugin.getCommand("toolshop");

        if (command == null) {
            throw new IllegalStateException(
                    "Command 'toolshop' is missing from plugin.yml."
            );
        }

        command.setExecutor(
                new SpecialToolCommand(menuController, roles)
        );

        // Xóa công cụ đã hết hạn trong túi người chơi
        // nếu plugin được reload khi họ đang online.
        expiryService.cleanOnlinePlayers();

        plugin.getLogger().info(
                "Special tools module enabled: 4 tools, 12-hour duration."
        );
    }

    @Override
    public void disable() {
        menuController = null;
        expiryService = null;
    }
        }
