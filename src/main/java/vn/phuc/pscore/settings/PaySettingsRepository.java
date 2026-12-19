package vn.phuc.pscore.settings;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

/** Stores sender and receiver Pay preferences independently for each cluster. */
public final class PaySettingsRepository {

    private final DatabaseManager database;

    public PaySettingsRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public PaySettings get(UUID playerId) {
        return get(playerId, ClusterContextAccess.clusterKey(playerId));
    }

    public PaySettings get(UUID playerId, String clusterId) {
        String sql = """
                SELECT allow_sending, allow_receiving
                FROM player_cluster_pay_settings
                WHERE player_uuid = ? AND cluster_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, clusterId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return PaySettings.defaults();
                }
                return new PaySettings(
                        result.getInt("allow_sending") != 0,
                        result.getInt("allow_receiving") != 0
                );
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load Pay settings for " + playerId
                            + " in " + clusterId,
                    exception
            );
        }
    }

    public PaySettings setAllowSending(UUID playerId, boolean enabled) {
        String clusterId = ClusterContextAccess.clusterKey(playerId);
        PaySettings current = get(playerId, clusterId);
        PaySettings updated = new PaySettings(enabled, current.allowReceiving());
        save(playerId, clusterId, updated);
        return updated;
    }

    public PaySettings setAllowReceiving(UUID playerId, boolean enabled) {
        String clusterId = ClusterContextAccess.clusterKey(playerId);
        PaySettings current = get(playerId, clusterId);
        PaySettings updated = new PaySettings(current.allowSending(), enabled);
        save(playerId, clusterId, updated);
        return updated;
    }

    private void save(UUID playerId, String clusterId, PaySettings settings) {
        String sql = """
                INSERT INTO player_cluster_pay_settings (
                    player_uuid, cluster_id, allow_sending, allow_receiving, updated_at
                ) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(player_uuid, cluster_id) DO UPDATE SET
                    allow_sending = excluded.allow_sending,
                    allow_receiving = excluded.allow_receiving,
                    updated_at = excluded.updated_at
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, clusterId);
            statement.setInt(3, settings.allowSending() ? 1 : 0);
            statement.setInt(4, settings.allowReceiving() ? 1 : 0);
            statement.setLong(5, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not save Pay settings for " + playerId
                            + " in " + clusterId,
                    exception
            );
        }
    }

    public record PaySettings(boolean allowSending, boolean allowReceiving) {
        public static PaySettings defaults() {
            return new PaySettings(true, true);
        }
    }
}
