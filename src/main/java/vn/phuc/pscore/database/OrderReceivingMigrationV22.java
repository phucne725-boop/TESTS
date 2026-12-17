package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds a separate accepted-item payload and partial receive ledger to Order deliveries. */
public final class OrderReceivingMigrationV22 implements Migration {

    @Override
    public int getVersion() {
        return 22;
    }

    @Override
    public String getDescription() {
        return "Order receive warehouse and partial claim ledger";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        if (!tableExists(connection, "order_delivery_records")) {
            throw new SQLException("order_delivery_records table is missing; cannot migrate Order receiving.");
        }

        addColumnIfMissing(connection, "accepted_item_data", "BLOB");
        addColumnIfMissing(connection, "claimed_amount", "INTEGER NOT NULL DEFAULT 0");
        addColumnIfMissing(connection, "claim_reserved_amount", "INTEGER NOT NULL DEFAULT 0");
        addColumnIfMissing(connection, "claim_status", "TEXT NOT NULL DEFAULT 'UNAVAILABLE'");
        addColumnIfMissing(connection, "claim_updated_at", "INTEGER NOT NULL DEFAULT 0");

        try (Statement statement = connection.createStatement()) {
            // Historical offered_item_data can be a whole Shulker backup, so it is never copied into the claim payload.
            statement.execute("""
                    UPDATE order_delivery_records
                    SET claim_status = 'UNAVAILABLE',
                        claimed_amount = 0,
                        claim_reserved_amount = 0
                    WHERE accepted_item_data IS NULL
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_order_delivery_receive
                    ON order_delivery_records(order_id, stage, claim_status, created_at)
                    """);
        }
    }

    private void addColumnIfMissing(Connection connection, String column, String definition)
            throws SQLException {
        if (columnExists(connection, column)) return;
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE order_delivery_records ADD COLUMN " + column + " " + definition);
        }
    }

    private boolean tableExists(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("""
                     SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'order_delivery_records'
                     """)) {
            return result.next();
        }
    }

    private boolean columnExists(Connection connection, String column) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA table_info(order_delivery_records)")) {
            while (result.next()) {
                if (column.equalsIgnoreCase(result.getString("name"))) return true;
            }
        }
        return false;
    }
}
