package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Adds archive metadata for Orders.
 * Existing Order and delivery data is retained.
 */
public final class OrderArchiveAfterReceiveMigrationV25
        implements Migration {

    @Override
    public int getVersion() {
        return 25;
    }

    @Override
    public String getDescription() {
        return "Archive completed Orders only after their receive warehouse is empty";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        if (!tableExists(connection, "player_orders")) {
            throw new SQLException(
                    "player_orders table is missing; cannot add Order archive metadata."
            );
        }

        if (!columnExists(
                connection,
                "player_orders",
                "archived_at"
        )) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("""
                        ALTER TABLE player_orders
                        ADD COLUMN archived_at INTEGER NOT NULL DEFAULT 0
                        """);
            }
        }

        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_orders_archive
                    ON player_orders(status, archived_at, updated_at)
                    """);
        }
    }

    private boolean tableExists(
            Connection connection,
            String table
    ) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT 1 FROM sqlite_master "
                             + "WHERE type='table' AND name='" + table + "'"
             )) {
            return result.next();
        }
    }

    private boolean columnExists(
            Connection connection,
            String table,
            String column
    ) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "PRAGMA table_info(" + table + ")"
             )) {

            while (result.next()) {
                if (column.equalsIgnoreCase(
                        result.getString("name")
                )) {
                    return true;
                }
            }
        }

        return false;
    }
        }
