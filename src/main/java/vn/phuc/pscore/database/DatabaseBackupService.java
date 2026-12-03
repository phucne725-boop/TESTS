package vn.phuc.pscore.database;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

public final class DatabaseBackupService {

    private static final DateTimeFormatter FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final DatabaseConfig config;
    private final SqliteConnectionFactory connectionFactory;

    public DatabaseBackupService(
            DatabaseConfig config,
            SqliteConnectionFactory connectionFactory
    ) {
        this.config = config;
        this.connectionFactory = connectionFactory;
    }

    /**
     * Creates a transactionally consistent SQLite snapshot using VACUUM INTO.
     * Unlike copying the main .db file, this also includes committed WAL data
     * and is safe to use while SQLite is operating in WAL journal mode.
     */
    public Path createBackup() {
        if (!config.isBackupEnabled()) {
            throw new DatabaseException(
                    "Database backups are disabled."
            );
        }

        Path source = config.getDatabasePath().toAbsolutePath();
        Path backupDirectory = config.getBackupDirectory().toAbsolutePath();

        if (!Files.isRegularFile(source)) {
            throw new DatabaseException(
                    "Database file does not exist; there is nothing to back up."
            );
        }

        String timestamp = LocalDateTime.now().format(FORMAT);
        String uniqueSuffix = UUID.randomUUID()
                .toString()
                .replace("-", "");
        String fileName = "pscore-" + timestamp + "-"
                + uniqueSuffix.substring(0, 8) + ".db";
        Path destination = backupDirectory.resolve(fileName);
        Path temporary = backupDirectory.resolve(fileName + ".tmp");

        try {
            Files.createDirectories(backupDirectory);
            createSqliteSnapshot(temporary);
            moveIntoPlace(temporary, destination);
            pruneOldBackups(backupDirectory);
            return destination;

        } catch (Exception exception) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }

            if (exception instanceof DatabaseException databaseException) {
                throw databaseException;
            }

            throw new DatabaseException(
                    "Could not create database backup.",
                    exception
            );
        }
    }

    private void createSqliteSnapshot(Path destination) {
        String escapedPath = destination.toAbsolutePath()
                .toString()
                .replace("'", "''");

        try (var connection = connectionFactory.openConnection();
             var statement = connection.createStatement()) {

            statement.execute("VACUUM INTO '" + escapedPath + "'");

        } catch (Exception exception) {
            throw new DatabaseException(
                    "Could not create a consistent SQLite snapshot.",
                    exception
            );
        }
    }

    private void moveIntoPlace(Path source, Path destination)
            throws IOException {
        try {
            Files.move(
                    source,
                    destination,
                    StandardCopyOption.ATOMIC_MOVE
            );
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, destination);
        }
    }

    private void pruneOldBackups(Path directory) throws IOException {
        List<Path> backups;

        try (Stream<Path> stream = Files.list(directory)) {
            backups = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName()
                            .toString().startsWith("pscore-"))
                    .filter(path -> path.getFileName()
                            .toString().endsWith(".db"))
                    .sorted(Comparator.comparingLong(
                            this::lastModified
                    ).reversed())
                    .toList();
        }

        for (int index = config.getBackupRetention();
             index < backups.size();
             index++) {
            Files.deleteIfExists(backups.get(index));
        }
    }

    private long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException exception) {
            return 0L;
        }
    }
}
