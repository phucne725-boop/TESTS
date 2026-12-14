package vn.phuc.pscore;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import vn.phuc.pscore.config.ConfigManager;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.economy.command.EconomyCommandContext;
import vn.phuc.pscore.economy.command.EconomyCommandRegistrar;
import vn.phuc.pscore.economy.command.EconomyTabCompleter;
import vn.phuc.pscore.sell.SellPriceAdminService;
import vn.phuc.pscore.sell.SellPriceBootstrapReport;
import vn.phuc.pscore.sell.SellPriceBootstrapService;
import vn.phuc.pscore.sell.SellPriceCatalog;
import vn.phuc.pscore.sell.SellPriceConfigLoader;
import vn.phuc.pscore.sell.SellPriceConfigWriter;
import vn.phuc.pscore.sell.SellPriceImporter;
import vn.phuc.pscore.sell.SellPriceMaterialPolicy;
import vn.phuc.pscore.sell.SellQuoteService;
import vn.phuc.pscore.sell.SqliteSellPriceAuditRepository;
import vn.phuc.pscore.sell.SqliteSellPriceRepository;
import vn.phuc.pscore.sell.command.PriceCommand;
import vn.phuc.pscore.sell.command.SellCommand;
import vn.phuc.pscore.sell.command.WorthCommand;
import vn.phuc.pscore.sell.menu.SellMenuController;
import vn.phuc.pscore.shop.ShopHistoryRepository;
import vn.phuc.pscore.shop.ShopProductCatalog;
import vn.phuc.pscore.shop.command.ShopCommand;
import vn.phuc.pscore.shop.menu.ShopMenuController;
import vn.phuc.pscore.sound.SoundService;
import vn.phuc.pscore.stats.PlayerStatisticsListener;
import vn.phuc.pscore.stats.StatisticsManager;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.logging.Level;

public final class PSCore extends JavaPlugin {

    public interface FeatureModule {

        void enable(PSCore plugin);

        default void disable() {
        }
    }

    private static PSCore instance;

    private final List<FeatureModule> featureModules = new ArrayList<>();

    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private EconomyService economyService;
    private StatisticsManager statisticsManager;
    private PlayerStatisticsListener playerStatisticsListener;

    private SellPriceCatalog sellPriceCatalog;
    private SellPriceAdminService sellPriceAdminService;
    private SellMenuController sellMenuController;
    private ShopMenuController shopMenuController;
    private SoundService soundService;

