package vn.phuc.pscore.auction.order.delivery;

import vn.phuc.pscore.database.Migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class OrderDeliveryMigrationV3 implements Migration {

    @Override
    public int getVersion() {
        return 3;
    }

    @Override
    public String getDescription() {
        return "Order delivery records";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS order_delivery_records (
                        delivery_id TEXT PRIMARY KEY,
                        order_id TEXT NOT NULL,
                        supplier_uuid TEXT NOT NULL,
                        offered_item_data BLOB NOT NULL,
                        offered_amount INTEGER NOT NULL
                            CHECK(offered_amount > 0),
                        accepted_amount INTEGER NOT NULL
                            CHECK(accepted_amount >= 0),
                        surplus_amount INTEGER NOT NULL
                            CHECK(surplus_amount >= 0),
                        status TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        CHECK(
                            accepted_amount + surplus_amount
                            = offered_amount
                        ),
                        FOREIGN KEY(order_id)
                            REFERENCES player_orders(order_id)
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS
                    idx_order_delivery_order_created
                    ON order_delivery_records(order_id, created_at)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS
                    idx_order_delivery_supplier_created
                    ON order_delivery_records(supplier_uuid, created_at)
                    """);
        }
    }
}
