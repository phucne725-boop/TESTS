package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Creates persistent player role assignments. */
public final class RoleMigrationV7 implements Migration {

    @Override
    public int getVersion() {
        return 7;
    }

    @Override
    public String getDescription() {
        return "Persistent player role assignments";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_roles (
                        player_uuid TEXT PRIMARY KEY NOT NULL,
                        role_id TEXT NOT NULL,
                        assigned_by TEXT,
                        assigned_at INTEGER NOT NULL,
                        expires_at INTEGER,
                        CHECK (expires_at IS NULL OR expires_at > assigned_at)
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_roles_expiry
                    ON player_roles(expires_at)
                    WHERE expires_at IS NOT NULL
                    """);
        }
    }
}
