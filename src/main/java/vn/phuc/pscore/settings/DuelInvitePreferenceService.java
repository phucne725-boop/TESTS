package vn.phuc.pscore.settings;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

/** Stores a player's Duel invitation preference without changing other settings. */
public final class DuelInvitePreferenceService {

    private final DatabaseManager database;

    public DuelInvitePreferenceService(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    /** Existing players and players without a settings row accept invites by default. */
    public boolean isEnabled(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT duel_invites_enabled
                     FROM player_settings
                     WHERE player_uuid = ?
                     """)) {
            statement.setString(1, playerId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return !result.next() || result.getInt("duel_invites_enabled") != 0;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not read Duel invitation preference for " + playerId,
                    exception
            );
        }
    }

    /**
     * Toggles the preference. If no settings row exists, the player's default
     * is enabled, so the first toggle stores disabled without resetting other
     * settings (all other columns use their existing schema defaults).
     */
    public boolean toggle(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        try (Connection connection = database.getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                boolean current = true;
                boolean rowExists;
                try (PreparedStatement select = connection.prepareStatement("""
                        SELECT duel_invites_enabled
                        FROM player_settings
                        WHERE player_uuid = ?
                        """)) {
                    select.setString(1, playerId.toString());
                    try (ResultSet result = select.executeQuery()) {
                        rowExists = result.next();
                        if (rowExists) {
                            current = result.getInt("duel_invites_enabled") != 0;
                        }
                    }
                }

                boolean updated = !current;
                if (rowExists) {
                    try (PreparedStatement update = connection.prepareStatement("""
                            UPDATE player_settings
                            SET duel_invites_enabled = ?, updated_at = ?
                            WHERE player_uuid = ?
                            """)) {
                        update.setInt(1, updated ? 1 : 0);
                        update.setLong(2, System.currentTimeMillis());
                        update.setString(3, playerId.toString());
                        update.executeUpdate();
                    }
                } else {
                    try (PreparedStatement insert = connection.prepareStatement("""
                            INSERT INTO player_settings (
                                player_uuid, duel_invites_enabled, updated_at
                            ) VALUES (?, 0, ?)
                            """)) {
                        insert.setString(1, playerId.toString());
                        insert.setLong(2, System.currentTimeMillis());
                        insert.executeUpdate();
                    }
                }

                connection.commit();
                return updated;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(previousAutoCommit);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not update Duel invitation preference for " + playerId,
                    exception
            );
        }
    }
}
