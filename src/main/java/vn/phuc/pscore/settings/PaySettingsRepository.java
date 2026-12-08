package vn.phuc.pscore.settings;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

/** Stores the sender and receiver Pay preferences independently. */
public final class PaySettingsRepository {

    private final DatabaseManager database;

    public PaySettingsRepository(DatabaseManager database) {
        this.database = database;
    }

    public PaySettings get(UUID playerId) {
        String sql = """
                SELECT allow_sending, allow_receiving
                FROM player_pay_settings
                WHERE player_uuid = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());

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
                    "Could not load Pay settings.",
                    exception
            );
        }
    }

    public PaySettings setAllowSending(
            UUID playerId,
            boolean enabled
    ) {
        PaySettings current = get(playerId);

        PaySettings updated = new PaySettings(
                enabled,
                current.allowReceiving()
        );

        save(playerId, updated);
        return updated;
    }

    public PaySettings setAllowReceiving(
            UUID playerId,
            boolean enabled
    ) {
        PaySettings current = get(playerId);

        PaySettings updated = new PaySettings(
                current.allowSending(),
                enabled
        );

        save(playerId, updated);
        return updated;
    }

    private void save(UUID playerId, PaySettings settings) {
        String sql = """
                INSERT INTO player_pay_settings
                    (player_uuid, allow_sending, allow_receiving, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(player_uuid) DO UPDATE SET
                    allow_sending = excluded.allow_sending,
                    allow_receiving = excluded.allow_receiving,
                    updated_at = excluded.updated_at
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());
            statement.setInt(2, settings.allowSending() ? 1 : 0);
            statement.setInt(3, settings.allowReceiving() ? 1 : 0);
            statement.setLong(4, System.currentTimeMillis());

            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not save Pay settings.",
                    exception
            );
        }
    }

    public record PaySettings(
            boolean allowSending,
            boolean allowReceiving
    ) {
        public static PaySettings defaults() {
            return new PaySettings(true, true);
        }
    }
}
