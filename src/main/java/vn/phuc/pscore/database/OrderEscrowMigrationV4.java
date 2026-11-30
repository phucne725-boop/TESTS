package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class OrderEscrowMigrationV4 implements Migration {

    @Override
    public int getVersion() {
        return 4;
    }

    @Override
    public String getDescription() {
        return "Reserved money escrow for player orders";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS order_money_escrow (
                        order_id TEXT PRIMARY KEY,
                        owner_uuid TEXT NOT NULL,
                        total_amount INTEGER NOT NULL
                            CHECK(total_amount > 0),
                        remaining_amount INTEGER NOT NULL
                            CHECK(remaining_amount >= 0),
                        paid_amount INTEGER NOT NULL DEFAULT 0
                            CHECK(paid_amount >= 0),
                        escrow_status TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        CHECK(remaining_amount + paid_amount <= total_amount),
                        FOREIGN KEY(order_id)
                            REFERENCES player_orders(order_id)
                            ON DELETE RESTRICT
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_order_escrow_owner
                    ON order_money_escrow(owner_uuid, escrow_status)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_order_escrow_status
                    ON order_money_escrow(escrow_status, updated_at)
                    """);
        }
    }
}
