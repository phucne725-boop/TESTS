package vn.phuc.pscore;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import vn.phuc.pscore.config.ConfigManager;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.sell.SellPriceAdminService;
import vn.phuc.pscore.sell.SellPriceBootstrapReport;
import vn.phuc.pscore.sell.SellPriceBootstrapService;
import vn.phuc.pscore.sell.SellPriceCatalog;
import vn.phuc.pscore.sell.SellPriceConfigLoader;
import vn.phuc.pscore.sell.SellPriceConfigWriter;
import vn.phuc.pscore.sell.SellPriceImporter;
import vn.phuc.pscore.sell.SqliteSellPriceAuditRepository;
import vn.phuc.pscore.sell.SqliteSellPriceRepository;
import vn.phuc.pscore.shop.ShopHistoryRepository;
import vn.phuc.pscore.shop.ShopProductCatalog;
import vn.phuc.pscore.shop.command.ShopCommand;
import vn.phuc.pscore.shop.menu.ShopMenuController;

import java.io.File;
import java.util.logging.Level;

public final class PSCore extends JavaPlugin {

    private static PSCore instance;

    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private EconomyService economyService;
    private SellPriceCatalog sellPriceCatalog;
    private ShopMenuController shopMenuController;

    @Override
    public void onEnable() {
        instance = this;

        try {
            saveDefaultConfig();
            saveResourceIfMissing("messages.yml");
            saveResourceIfMissing("database.yml");
            saveResourceIfMissing("sell-prices.yml");

            configManager = new ConfigManager(this);
            configManager.load();

            databaseManager = new DatabaseManager(this);
            databaseManager.initialize();

            economyService = new EconomyService(databaseManager);

            initializeSellPrices();
            initializeShop();

            getLogger().info("================================");
            getLogger().info("       PSCore is starting       ");
            getLogger().info("       PhutSmileSmp Beta 0.1    ");
            getLogger().info("================================");
            getLogger().info("Configuration loaded.");
            getLogger().info(
                    "Server address: " + configManager.getServerAddress()
            );
            getLogger().info("Shop system initialized.");
            getLogger().info("PSCore enabled successfully.");

        } catch (Exception exception) {
            getLogger().log(
                    Level.SEVERE,
                    "PSCore could not start safely.",
                    exception
            );

            if (databaseManager != null) {
                databaseManager.shutdown();
            }

            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void initializeSellPrices() {
        sellPriceCatalog = new SellPriceCatalog(
                new SqliteSellPriceRepository(databaseManager)
        );

        SellPriceAdminService adminService =
                new SellPriceAdminService(
                        sellPriceCatalog,
                        new SqliteSellPriceAuditRepository(databaseManager)
                );

        SellPriceImporter importer = new SellPriceImporter(
                adminService,
                sellPriceCatalog
        );

        SellPriceBootstrapService bootstrap =
                new SellPriceBootstrapService(
                        new SellPriceConfigWriter(),
                        new SellPriceConfigLoader(),
                        importer
                );

        File priceFile = new File(
                getDataFolder(),
                "sell-prices.yml"
        );

        SellPriceBootstrapReport report =
                bootstrap.initialize(priceFile);

        if (!report.isLoaded()) {
            throw new IllegalStateException(
                    "Could not load sell-prices.yml: "
                            + report.getIssues()
            );
        }

        getLogger().info(
                "Sell prices loaded. Imported: "
                        + report.getInserted()
                        + ", skipped: "
                        + report.getSkipped()
                        + ", failed: "
                        + report.getFailed()
        );
    }

    private void initializeShop() {
        ShopProductCatalog productCatalog =
                new ShopProductCatalog(sellPriceCatalog);

        ShopHistoryRepository historyRepository =
                new ShopHistoryRepository(databaseManager);

        shopMenuController = new ShopMenuController(
                productCatalog,
                economyService,
                historyRepository
        );

        getServer().getPluginManager().registerEvents(
                shopMenuController,
                this
        );

        PluginCommand shopCommand = getCommand("shop");

        if (shopCommand == null) {
            throw new IllegalStateException(
                    "Command 'shop' is missing from plugin.yml."
            );
        }

        shopCommand.setExecutor(
                new ShopCommand(shopMenuController)
        );
    }

    @Override
    public void onDisable() {
        getLogger().info("PSCore is shutting down.");

        if (shopMenuController != null) {
            shopMenuController.shutdown();
        }

        if (databaseManager != null) {
            databaseManager.shutdown();
        }

        instance = null;
    }

    private void saveResourceIfMissing(String resourceName) {
        if (!getDataFolder().exists()
                && !getDataFolder().mkdirs()) {
            throw new IllegalStateException(
                    "Could not create plugin data folder."
            );
        }

        if (!new File(getDataFolder(), resourceName).exists()) {
            saveResource(resourceName, false);
        }
    }

    public static PSCore getInstance() {
        if (instance == null) {
            throw new IllegalStateException(
                    "PSCore is not initialized."
            );
        }

        return instance;
    }

    public ConfigManager getConfigManager() {
        if (configManager == null) {
            throw new IllegalStateException(
                    "ConfigManager is not initialized."
            );
        }

        return configManager;
    }

    public DatabaseManager getDatabaseManager() {
        if (databaseManager == null) {
            throw new IllegalStateException(
                    "DatabaseManager is not initialized."
            );
        }

        return databaseManager;
    }

    public EconomyService getEconomyService() {
        if (economyService == null) {
            throw new IllegalStateException(
                    "EconomyService is not initialized."
            );
        }

        return economyService;
    }

    public SellPriceCatalog getSellPriceCatalog() {
        if (sellPriceCatalog == null) {
            throw new IllegalStateException(
                    "SellPriceCatalog is not initialized."
            );
        }

        return sellPriceCatalog;
    }
}