    @Override
    public void onEnable() {
        instance = this;

        try {
            saveDefaultConfig();
            mergeMissingPackagedConfigDefaults();
            saveResourceIfMissing("messages.yml");
            saveResourceIfMissing("database.yml");
            saveResourceIfMissing("sell-prices.yml");

            configManager = new ConfigManager(this);
            configManager.load();

            soundService = new SoundService(this);

            databaseManager = new DatabaseManager(this);
            databaseManager.initialize();

            economyService = new EconomyService(databaseManager);

            statisticsManager = new StatisticsManager(
                    databaseManager,
                    this::resolvePlayerName
            );

            initializeSellPrices();
            initializeEconomyCommands();
            initializeSell();
            initializeShop();
            initializePlayerStatistics();
            initializeFeatureModules();

            getLogger().info("================================");
            getLogger().info("       PSCore is starting       ");
            getLogger().info("       PhutSmileSmp Beta 0.1    ");
            getLogger().info("================================");
            getLogger().info("Configuration loaded.");
            getLogger().info(
                    "Server address: " + configManager.getServerAddress()
            );
            getLogger().info("Economy, Sell, Shop and Stats initialized.");
            getLogger().info(
                    "Feature modules loaded: " + featureModules.size()
            );
            getLogger().info("PSCore enabled successfully.");

        } catch (Exception exception) {
            getLogger().log(
                    Level.SEVERE,
                    "PSCore could not start safely.",
                    exception
            );

            shutdownComponents();
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void initializeSellPrices() {
        sellPriceCatalog = new SellPriceCatalog(
                new SqliteSellPriceRepository(databaseManager)
        );

        sellPriceAdminService = new SellPriceAdminService(
                sellPriceCatalog,
                new SqliteSellPriceAuditRepository(databaseManager)
        );

        SellPriceImporter importer = new SellPriceImporter(
                sellPriceAdminService,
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

        if (!report.isSuccessful()) {
            throw new IllegalStateException(
                    "Could not load sell-prices.yml: "
                            + report.issues()
            );
        }

        getLogger().info(
                "Sell prices loaded. Imported: "
                        + report.inserted()
                        + ", updated: "
                        + report.updated()
                        + ", skipped: "
                        + report.skipped()
                        + ", failed: "
                        + report.failed()
        );
    }

    private void initializeEconomyCommands() {
        EconomyCommandContext context = new EconomyCommandContext(
                this,
                economyService,
                statisticsManager.getStatisticsService()
        );

        new EconomyCommandRegistrar(context).register();

        PluginCommand payCommand = requireCommand("pay");
        payCommand.setTabCompleter(new EconomyTabCompleter());
    }

    private void initializeSell() {
        SellQuoteService quoteService =
                new SellQuoteService(sellPriceCatalog);

        sellMenuController = new SellMenuController(
                sellPriceCatalog,
                quoteService,
                economyService
        );

        getServer().getPluginManager().registerEvents(
                sellMenuController,
                this
        );

        requireCommand("sell").setExecutor(
                new SellCommand(sellMenuController)
        );

        requireCommand("price").setExecutor(
                new PriceCommand(
                        sellPriceAdminService,
                        new SellPriceMaterialPolicy()
                )
        );

        requireCommand("worth").setExecutor(
                new WorthCommand(sellPriceCatalog)
        );
    }

    private void initializeShop() {
        ShopProductCatalog productCatalog =
                new ShopProductCatalog(sellPriceCatalog, getConfig());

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

        requireCommand("shop").setExecutor(
                new ShopCommand(shopMenuController)
        );
    }

    private void initializePlayerStatistics() {
        playerStatisticsListener = new PlayerStatisticsListener(
                this,
                economyService,
                statisticsManager
        );

        getServer().getPluginManager().registerEvents(
                playerStatisticsListener,
                this
        );

        for (org.bukkit.entity.Player player : Bukkit.getOnlinePlayers()) {
            playerStatisticsListener.startSession(player);
        }
    }

    private void initializeFeatureModules() {
        List<String> configuredModules = new ArrayList<>(
                getConfig().getStringList("features.modules")
        );

        /*
         * saveDefaultConfig() does not merge defaults into an existing
         * plugins/PSCore/config.yml. Merge the packaged module list ahead of
         * user-added modules so required dependencies keep their boot order.
         */
        List<String> defaultModules = loadPackagedFeatureModules();
        LinkedHashSet<String> mergedModules = new LinkedHashSet<>();

        for (String className : defaultModules) {
            if (className != null && !className.isBlank()) {
                mergedModules.add(className.trim());
            }
        }

        for (String className : configuredModules) {
            if (className != null && !className.isBlank()) {
                mergedModules.add(className.trim());
            }
        }

        List<String> modulesToLoad = new ArrayList<>(mergedModules);

        if (!modulesToLoad.equals(configuredModules)) {
            getConfig().set("features.modules", modulesToLoad);
            saveConfig();

            getLogger().info(
                    "Merged missing default PSCore feature modules into config.yml."
            );
        }

        for (String className : modulesToLoad) {
            final Class<?> moduleClass;

            try {
                moduleClass = Class.forName(
                        className,
                        true,
                        getClass().getClassLoader()
                );
            } catch (ClassNotFoundException exception) {
                getLogger().warning(
                        "Configured feature module was not found and was skipped: "
                                + className
                );
                continue;
            }

            if (!FeatureModule.class.isAssignableFrom(moduleClass)) {
                throw new IllegalStateException(
                        "Configured feature does not implement PSCore.FeatureModule: "
                                + className
                );
            }

            try {
                FeatureModule module = (FeatureModule) moduleClass
                        .getDeclaredConstructor()
                        .newInstance();

                // Add before enable() so shutdown can clean up partially enabled modules.
                featureModules.add(module);
                module.enable(this);

                getLogger().info(
                        "Feature module enabled: " + className
                );

            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException(
                        "Could not construct feature module: " + className,
                        exception
                );
            }
        }
    }

    private List<String> loadPackagedFeatureModules() {
        InputStream resource = getResource("config.yml");

        if (resource == null) {
            throw new IllegalStateException(
                    "Packaged config.yml is missing from the PSCore JAR."
            );
        }

        try (InputStream input = resource;
             InputStreamReader reader = new InputStreamReader(
                     input,
                     StandardCharsets.UTF_8
             )) {

            YamlConfiguration defaults =
                    YamlConfiguration.loadConfiguration(reader);

            return defaults.getStringList("features.modules");

        } catch (RuntimeException exception) {
            throw new IllegalStateException(
                    "Could not read default feature modules from config.yml.",
                    exception
            );
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(
                    "Could not close the packaged config.yml resource.",
                    exception
            );
        }
    }

    private String resolvePlayerName(java.util.UUID playerId) {
        OfflinePlayer offlinePlayer =
                getServer().getOfflinePlayer(playerId);

        String name = offlinePlayer.getName();

        return name == null || name.isBlank()
                ? playerId.toString()
                : name;
    }

    private PluginCommand requireCommand(String name) {
        PluginCommand command = getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name
                            + "' is missing from plugin.yml."
            );
        }

        return command;
    }

    private void shutdownComponents() {
        List<FeatureModule> reverse =
                new ArrayList<>(featureModules);

        Collections.reverse(reverse);

        for (FeatureModule module : reverse) {
            try {
                module.disable();
            } catch (RuntimeException exception) {
                getLogger().log(
                        Level.WARNING,
                        "A feature module failed to shut down.",
                        exception
                );
            }
        }

        featureModules.clear();

        if (statisticsManager != null) {
            try {
                statisticsManager.getPlaytimePersistence().flushAll();
            } catch (RuntimeException exception) {
                getLogger().log(
                        Level.WARNING,
                        "Could not save all active playtime sessions.",
                        exception
                );
            }
        }

        if (shopMenuController != null) {
            try {
                shopMenuController.shutdown();
            } catch (RuntimeException exception) {
                getLogger().log(
                        Level.WARNING,
                        "Shop system shutdown failed.",
                        exception
                );
            }
        }

        if (databaseManager != null) {
            databaseManager.shutdown();
        }

        if (instance == this) {
            instance = null;
        }
    }

    /**
     * Add newly introduced default settings to an existing config.yml without
     * overwriting values that the server owner has already customized.
     */
    private void mergeMissingPackagedConfigDefaults() {
        File configFile = new File(getDataFolder(), "config.yml");
        YamlConfiguration existing = YamlConfiguration.loadConfiguration(configFile);

        try (InputStream resource = getResource("config.yml")) {
            if (resource == null) {
                throw new IllegalStateException(
                        "Packaged config.yml is missing from the PSCore JAR."
                );
            }

            YamlConfiguration defaults;
            try (InputStreamReader reader = new InputStreamReader(
                    resource,
                    StandardCharsets.UTF_8
            )) {
                defaults = YamlConfiguration.loadConfiguration(reader);
            }

            boolean changed = false;
            for (String path : defaults.getKeys(true)) {
                if (defaults.isConfigurationSection(path)) {
                    continue;
                }
                if (!existing.contains(path)) {
                    getConfig().set(path, defaults.get(path));
                    changed = true;
                }
            }

            if (changed) {
                saveConfig();
                getLogger().info(
                        "Added missing default settings to config.yml without overwriting existing values."
                );
            }

        } catch (java.io.IOException exception) {
            throw new IllegalStateException(
                    "Could not read packaged config.yml defaults.",
                    exception
            );
        }
    }

    private void saveResourceIfMissing(String resourceName) {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            throw new IllegalStateException(
                    "Could not create plugin data folder."
            );
        }

        if (!new File(getDataFolder(), resourceName).exists()) {
            saveResource(resourceName, false);
        }
    }

