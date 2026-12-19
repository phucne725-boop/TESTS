package vn.phuc.pscore.settings;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/** SQLite repository for communication preferences scoped to one cluster. */
public final class CommunicationSettingsRepository {

    private final DatabaseManager database;

    public CommunicationSettingsRepository(DatabaseManager database) {
        this.database = database;
    }

    public Optional<CommunicationSettings> load(UUID playerId) {
        return load(playerId, ClusterContextAccess.clusterKey(playerId));
    }

    public Optional<CommunicationSettings> load(UUID playerId, String clusterId) {
        String sql = """
                SELECT public_chat_enabled,
                       private_messages_enabled,
                       death_announcements_enabled
                FROM player_cluster_communication_settings
                WHERE player_uuid = ? AND cluster_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, clusterId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }
                return Optional.of(new CommunicationSettings(
                        playerId,
                        result.getInt("public_chat_enabled") != 0,
                        result.getInt("private_messages_enabled") != 0,
                        result.getInt("death_announcements_enabled") != 0
                ));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load communication settings for " + playerId
                            + " in " + clusterId,
                    exception
            );
        }
    }

    public void save(CommunicationSettings settings) {
        save(settings, ClusterContextAccess.clusterKey(settings.playerId()));
    }

    public void save(CommunicationSettings settings, String clusterId) {
        String sql = """
                INSERT INTO player_cluster_communication_settings (
                    player_uuid, cluster_id,
                    public_chat_enabled, private_messages_enabled,
                    death_announcements_enabled, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(player_uuid, cluster_id) DO UPDATE SET
                    public_chat_enabled = excluded.public_chat_enabled,
                    private_messages_enabled = excluded.private_messages_enabled,
                    death_announcements_enabled = excluded.death_announcements_enabled,
                    updated_at = excluded.updated_at
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, settings.playerId().toString());
            statement.setString(2, clusterId);
            statement.setInt(3, settings.publicChatEnabled() ? 1 : 0);
            statement.setInt(4, settings.privateMessagesEnabled() ? 1 : 0);
            statement.setInt(5, settings.deathAnnouncementsEnabled() ? 1 : 0);
            statement.setLong(6, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not save communication settings for " + settings.playerId()
                            + " in " + clusterId,
                    exception
            );
        }
    }
}
