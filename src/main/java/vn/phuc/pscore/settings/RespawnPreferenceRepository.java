package vn.phuc.pscore.settings;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

public final class RespawnPreferenceRepository {

    private final DatabaseManager database;

    public RespawnPreferenceRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(
                database,
                "database"
        );
    }

    /**
     * false is the backward-compatible default:
     * existing global Death RTP behavior remains active.
     */
    public boolean isRespawnToSpawn(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT respawn_to_spawn
                     FROM player_respawn_preferences
                     WHERE player_uuid = ?
                     """)) {

            statement.setString(1, playerId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getInt(1) == 1;
            }

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load respawn preference.",
                    exception
            );
        }
    }

    public void setRespawnToSpawn(
            UUID playerId,
            boolean enabled
    ) {
        Objects.requireNonNull(playerId, "playerId");

        long now = System.currentTimeMillis();

        database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO player_respawn_preferences (
                        player_uuid,
                        respawn_to_spawn,
                        updated_at
                    ) VALUES (?, ?, ?)
                    ON CONFLICT(player_uuid) DO UPDATE SET
                        respawn_to_spawn = excluded.respawn_to_spawn,
                        updated_at = excluded.updated_at
                    """)) {

                statement.setString(1, playerId.toString());
                statement.setInt(2, enabled ? 1 : 0);
                statement.setLong(3, now);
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
