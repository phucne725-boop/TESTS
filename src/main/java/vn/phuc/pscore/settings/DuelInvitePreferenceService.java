package vn.phuc.pscore.settings;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

/** Stores Duel invitation preferences for the player's currently active cluster. */
public final class DuelInvitePreferenceService {

    private final DatabaseManager database;

    public DuelInvitePreferenceService(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public boolean isEnabled(UUID playerId) {
        String clusterId = ClusterContextAccess.clusterKey(playerId);
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT duel_invites_enabled
                     FROM player_cluster_settings
                     WHERE player_uuid = ? AND cluster_id = ?
                     """)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, clusterId);
            try (ResultSet result = statement.executeQuery()) {
                return !result.next() || result.getInt("duel_invites_enabled") != 0;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not read Duel invitation preference for " + playerId
                            + " in " + clusterId,
                    exception
            );
        }
    }

    public boolean toggle(UUID playerId) {
        String clusterId = ClusterContextAccess.clusterKey(playerId);
        long now = System.currentTimeMillis();
        return database.getTransactions().execute(connection -> {
            boolean enabled = true;
            try (PreparedStatement select = connection.prepareStatement("""
                    SELECT duel_invites_enabled
                    FROM player_cluster_settings
                    WHERE player_uuid = ? AND cluster_id = ?
                    """)) {
                select.setString(1, playerId.toString());
                select.setString(2, clusterId);
                try (ResultSet result = select.executeQuery()) {
                    if (result.next()) {
                        enabled = result.getInt("duel_invites_enabled") != 0;
                    }
                }
            }

            boolean updated = !enabled;
            try (PreparedStatement upsert = connection.prepareStatement("""
                    INSERT INTO player_cluster_settings (
                        player_uuid, cluster_id, duel_invites_enabled, updated_at
                    ) VALUES (?, ?, ?, ?)
                    ON CONFLICT(player_uuid, cluster_id) DO UPDATE SET
                        duel_invites_enabled = excluded.duel_invites_enabled,
                        updated_at = excluded.updated_at
                    """)) {
                upsert.setString(1, playerId.toString());
                upsert.setString(2, clusterId);
                upsert.setInt(3, updated ? 1 : 0);
                upsert.setLong(4, now);
                upsert.executeUpdate();
            }
            return updated;
        });
    }
}
