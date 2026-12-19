package vn.phuc.pscore.settings;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

/** Stores independent Spawn/Death RTP choices for each player cluster. */
public final class RespawnPreferenceRepository {

    private final DatabaseManager database;

    public RespawnPreferenceRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public boolean isRespawnToSpawn(UUID playerId) {
        String clusterId = ClusterContextAccess.clusterKey(playerId);
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT respawn_to_spawn
                     FROM player_cluster_respawn_preferences
                     WHERE player_uuid = ? AND cluster_id = ?
                     """)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, clusterId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getInt(1) == 1;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load respawn preference for " + playerId
                            + " in " + clusterId,
                    exception
            );
        }
    }

    public void setRespawnToSpawn(UUID playerId, boolean enabled) {
        String clusterId = ClusterContextAccess.clusterKey(playerId);
        long now = System.currentTimeMillis();
        database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO player_cluster_respawn_preferences (
                        player_uuid, cluster_id, respawn_to_spawn, updated_at
                    ) VALUES (?, ?, ?, ?)
                    ON CONFLICT(player_uuid, cluster_id) DO UPDATE SET
                        respawn_to_spawn = excluded.respawn_to_spawn,
                        updated_at = excluded.updated_at
                    """)) {
                statement.setString(1, playerId.toString());
                statement.setString(2, clusterId);
                statement.setInt(3, enabled ? 1 : 0);
                statement.setLong(4, now);
                statement.executeUpdate();
            }
            return null;
        });
    }

    public boolean toggle(UUID playerId) {
        boolean next = !isRespawnToSpawn(playerId);
        setRespawnToSpawn(playerId, next);
        return next;
    }
}
