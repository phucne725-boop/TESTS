
package vn.phuc.pscore.stats;

import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Persists player and team leaderboard statistics independently per cluster. */
public final class ClusterStatisticsRepository {

    private final DatabaseManager database;

    public ClusterStatisticsRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    /** Adds playtime updates for many online players using one SQLite transaction. */
    public void addPlaytimeBatch(List<PlaytimeUpdate> updates) {
        if (updates == null || updates.isEmpty()) {
            return;
        }

        long now = Instant.now().getEpochSecond();
        database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO cluster_player_stats (
                        cluster_id, player_uuid, playtime_seconds, kills, updated_at
                    ) VALUES (?, ?, ?, 0, ?)
                    ON CONFLICT(cluster_id, player_uuid) DO UPDATE SET
                        playtime_seconds = cluster_player_stats.playtime_seconds
                            + excluded.playtime_seconds,
                        updated_at = excluded.updated_at
                    """)) {
                for (PlaytimeUpdate update : updates) {
                    if (update.seconds() <= 0L) {
                        continue;
                    }
                    statement.setString(1, normalizeCluster(update.clusterId()));
                    statement.setString(2, update.playerId().toString());
                    statement.setLong(3, update.seconds());
                    statement.setLong(4, now);
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            return null;
        });
    }

    /** Records one player death in the relevant cluster. Requires schema V31. */
    public void recordDeath(String clusterId, UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        String cluster = normalizeCluster(clusterId);
        long now = Instant.now().getEpochSecond();

        database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO cluster_player_stats (
                        cluster_id, player_uuid, playtime_seconds, kills,
                        updated_at, deaths
                    ) VALUES (?, ?, 0, 0, ?, 1)
                    ON CONFLICT(cluster_id, player_uuid) DO UPDATE SET
                        deaths = cluster_player_stats.deaths + 1,
                        updated_at = excluded.updated_at
                    """)) {
                statement.setString(1, cluster);
                statement.setString(2, playerId.toString());
                statement.setLong(3, now);
                statement.executeUpdate();
            }
            return null;
        });
    }

    /**
     * Records a killer in the current cluster. A team kill is credited only
     * when both players belong to teams in that cluster and those teams differ.
     */
    public void recordKill(
            String clusterId,
            UUID killerId,
            UUID victimId
    ) {
        Objects.requireNonNull(killerId, "killerId");
        Objects.requireNonNull(victimId, "victimId");
        if (killerId.equals(victimId)) {
            return;
        }

        String cluster = normalizeCluster(clusterId);
        long now = Instant.now().getEpochSecond();
        database.getTransactions().execute(connection -> {
            incrementPlayerKill(connection, cluster, killerId, now);

            String killerTeam = findTeamId(connection, cluster, killerId);
            if (killerTeam == null) {
                return null;
            }
            String victimTeam = findTeamId(connection, cluster, victimId);
            if (victimTeam == null || killerTeam.equals(victimTeam)) {
                return null;
            }

            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO cluster_team_stats (
                        cluster_id, team_id, kills, updated_at
                    ) VALUES (?, ?, 1, ?)
                    ON CONFLICT(cluster_id, team_id) DO UPDATE SET
                        kills = cluster_team_stats.kills + 1,
                        updated_at = excluded.updated_at
                    """)) {
                statement.setString(1, cluster);
                statement.setString(2, killerTeam);
                statement.setLong(3, now);
                statement.executeUpdate();
            }
            return null;
        });
    }

    private void incrementPlayerKill(
            Connection connection,
            String cluster,
            UUID playerId,
            long now
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO cluster_player_stats (
                    cluster_id, player_uuid, playtime_seconds, kills, updated_at
                ) VALUES (?, ?, 0, 1, ?)
                ON CONFLICT(cluster_id, player_uuid) DO UPDATE SET
                    kills = cluster_player_stats.kills + 1,
                    updated_at = excluded.updated_at
                """)) {
            statement.setString(1, cluster);
            statement.setString(2, playerId.toString());
            statement.setLong(3, now);
            statement.executeUpdate();
        }
    }

    private String findTeamId(
            Connection connection,
            String cluster,
            UUID playerId
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT team_id
                FROM cluster_team_members
                WHERE cluster_id = ? AND player_uuid = ?
                LIMIT 1
                """)) {
            statement.setString(1, cluster);
            statement.setString(2, playerId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString("team_id") : null;
            }
        }
    }

    private String normalizeCluster(String clusterId) {
        ClusterId cluster = ClusterId.fromKey(clusterId);
        if (cluster == null) {
            throw new IllegalArgumentException(
                    "Unsupported cluster: " + clusterId
            );
        }
        return cluster.key();
    }

    public record PlaytimeUpdate(
            String clusterId,
            UUID playerId,
            long seconds
    ) {
        public PlaytimeUpdate {
            Objects.requireNonNull(clusterId, "clusterId");
            Objects.requireNonNull(playerId, "playerId");
            if (seconds < 0L) {
                throw new IllegalArgumentException(
                        "Playtime seconds cannot be negative."
                );
            }
        }
    }
}
