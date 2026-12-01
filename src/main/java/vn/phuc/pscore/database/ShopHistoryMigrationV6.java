package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class ShopHistoryMigrationV6 implements Migration {

    @Override
    public int getVersion() {
        return 6;
    }

    @Override
    public String getDescription() {
        return "Persistent shop purchase history";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE IF NOT EXISTS shop_purchase_history (
                    purchase_id TEXT PRIMARY KEY,
                    player_uuid TEXT NOT NULL,
                    player_name TEXT NOT NULL,
                    material_key TEXT NOT NULL,
                    amount INTEGER NOT NULL CHECK(amount > 0),
                    unit_price INTEGER NOT NULL CHECK(unit_price > 0),
                    total_price INTEGER NOT NULL CHECK(total_price > 0),
                    created_at INTEGER NOT NULL
                )
                """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_shop_history_player
                ON shop_purchase_history(player_uuid, created_at DESC)
                """);
        }
    }
}
