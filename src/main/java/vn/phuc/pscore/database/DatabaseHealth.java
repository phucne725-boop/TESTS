package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public final class DatabaseHealth {

    private final SqliteConnectionFactory connectionFactory;

    public DatabaseHealth(SqliteConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public boolean isHealthy() {
        try {
            verify();
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    public void verify() {
        try (Connection connection = connectionFactory.openConnection()) {
            verifyIntegrity(connection);
            verifyForeignKeys(connection);
        } catch (DatabaseException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new DatabaseException(
                    "Could not verify database integrity.",
                    exception
            );
        }
    }

    private void verifyIntegrity(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
            boolean receivedRow = false;

            while (result.next()) {
                receivedRow = true;
                String message = result.getString(1);
                if (!"ok".equalsIgnoreCase(message)) {
                    throw new DatabaseException(
                            "SQLite integrity check failed: " + message
                    );
                }
            }

            if (!receivedRow) {
                throw new DatabaseException(
                        "SQLite integrity check returned no result."
                );
            }
        }
    }

    private void verifyForeignKeys(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA foreign_key_check")) {
            if (result.next()) {
                String table = result.getString(1);
                long rowId = result.getLong(2);
                String parent = result.getString(3);
                throw new DatabaseException(
                        "SQLite foreign-key check failed in table '" + table
                                + "', row " + rowId
                                + ", referenced table '" + parent + "'."
                );
            }
        }
    }
}
