package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Creates cluster-isolated teams, memberships, and shared team chests. */
public final class ClusterTeamMigrationV26 implements Migration {

    @Override
    public int getVersion() {
        return 26;
    }

    @Override
    public String getDescription() {
        return "Cluster-scoped teams and shared team chests";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cluster_teams (
                        cluster_id TEXT NOT NULL,
                        team_id TEXT NOT NULL,
                        team_name TEXT NOT NULL COLLATE NOCASE,
                        color TEXT NOT NULL DEFAULT 'AQUA',
                        owner_uuid TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (cluster_id, team_id),
                        UNIQUE (cluster_id, team_name)
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cluster_team_members (
                        cluster_id TEXT NOT NULL,
                        team_id TEXT NOT NULL,
                        player_uuid TEXT NOT NULL,
                        player_name TEXT NOT NULL,
                        member_role TEXT NOT NULL DEFAULT 'MEMBER',
                        joined_at INTEGER NOT NULL,
                        PRIMARY KEY (cluster_id, player_uuid),
                        FOREIGN KEY (cluster_id, team_id)
                            REFERENCES cluster_teams(cluster_id, team_id)
                            ON DELETE CASCADE
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_cluster_team_members_team
                    ON cluster_team_members(cluster_id, team_id, joined_at)
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cluster_team_chests (
                        cluster_id TEXT NOT NULL,
                        team_id TEXT NOT NULL,
                        contents BLOB NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (cluster_id, team_id),
                        FOREIGN KEY (cluster_id, team_id)
                            REFERENCES cluster_teams(cluster_id, team_id)
                            ON DELETE CASCADE
                    )
                    """);
        }
    }
}
