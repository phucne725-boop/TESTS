package vn.phuc.pscore.chat;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/** Persistent one-way block relationships. Interaction checks are symmetric. */
public final class ChatBlockRepository {

    private final DatabaseManager database;

    public ChatBlockRepository(DatabaseManager database) {
        this.database = database;
    }

    public Optional<KnownPlayer> findPlayerByName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }

        String sql = """
                SELECT uuid, username
                FROM player_accounts
                WHERE username = ? COLLATE NOCASE
                ORDER BY updated_at DESC
                LIMIT 1
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, name.trim());

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(new KnownPlayer(
                        UUID.fromString(result.getString("uuid")),
                        result.getString("username")
                ));
            }
        } catch (SQLException | IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Could not find player for block operation.",
                    exception
            );
        }
    }

    public boolean block(UUID blockerId, UUID blockedId) {
        validatePair(blockerId, blockedId);

        String sql = """
                INSERT OR IGNORE INTO player_blocks
                    (blocker_uuid, blocked_uuid, created_at)
                VALUES (?, ?, ?)
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, blockerId.toString());
            statement.setString(2, blockedId.toString());
            statement.setLong(3, System.currentTimeMillis());

            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not block player.",
                    exception
            );
        }
    }

    /** Removes only the caller's block. A reverse block remains effective. */
    public boolean unblock(UUID blockerId, UUID blockedId) {
        validatePair(blockerId, blockedId);

        String sql = """
                DELETE FROM player_blocks
                WHERE blocker_uuid = ? AND blocked_uuid = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, blockerId.toString());
            statement.setString(2, blockedId.toString());

            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not unblock player.",
                    exception
            );
        }
    }

    public boolean isBlockedEitherWay(UUID firstId, UUID secondId) {
        if (firstId == null
                || secondId == null
                || firstId.equals(secondId)) {
            return false;
        }

        String sql = """
                SELECT 1
                FROM player_blocks
                WHERE (blocker_uuid = ? AND blocked_uuid = ?)
                   OR (blocker_uuid = ? AND blocked_uuid = ?)
                LIMIT 1
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, firstId.toString());
            statement.setString(2, secondId.toString());
            statement.setString(3, secondId.toString());
            statement.setString(4, firstId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not check player block.",
                    exception
            );
        }
    }

    private void validatePair(UUID blockerId, UUID blockedId) {
        if (blockerId == null || blockedId == null) {
            throw new IllegalArgumentException(
                    "Player UUID cannot be null."
            );
        }

        if (blockerId.equals(blockedId)) {
            throw new IllegalArgumentException(
                    "You cannot block yourself."
            );
        }
    }

    public record KnownPlayer(UUID playerId, String playerName) {
    }
              }
