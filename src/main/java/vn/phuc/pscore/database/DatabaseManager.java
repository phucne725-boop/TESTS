
package vn.phuc.pscore.database;

import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryMigrationV3;

import java.nio.file.Files;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DatabaseManager {

    private static final List<String> OPTIONAL_MIGRATIONS = List.of(
            "vn.phuc.pscore.database.RoleMigrationV7",
            "vn.phuc.pscore.database.HomeMigrationV8",
            "vn.phuc.pscore.database.SettingsMigrationV9",
            "vn.phuc.pscore.database.HistoryMigrationV10",
            "vn.phuc.pscore.database.HomeMigrationV11",
            "vn.phuc.pscore.database.AuctionPurchaseMigrationV12",
            "vn.phuc.pscore.database.AuctionPurchaseRecoveryMigrationV13",
            "vn.phuc.pscore.database.OrderDeliveryRecoveryMigrationV14",
            "vn.phuc.pscore.database.TeleportSettingsMigrationV15",
            "vn.phuc.pscore.database.InteractionBountyMigrationV16",
            "vn.phuc.pscore.database.CommunicationSettingsMigrationV17",
            "vn.phuc.pscore.database.BanMigrationV18",
            "vn.phuc.pscore.database.DuelMigrationV19",
            "vn.phuc.pscore.moderation.SuspectEvidenceMigrationV20",
            "vn.phuc.pscore.database.SettingsAndKitMigrationV21",
            "vn.phuc.pscore.database.OrderReceivingMigrationV22",
            "vn.phuc.pscore.database.PlayerRespawnPreferenceMigrationV24",
            "vn.phuc.pscore.database.OrderArchiveAfterReceiveMigrationV25",
            "vn.phuc.pscore.database.ClusterTeamMigrationV26",
            "vn.phuc.pscore.moderation.SuspectEvidenceMigrationV27",
            "vn.phuc.pscore.database.ClusterSettingsMigrationV28",
            "vn.phuc.pscore.database.BountyContributionMigrationV29",
            "vn.phuc.pscore.database.ClusterStatisticsMigrationV30",
            "vn.phuc.pscore.database.ClusterStatisticsBackfillMigrationV31",
            "vn.phuc.pscore.database.DailyQuestAndToolCraftMigrationV32",
            "vn.phuc.pscore.database.DiscordIntegrationMigrationV33",
            "vn.phuc.pscore.database.MultiRoleMigrationV34",
            "vn.phuc.pscore.database.TeamTagVisibilityMigrationV35"
    );

    private final PSCore plugin;
    private final DatabaseConfig config;
    private final SqliteConnectionFactory connectionFactory;
    private final MigrationRunner migrationRunner;
    private final DatabaseHealth health;
    private final DatabaseTransactionRunner transactions;
    private final DatabaseBackupService backups;
    private final AtomicBoolean initialized = new AtomicBoolean(false);

    public DatabaseManager(PSCore plugin) {
        this.plugin = plugin;
        config = new DatabaseConfig(plugin);
        connectionFactory = new SqliteConnectionFactory(config);
        migrationRunner = new MigrationRunner(loadMigrations());
        health = new DatabaseHealth(connectionFactory);
        transactions = new DatabaseTransactionRunner(connectionFactory);
        backups = new DatabaseBackupService(config, connectionFactory);
    }

    private List<Migration> loadMigrations() {
        List<Migration> migrations = new ArrayList<>(List.of(
                new SchemaMigrationV1(),
                new AuthMigrationV2(),
                new OrderDeliveryMigrationV3(),
                new OrderEscrowMigrationV4(),
                new SellPriceMigrationV5(),
                new ShopHistoryMigrationV6()
        ));

        for (String className : OPTIONAL_MIGRATIONS) {
            try {
                Class<?> migrationClass = Class.forName(
                        className,
                        true,
                        DatabaseManager.class.getClassLoader()
                );

                if (!Migration.class.isAssignableFrom(migrationClass)) {
                    throw new DatabaseException(
                            "Configured migration does not implement Migration: "
                                    + className
                    );
                }

                Migration migration = (Migration) migrationClass
                        .getDeclaredConstructor()
                        .newInstance();

                migrations.add(migration);

            } catch (ClassNotFoundException exception) {
                plugin.getLogger().fine(
                        "Migration is not present yet: " + className
                );

            } catch (ReflectiveOperationException exception) {
                throw new DatabaseException(
                        "Could not create database migration: " + className,
                        exception
                );
            }
        }

        migrations.sort(
                Comparator.comparingInt(Migration::getVersion)
        );

        return List.copyOf(migrations);
    }

    public synchronized void initialize() {
        if (initialized.get()) {
            return;
        }

        try {
            createStartupBackupIfConfigured();

            try (Connection connection =
                         connectionFactory.openConnection()) {
                connectionFactory.initializeJournalMode(connection);
                migrationRunner.run(connection);
            }

            health.verify();

            if (config.isRecoveryEnabled()) {
                int pending = new DatabaseTransactionRecoveryService(transactions)
                        .inspectPendingEconomyTransactions();

                if (pending > 0) {
                    plugin.getLogger().warning(
                            "Found " + pending
                                    + " unfinished Economy journal record(s). "
                                    + "They were preserved without changing balances "
                                    + "and require reconciliation."
                    );
                }
            }

            initialized.set(true);

            plugin.getLogger().info(
                    "SQLite database initialized: "
                            + config.getDatabasePath()
            );

        } catch (Exception exception) {
            throw new DatabaseException(
                    "PSCore database initialization failed. "
                            + "Plugin startup must not continue.",
                    exception
            );
        }
    }

    private void createStartupBackupIfConfigured() throws Exception {
        if (!config.isBackupEnabled()
                || !config.isBackupBeforeStartupEnabled()) {
            return;
        }

        if (!Files.isRegularFile(config.getDatabasePath())
                || Files.size(config.getDatabasePath()) == 0L) {
            return;
        }

        var backup = backups.createBackup();

        plugin.getLogger().info(
                "Created startup database backup before migrations: "
                        + backup
        );
    }

    public Connection getConnection() {
        ensureInitialized();
        return connectionFactory.openConnection();
    }

    public DatabaseTransactionRunner getTransactions() {
        ensureInitialized();
        return transactions;
    }

    public DatabaseHealth getHealth() {
        ensureInitialized();
        return health;
    }

    public DatabaseBackupService getBackups() {
        ensureInitialized();
        return backups;
    }

    public DatabaseConfig getConfig() {
        return config;
    }

    public boolean isInitialized() {
        return initialized.get();
    }

    public synchronized void shutdown() {
        if (!initialized.get()) {
            return;
        }

        // SqliteConnectionFactory does not own a pool or persistent connection.
        // Every JDBC connection is opened per operation and closed by its caller
        // with try-with-resources, so there is no factory-level shutdown to call.
        initialized.set(false);
    }

    private void ensureInitialized() {
        if (!initialized.get()) {
            throw new IllegalStateException(
                    "DatabaseManager has not been initialized."
            );
        }
    }
}
