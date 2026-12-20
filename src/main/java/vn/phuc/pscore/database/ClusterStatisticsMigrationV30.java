package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds independent player statistics and team kill totals for each cluster. */
public final class ClusterStatisticsMigrationV30 implements Migration {

    @Override
    public int getVersion() {
        return 30;
    }

    @Override
    public String getDescription() {
        return "Cluster-isolated playtime, kills, and team kill totals";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cluster_player_stats (
                        cluster_id TEXT NOT NULL
                            CHECK (cluster_id IN ('eco', 'survival')),
                        player_uuid TEXT NOT NULL,
                        playtime_seconds INTEGER NOT NULL DEFAULT 0
                            CHECK (playtime_seconds >= 0),
                        kills INTEGER NOT NULL DEFAULT 0
                            CHECK (kills >= 0),
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (cluster_id, player_uuid),
                        FOREIGN KEY (player_uuid)
                            REFERENCES player_accounts(uuid)
                            ON DELETE CASCADE
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_cluster_player_stats_playtime
                    ON cluster_player_stats(cluster_id, playtime_seconds DESC, player_uuid)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_cluster_player_stats_kills
                    ON cluster_player_stats(cluster_id, kills DESC, player_uuid)
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cluster_team_stats (
                        cluster_id TEXT NOT NULL,
                        team_id TEXT NOT NULL,
                        kills INTEGER NOT NULL DEFAULT 0
                            CHECK (kills >= 0),
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (cluster_id, team_id),
                        FOREIGN KEY (cluster_id, team_id)
                            REFERENCES cluster_teams(cluster_id, team_id)
                            ON DELETE CASCADE
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_cluster_team_stats_kills
                    ON cluster_team_stats(kills DESC, cluster_id, team_id)
                    """);
        }
    }
}
