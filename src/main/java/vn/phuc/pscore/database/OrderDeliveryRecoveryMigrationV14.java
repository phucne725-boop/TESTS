package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public final class OrderDeliveryRecoveryMigrationV14
        implements Migration {

    @Override
    public int getVersion() {
        return 14;
    }

    @Override
    public String getDescription() {
        return "Order delivery recovery stages and enchantment requirements";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        addColumnIfMissing(
                connection,
                "player_orders",
                "required_enchantments",
                "TEXT NOT NULL DEFAULT ''"
        );

        addColumnIfMissing(
                connection,
                "order_delivery_records",
                "stage",
                "TEXT NOT NULL DEFAULT 'PREPARED'"
        );

        addColumnIfMissing(
                connection,
                "order_delivery_records",
                "failure_reason",
                "TEXT NOT NULL DEFAULT ''"
        );

        migrateLegacyStages(connection);

        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS
                    idx_order_delivery_recovery
                    ON order_delivery_records(stage, updated_at)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS
                    idx_order_delivery_supplier_stage
                    ON order_delivery_records(
                        supplier_uuid,
                        stage,
                        updated_at
                    )
                    """);
        }
    }

    private void migrateLegacyStages(
            Connection connection
    ) throws SQLException {

        /*
         * Các bản ghi cũ chỉ lưu status, không lưu checkpoint lấy vật phẩm.
         * Vì vậy PREPARED cũ được chuyển sang NEEDS_REVIEW.
         */
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    UPDATE order_delivery_records
                    SET stage = CASE
                        WHEN status IN (
                            'COMPLETED',
                            'REJECTED',
                            'CANCELLED'
                        )
                            THEN 'SETTLED'

                        WHEN status = 'NEEDS_REVIEW'
                            THEN 'NEEDS_REVIEW'

                        ELSE 'NEEDS_REVIEW'
                    END
                    """);
        }
    }

    private void addColumnIfMissing(
            Connection connection,
            String table,
            String column,
            String definition
    ) throws SQLException {

        if (hasColumn(connection, table, column)) {
            return;
        }

        String sql = "ALTER TABLE " + table
                + " ADD COLUMN " + column
                + " " + definition;

        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private boolean hasColumn(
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
