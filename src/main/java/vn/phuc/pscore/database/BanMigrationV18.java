package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Stores temporary and permanent player bans. */
public final class BanMigrationV18 implements Migration {

    @Override
    public int getVersion() {
        return 18;
    }

    @Override
    public String getDescription() {
        return "Persistent player bans";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_bans (
                        player_uuid TEXT PRIMARY KEY,
                        player_name TEXT NOT NULL,
                        banned_by_uuid TEXT,
                        banned_by_name TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        expires_at INTEGER
                    )
                    """);
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_bans_expiry
                    ON player_bans(expires_at)
                    """);
        }
    }
}
