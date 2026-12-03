package vn.phuc.pscore.database;

import org.bukkit.configuration.file.FileConfiguration;
import vn.phuc.pscore.PSCore;

import java.nio.file.Path;
import java.util.Locale;

public final class DatabaseConfig {

    private final Path databasePath;
    private final Path backupDirectory;
    private final int busyTimeout;
    private final boolean foreignKeys;
    private final String journalMode;
    private final String synchronousMode;
    private final boolean recoveryEnabled;
    private final boolean backupEnabled;
    private final boolean backupBeforeStartup;
    private final int backupRetention;

    public DatabaseConfig(PSCore plugin) {
        FileConfiguration main = plugin.getConfig();
        FileConfiguration database =
                plugin.getConfigManager().getDatabaseConfig();

        Path dataFolder = plugin.getDataFolder()
                .toPath()
                .toAbsolutePath()
                .normalize();

        String configuredPath = main.getString(
                "database.file",
                database.getString("sqlite.filename", "data/pscore.db")
        );

        if (configuredPath == null || configuredPath.isBlank()) {
            throw new DatabaseException(
                    "Database path cannot be empty."
            );
        }

        Path resolvedDatabasePath = dataFolder
                .resolve(configuredPath)
                .normalize();

        if (!resolvedDatabasePath.startsWith(dataFolder)) {
            throw new DatabaseException(
                    "Database path cannot escape plugin data folder."
            );
        }

        this.databasePath = resolvedDatabasePath;

        String configuredBackupDirectory = database.getString(
                "backups.directory",
                "backups"
        );

        if (configuredBackupDirectory == null
                || configuredBackupDirectory.isBlank()) {
            throw new DatabaseException(
                    "Database backup directory cannot be empty."
            );
        }

        Path resolvedBackupDirectory = dataFolder
                .resolve(configuredBackupDirectory)
                .normalize();

        if (!resolvedBackupDirectory.startsWith(dataFolder)) {
            throw new DatabaseException(
                    "Database backup directory cannot escape plugin data folder."
            );
        }

        if (resolvedBackupDirectory.equals(databasePath)) {
            throw new DatabaseException(
                    "Database backup directory cannot be the database file."
            );
        }

        this.backupDirectory = resolvedBackupDirectory;

        this.busyTimeout = database.getInt(
                "sqlite.busy-timeout-ms",
                main.getInt("database.busy-timeout-ms", 5000)
        );

        this.foreignKeys = database.getBoolean(
                "sqlite.foreign-keys",
                true
        );

        String configuredJournalMode = database.getString(
                "sqlite.journal-mode",
                "WAL"
        );
        if (configuredJournalMode == null
                || configuredJournalMode.isBlank()) {
            throw new DatabaseException(
                    "SQLite journal mode cannot be empty."
            );
        }
        this.journalMode = configuredJournalMode.toUpperCase(Locale.ROOT);

        String configuredSynchronousMode = database.getString(
                "sqlite.synchronous",
                "FULL"
        );
        if (configuredSynchronousMode == null
                || configuredSynchronousMode.isBlank()) {
            throw new DatabaseException(
                    "SQLite synchronous mode cannot be empty."
            );
        }
        this.synchronousMode = configuredSynchronousMode.toUpperCase(Locale.ROOT);

        this.recoveryEnabled = database.getBoolean(
                "transactions.recovery-on-startup",
                true
        );

        this.backupEnabled = database.getBoolean(
                "backups.enabled",
                true
        );

        this.backupBeforeStartup = database.getBoolean(
                "backups.before-startup",
                true
        );

        this.backupRetention = database.getInt(
                "backups.keep-last",
                10
        );

        validate();
    }

    private void validate() {
        if (busyTimeout < 0 || busyTimeout > 60000) {
            throw new DatabaseException(
                    "Invalid SQLite busy timeout."
            );
        }

        if (!"WAL".equals(journalMode)
                && !"DELETE".equals(journalMode)) {
            throw new DatabaseException(
                    "Unsupported SQLite journal mode."
            );
        }

        if (!"FULL".equals(synchronousMode)
                && !"NORMAL".equals(synchronousMode)
                && !"EXTRA".equals(synchronousMode)) {
            throw new DatabaseException(
                    "Unsupported SQLite synchronous mode."
            );
        }

        if (backupRetention < 1 || backupRetention > 1000) {
            throw new DatabaseException(
                    "Invalid backup retention."
            );
        }
    }

    public Path getDatabasePath() {
        return databasePath;
    }

    public Path getBackupDirectory() {
        return backupDirectory;
    }

    public int getBusyTimeout() {
        return busyTimeout;
    }

    public boolean isForeignKeysEnabled() {
        return foreignKeys;
    }

    public String getJournalMode() {
        return journalMode;
    }

    public String getSynchronousMode() {
        return synchronousMode;
    }

    public boolean isRecoveryEnabled() {
        return recoveryEnabled;
    }

    public boolean isBackupEnabled() {
        return backupEnabled;
    }

    public boolean isBackupBeforeStartupEnabled() {
        return backupBeforeStartup;
    }

    public int getBackupRetention() {
        return backupRetention;
    }
}
