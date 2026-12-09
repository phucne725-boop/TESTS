package vn.phuc.pscore.moderation;

import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/** SQLite storage for active player bans. */
public final class PlayerBanRepository {

    private final DatabaseManager database;

    public PlayerBanRepository(DatabaseManager database) {
        this.database = database;
    }

    public void save(PlayerBan ban) {
        String sql = """
                INSERT INTO player_bans (
                    player_uuid, player_name, banned_by_uuid, banned_by_name,
                    reason, created_at, expires_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(player_uuid) DO UPDATE SET
                    player_name = excluded.player_name,
                    banned_by_uuid = excluded.banned_by_uuid,
                    banned_by_name = excluded.banned_by_name,
                    reason = excluded.reason,
                    created_at = excluded.created_at,
                    expires_at = excluded.expires_at
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, ban.playerId().toString());
            statement.setString(2, ban.playerName());

            if (ban.bannedById() == null) {
                statement.setNull(3, java.sql.Types.VARCHAR);
            } else {
                statement.setString(3, ban.bannedById().toString());
            }

            statement.setString(4, ban.bannedByName());
            statement.setString(5, ban.reason());
            statement.setLong(6, ban.createdAtMillis());

            if (ban.expiresAtMillis() == null) {
                statement.setNull(7, java.sql.Types.BIGINT);
            } else {
                statement.setLong(7, ban.expiresAtMillis());
            }

            statement.executeUpdate();

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not save player ban.",
                    exception
            );
        }
    }

    public Optional<PlayerBan> find(UUID playerId) {
        String sql = """
                SELECT player_uuid, player_name, banned_by_uuid, banned_by_name,
                       reason, created_at, expires_at
                FROM player_bans
                WHERE player_uuid = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                String bannedBy = result.getString("banned_by_uuid");
                long expiryValue = result.getLong("expires_at");
                Long expiry = result.wasNull() ? null : expiryValue;

                return Optional.of(new PlayerBan(
                        UUID.fromString(result.getString("player_uuid")),
                        result.getString("player_name"),
                        bannedBy == null ? null : UUID.fromString(bannedBy),
                        result.getString("banned_by_name"),
                        result.getString("reason"),
                        result.getLong("created_at"),
                        expiry
                ));
            }

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not read player ban.",
                    exception
            );
        }
    }

    /** Finds the most recent ban record for a stored player name. */
    public Optional<PlayerBan> findByName(String playerName) {
        if (playerName == null || playerName.isBlank()) {
            return Optional.empty();
        }

        String sql = """
                SELECT player_uuid, player_name, banned_by_uuid, banned_by_name,
                       reason, created_at, expires_at
                FROM player_bans
                WHERE player_name = ? COLLATE NOCASE
                ORDER BY created_at DESC
                LIMIT 1
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerName.trim());

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                String bannedBy = result.getString("banned_by_uuid");
                long expiryValue = result.getLong("expires_at");
                Long expiry = result.wasNull() ? null : expiryValue;

                return Optional.of(new PlayerBan(
                        UUID.fromString(result.getString("player_uuid")),
                        result.getString("player_name"),
                        bannedBy == null ? null : UUID.fromString(bannedBy),
                        result.getString("banned_by_name"),
                        result.getString("reason"),
                        result.getLong("created_at"),
                        expiry
                ));
            }

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not find player ban by name.",
                    exception
            );
        }
    }

    public boolean delete(UUID playerId) {
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM player_bans WHERE player_uuid = ?"
             )) {

            statement.setString(1, playerId.toString());
            return statement.executeUpdate() > 0;

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not remove player ban.",
                    exception
            );
        }
    }
}