    @Override
    public void onDisable() {
        getLogger().info("PSCore is shutting down.");
        shutdownComponents();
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

    public StatisticsManager getStatisticsManager() {
        if (statisticsManager == null) {
            throw new IllegalStateException(
                    "StatisticsManager is not initialized."
            );
        }
        return statisticsManager;
    }

    public SellPriceCatalog getSellPriceCatalog() {
        if (sellPriceCatalog == null) {
            throw new IllegalStateException(
                    "SellPriceCatalog is not initialized."
            );
        }
        return sellPriceCatalog;
    }

    public SellPriceAdminService getSellPriceAdminService() {
        if (sellPriceAdminService == null) {
            throw new IllegalStateException(
                    "SellPriceAdminService is not initialized."
            );
        }
        return sellPriceAdminService;
    }

    public SellMenuController getSellMenuController() {
        if (sellMenuController == null) {
            throw new IllegalStateException(
                    "SellMenuController is not initialized."
            );
        }
        return sellMenuController;
    }

    public ShopMenuController getShopMenuController() {
        if (shopMenuController == null) {
            throw new IllegalStateException(
                    "ShopMenuController is not initialized."
            );
        }
        return shopMenuController;
    }

    public SoundService getSoundService() {
        if (soundService == null) {
            throw new IllegalStateException(
                    "SoundService is not initialized."
            );
        }
        return soundService;
    }

    public <T extends FeatureModule> T getFeature(Class<T> featureType) {
        if (featureType == null) {
            throw new IllegalArgumentException(
                    "Feature type cannot be null."
            );
        }

        for (FeatureModule module : featureModules) {
            if (featureType.isInstance(module)) {
                return featureType.cast(module);
            }
        }

        return null;
    }

    public <T extends FeatureModule> T requireFeature(
            Class<T> featureType
    ) {
        T feature = getFeature(featureType);

        if (feature == null) {
            throw new IllegalStateException(
                    "Feature module is not enabled: "
                            + featureType.getName()
            );
        }

        return feature;
    }
                }
