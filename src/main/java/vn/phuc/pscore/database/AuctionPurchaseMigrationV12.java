package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds durable AH purchase checkpoints and idempotent sale receipts. */
public final class AuctionPurchaseMigrationV12 implements Migration {

    @Override
    public int getVersion() {
        return 12;
    }

    @Override
    public String getDescription() {
        return "Durable auction purchase recovery journal";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ps_auction_purchase_history (
                        request_id TEXT PRIMARY KEY,
                        listing_id TEXT NOT NULL,
                        buyer_uuid TEXT NOT NULL,
                        seller_uuid TEXT NOT NULL,
                        item_type TEXT NOT NULL,
                        item_amount INTEGER NOT NULL,
                        price INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        item_data TEXT NOT NULL DEFAULT '',
                        stage TEXT NOT NULL DEFAULT 'CREATED',
                        rollback_requested INTEGER NOT NULL DEFAULT 0,
                        last_error TEXT NOT NULL DEFAULT ''
                    )
                    """);
        }

        addColumnIfMissing(
                connection,
                "item_data",
                "TEXT NOT NULL DEFAULT ''"
        );
        addColumnIfMissing(
                connection,
                "stage",
                "TEXT NOT NULL DEFAULT 'CREATED'"
        );
        addColumnIfMissing(
                connection,
                "rollback_requested",
                "INTEGER NOT NULL DEFAULT 0"
        );
        addColumnIfMissing(
                connection,
                "last_error",
                "TEXT NOT NULL DEFAULT ''"
        );

        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ps_auction_reservations (
                        listing_id TEXT PRIMARY KEY,
                        buyer_uuid TEXT NOT NULL,
                        transaction_id TEXT NOT NULL UNIQUE,
                        reserved_at INTEGER NOT NULL
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ps_auction_sales (
                        listing_id TEXT PRIMARY KEY,
                        transaction_id TEXT NOT NULL UNIQUE,
                        buyer_uuid TEXT NOT NULL,
                        seller_uuid TEXT NOT NULL,
                        completed_at INTEGER NOT NULL
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_ps_auction_purchase_pending
                    ON ps_auction_purchase_history(buyer_uuid, status, created_at)
                    """);
        }

        // Old unresolved rows do not contain enough item data to be replayed safely.
        try (PreparedStatement update = connection.prepareStatement("""
                UPDATE ps_auction_purchase_history
                SET status = 'NEEDS_REVIEW',
                    last_error = 'Legacy pending purchase has no serialized item snapshot; manual reconciliation required.'
                WHERE status = 'PENDING'
                  AND (item_data IS NULL OR item_data = '')
                """)) {
            update.executeUpdate();
        }
    }

    private static void addColumnIfMissing(
            Connection connection,
            String columnName,
            String definition
    ) throws SQLException {
        boolean found = false;

        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "PRAGMA table_info(ps_auction_purchase_history)")) {
            while (result.next()) {
                if (columnName.equalsIgnoreCase(result.getString("name"))) {
                    found = true;
                    break;
                }
            }
        }

        if (!found) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(
                        "ALTER TABLE ps_auction_purchase_history ADD COLUMN "
                                + columnName + " " + definition
                );
            }
        }
    }
}
