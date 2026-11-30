package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class SellPriceMigrationV5 implements Migration {

    @Override
    public int getVersion() {
        return 5;
    }

    @Override
    public String getDescription() {
        return "Persistent sell prices and price audit history";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS sell_prices (
                        material_key TEXT PRIMARY KEY,
                        unit_price INTEGER NOT NULL
                            CHECK(unit_price >= 0),
                        enabled INTEGER NOT NULL
                            CHECK(enabled IN (0, 1)),
                        updated_at INTEGER NOT NULL
                            CHECK(updated_at >= 0)
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_sell_prices_enabled
                    ON sell_prices(enabled, material_key)
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS sell_price_audit (
                        audit_id TEXT PRIMARY KEY,
                        material_key TEXT NOT NULL,
                        action TEXT NOT NULL,
                        previous_price INTEGER,
                        new_price INTEGER,
                        actor_uuid TEXT,
                        actor_name TEXT NOT NULL,
                        details TEXT,
                        created_at INTEGER NOT NULL
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_sell_price_audit_material
                    ON sell_price_audit(material_key, created_at DESC)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_sell_price_audit_actor
                    ON sell_price_audit(actor_uuid, created_at DESC)
                    """);
        }
    }
}
