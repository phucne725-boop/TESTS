
package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds a multi-role table and copies all V7 role assignments without deleting the legacy table. */
public final class MultiRoleMigrationV34 implements Migration {

    @Override
    public int getVersion() {
        return 34;
    }

    @Override
    public String getDescription() {
        return "Multiple role assignments with Donater stacking";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS player_role_assignments (
                        player_uuid TEXT NOT NULL,
                        role_id TEXT NOT NULL,
                        assigned_by TEXT,
                        assigned_at INTEGER NOT NULL,
                        expires_at INTEGER,
                        PRIMARY KEY (player_uuid, role_id),
                        CHECK (expires_at IS NULL OR expires_at > assigned_at)
                    )
                    """);

            if (tableExists(connection, "player_roles")) {
                statement.executeUpdate("""
                        INSERT OR IGNORE INTO player_role_assignments(
                            player_uuid, role_id, assigned_by, assigned_at, expires_at
                        )
                        SELECT player_uuid,
                               CASE
                                   WHEN lower(role_id) IN ('donator', 'donater') THEN 'donater'
                                   ELSE lower(role_id)
                               END,
                               assigned_by, assigned_at, expires_at
                        FROM player_roles
                        """);
            }

            statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_player_role_assignments_expiry
                    ON player_role_assignments(expires_at)
                    WHERE expires_at IS NOT NULL
                    """);

            statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_player_role_assignments_player
                    ON player_role_assignments(player_uuid)
                    """);

            // A player may have only one non-Donater role. Donater has its own
            // separate slot and can coexist with that single primary role.
            statement.executeUpdate("""
                    CREATE UNIQUE INDEX IF NOT EXISTS idx_player_role_one_primary
                    ON player_role_assignments(player_uuid)
                    WHERE lower(role_id) NOT IN ('donater', 'donator')
                    """);

            statement.executeUpdate("""
                    CREATE UNIQUE INDEX IF NOT EXISTS idx_player_role_one_donater
                    ON player_role_assignments(player_uuid)
                    WHERE lower(role_id) IN ('donater', 'donator')
                    """);
        }
    }

    private boolean tableExists(Connection connection, String tableName)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT 1 FROM sqlite_master
                WHERE type = 'table' AND name = ?
                LIMIT 1
                """)) {
            statement.setString(1, tableName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }
}
