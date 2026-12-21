
package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds per-cluster deaths and backfills pre-leaderboard lifetime statistics. */
public final class ClusterStatisticsBackfillMigrationV31 implements Migration {

    @Override
    public int getVersion() {
        return 31;
    }

    @Override
    public String getDescription() {
        return "Backfill legacy playtime, kills and deaths into Eco cluster statistics";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        addDeathsColumnIfMissing(connection);
        backfillLegacyStatistics(connection);
        createDeathsIndex(connection);
    }

    private void addDeathsColumnIfMissing(Connection connection)
            throws SQLException {
        if (hasColumn(connection, "cluster_player_stats", "deaths")) {
            return;
        }

        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    ALTER TABLE cluster_player_stats
                    ADD COLUMN deaths INTEGER NOT NULL DEFAULT 0
                        CHECK (deaths >= 0)
                    """);
        }
    }

    private boolean hasColumn(
            Connection connection,
            String tableName,
            String columnName
    ) throws SQLException {
        if (!tableName.equals("cluster_player_stats")) {
            throw new IllegalArgumentException("Unexpected table name.");
        }

        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "PRAGMA table_info(cluster_player_stats)")) {
            while (result.next()) {
                if (columnName.equalsIgnoreCase(result.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Before cluster leaderboards existed, lifetime values were stored only in
     * player_stats. V30 created the per-cluster table but did not migrate those
     * values, so the Eco leaderboard appeared to start at zero.
     *
     * The difference between the lifetime total and values already recorded in
     * either cluster is imported into Eco exactly once by this versioned
     * migration. That preserves older Eco playtime and avoids counting time
     * already tracked by the cluster system a second time.
     */
    private void backfillLegacyStatistics(Connection connection)
            throws SQLException {
        String sql = """
                WITH cluster_totals AS (
                    SELECT player_uuid,
                           COALESCE(SUM(playtime_seconds), 0) AS playtime_total,
                           COALESCE(SUM(kills), 0) AS kills_total,
                           COALESCE(SUM(deaths), 0) AS deaths_total
                    FROM cluster_player_stats
                    GROUP BY player_uuid
                ),
                legacy_deltas AS (
                    SELECT p.uuid AS player_uuid,
                           CASE
                               WHEN p.playtime_seconds > COALESCE(c.playtime_total, 0)
                               THEN p.playtime_seconds - COALESCE(c.playtime_total, 0)
                               ELSE 0
                           END AS playtime_delta,
                           CASE
                               WHEN p.kills > COALESCE(c.kills_total, 0)
                               THEN p.kills - COALESCE(c.kills_total, 0)
                               ELSE 0
                           END AS kills_delta,
                           CASE
                               WHEN p.deaths > COALESCE(c.deaths_total, 0)
                               THEN p.deaths - COALESCE(c.deaths_total, 0)
                               ELSE 0
                           END AS deaths_delta
                    FROM player_stats p
                    LEFT JOIN cluster_totals c ON c.player_uuid = p.uuid
                )
                INSERT INTO cluster_player_stats (
                    cluster_id,
                    player_uuid,
                    playtime_seconds,
                    kills,
                    updated_at,
                    deaths
                )
                SELECT 'eco',
                       player_uuid,
                       playtime_delta,
                       kills_delta,
                       ?,
                       deaths_delta
                FROM legacy_deltas
                WHERE playtime_delta > 0
                   OR kills_delta > 0
                   OR deaths_delta > 0
                ON CONFLICT(cluster_id, player_uuid) DO UPDATE SET
                    playtime_seconds = cluster_player_stats.playtime_seconds
                        + excluded.playtime_seconds,
                    kills = cluster_player_stats.kills + excluded.kills,
                    deaths = cluster_player_stats.deaths + excluded.deaths,
                    updated_at = excluded.updated_at
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, System.currentTimeMillis() / 1000L);
            statement.executeUpdate();
        }
    }

    private void createDeathsIndex(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_cluster_player_stats_deaths
                    ON cluster_player_stats(cluster_id, deaths DESC, player_uuid)
                    """);
        }
    }
}
