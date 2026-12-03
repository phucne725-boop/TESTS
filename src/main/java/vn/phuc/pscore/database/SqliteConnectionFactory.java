package vn.phuc.pscore.database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public final class SqliteConnectionFactory {

    private final DatabaseConfig config;
    private final String jdbcUrl;

    public SqliteConnectionFactory(DatabaseConfig config) {
        this.config = config;
        this.jdbcUrl = "jdbc:sqlite:"
                + config.getDatabasePath().toAbsolutePath();
    }

    public Connection openConnection() {
        try {
            Path parent = config.getDatabasePath()
                    .toAbsolutePath()
                    .getParent();

            if (parent != null) {
                Files.createDirectories(parent);
            }

            Connection connection = DriverManager.getConnection(jdbcUrl);
            try {
                configure(connection);
                return connection;
            } catch (Exception exception) {
                try {
                    connection.close();
                } catch (SQLException closeException) {
                    exception.addSuppressed(closeException);
                }
                throw exception;
            }
        } catch (Exception exception) {
            throw new DatabaseException(
                    "Could not open SQLite connection.",
                    exception
            );
        }
    }

    public void initializeJournalMode(Connection connection)
            throws SQLException {
        String requestedMode = config.getJournalMode();

        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "PRAGMA journal_mode = " + requestedMode
             )) {

            if (!result.next()) {
                throw new SQLException(
                        "SQLite did not return the active journal mode."
                );
            }

            String actualMode = result.getString(1);
            if (!requestedMode.equalsIgnoreCase(actualMode)) {
                throw new SQLException(
                        "Could not apply SQLite journal mode. Requested: "
                                + requestedMode + ", actual: " + actualMode
                );
            }
        }
    }

    private void configure(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(
                    "PRAGMA busy_timeout = " + config.getBusyTimeout()
            );

            statement.execute(
                    "PRAGMA foreign_keys = "
                            + (config.isForeignKeysEnabled() ? "ON" : "OFF")
            );

            statement.execute(
                    "PRAGMA synchronous = " + config.getSynchronousMode()
            );
        }
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }
}
