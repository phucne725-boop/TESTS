package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds durable rollback checkpoints and isolates ambiguous pre-V13 deliveries. */
public final class AuctionPurchaseRecoveryMigrationV13 implements Migration {

    @Override
    public int getVersion() {
        return 13;
    }

    @Override
    public String getDescription() {
        return "Auction purchase delivery and rollback recovery checkpoints";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        addColumnIfMissing(
                connection,
                "rollback_stage",
                "TEXT NOT NULL DEFAULT 'NONE'"
        );

        /*
         * Before this migration, the journal advanced from BUYER_DEBITED to
         * ITEM_DELIVERED only after touching the inventory. A PENDING row left
         * at BUYER_DEBITED therefore cannot prove whether the buyer already
         * received the item. Do not replay or refund these records automatically.
         */
        try (PreparedStatement update = connection.prepareStatement("""
                UPDATE ps_auction_purchase_history
                SET status = 'NEEDS_REVIEW',
                    rollback_requested = 0,
                    last_error = 'Legacy purchase was interrupted during item delivery. Its inventory outcome is ambiguous; Admin/Helper reconciliation is required.'
                WHERE status = 'PENDING'
                  AND stage = 'BUYER_DEBITED'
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
