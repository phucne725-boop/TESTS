package vn.phuc.pscore.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.database.DatabaseManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** SQLite persistence for the Discord bridge. It never edits Minecraft account data. */
public final class DiscordRepository {

    private final DatabaseManager database;

    public DiscordRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public boolean createLinkCode(String code, String discordId, int lifetimeSeconds) {
        validateDiscordId(discordId);
        validateCode(code);
        int lifetime = Math.max(1, Math.min(300, lifetimeSeconds));
        long now = Instant.now().getEpochSecond();

        String linkedSql = "SELECT 1 FROM discord_account_links WHERE discord_id = ?";
        String deleteSql = "DELETE FROM discord_link_codes WHERE discord_id = ? OR expires_at <= ?";
        String insertSql = """
                INSERT INTO discord_link_codes(code_hash, discord_id, created_at, expires_at)
                VALUES(?,?,?,?)
                """;

        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement linked = connection.prepareStatement(linkedSql)) {
                    linked.setString(1, discordId);
                    try (ResultSet result = linked.executeQuery()) {
                        if (result.next()) {
                            connection.rollback();
                            return false;
                        }
                    }
                }

                try (PreparedStatement delete = connection.prepareStatement(deleteSql)) {
                    delete.setString(1, discordId);
                    delete.setLong(2, now);
                    delete.executeUpdate();
                }

                try (PreparedStatement insert = connection.prepareStatement(insertSql)) {
                    insert.setString(1, hashCode(code));
                    insert.setString(2, discordId);
                    insert.setLong(3, now);
                    insert.setLong(4, now + lifetime);
                    insert.executeUpdate();
                }
                connection.commit();
                return true;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new DatabaseException("Could not create a Discord link code.", exception);
        }
    }

    /** Consumes a valid one-time code and atomically creates the one-to-one link. */
    public Optional<String> consumeLinkCode(UUID minecraftUuid, String playerName, String code) {
        Objects.requireNonNull(minecraftUuid, "minecraftUuid");
        validateCode(code);
        long now = Instant.now().getEpochSecond();
        String hash = hashCode(code);

        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String discordId;
                long expiresAt;
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT discord_id, expires_at FROM discord_link_codes WHERE code_hash = ?")) {
                    select.setString(1, hash);
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return Optional.empty();
                        }
                        discordId = result.getString("discord_id");
                        expiresAt = result.getLong("expires_at");
                    }
                }

                if (expiresAt <= now) {
                    try (PreparedStatement delete = connection.prepareStatement(
                            "DELETE FROM discord_link_codes WHERE code_hash = ?")) {
                        delete.setString(1, hash);
                        delete.executeUpdate();
                    }
                    connection.commit();
                    return Optional.empty();
                }

                try (PreparedStatement alreadyLinked = connection.prepareStatement("""
                        SELECT 1 FROM discord_account_links
                        WHERE minecraft_uuid = ? OR discord_id = ?
                        """)) {
                    alreadyLinked.setString(1, minecraftUuid.toString());
                    alreadyLinked.setString(2, discordId);
                    try (ResultSet result = alreadyLinked.executeQuery()) {
                        if (result.next()) {
                            throw new IllegalStateException(
                                    "Tài khoản Minecraft hoặc Discord đã được liên kết với tài khoản khác.");
                        }
                    }
                }

                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO discord_account_links(minecraft_uuid, discord_id, linked_at)
                        VALUES(?,?,?)
                        """)) {
                    insert.setString(1, minecraftUuid.toString());
                    insert.setString(2, discordId);
                    insert.setLong(3, now);
                    insert.executeUpdate();
                }

                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM discord_link_codes WHERE code_hash = ?")) {
                    delete.setString(1, hash);
                    delete.executeUpdate();
                }

                JsonObject payload = new JsonObject();
                payload.addProperty("minecraftUuid", minecraftUuid.toString());
                payload.addProperty("minecraftName", safePlayerName(playerName, minecraftUuid));
                payload.addProperty("discordId", discordId);
                payload.addProperty("linkedAt", now);
                insertOutbox(connection, "account_linked", null, payload, now);

                connection.commit();
                return Optional.of(discordId);
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new DatabaseException("Could not complete a Discord account link.", exception);
        }
    }

    public Optional<String> findDiscordId(UUID minecraftUuid) {
        Objects.requireNonNull(minecraftUuid, "minecraftUuid");
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT discord_id FROM discord_account_links WHERE minecraft_uuid = ?")) {
            statement.setString(1, minecraftUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(result.getString(1)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DatabaseException("Could not find the linked Discord account.", exception);
        }
    }

    public Optional<UUID> findMinecraftUuid(String discordId) {
        validateDiscordId(discordId);
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT minecraft_uuid FROM discord_account_links WHERE discord_id = ?")) {
            statement.setString(1, discordId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(UUID.fromString(result.getString(1)))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DatabaseException("Could not find the linked Minecraft account.", exception);
        }
    }

    public Optional<UnlinkedAccount> unlinkByDiscordId(String discordId) {
        validateDiscordId(discordId);
        return unlink("discord_id", discordId);
    }

    public Optional<UnlinkedAccount> unlinkByMinecraftUuid(UUID minecraftUuid) {
        Objects.requireNonNull(minecraftUuid, "minecraftUuid");
        return unlink("minecraft_uuid", minecraftUuid.toString());
    }

    private Optional<UnlinkedAccount> unlink(String column, String value) {
        if (!column.equals("discord_id") && !column.equals("minecraft_uuid")) {
            throw new IllegalArgumentException("Unsupported link lookup column.");
        }
        long now = Instant.now().getEpochSecond();
        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                UUID uuid;
                String discordId;
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT minecraft_uuid, discord_id FROM discord_account_links WHERE " + column + " = ?")) {
                    select.setString(1, value);
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return Optional.empty();
                        }
                        uuid = UUID.fromString(result.getString("minecraft_uuid"));
                        discordId = result.getString("discord_id");
                    }
                }

                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM discord_account_links WHERE minecraft_uuid = ?")) {
                    delete.setString(1, uuid.toString());
                    delete.executeUpdate();
                }
                try (PreparedStatement deleteCodes = connection.prepareStatement(
                        "DELETE FROM discord_link_codes WHERE discord_id = ?")) {
                    deleteCodes.setString(1, discordId);
                    deleteCodes.executeUpdate();
                }

                JsonObject payload = new JsonObject();
                payload.addProperty("minecraftUuid", uuid.toString());
                payload.addProperty("discordId", discordId);
                payload.addProperty("unlinkedAt", now);
                insertOutbox(connection, "account_unlinked", null, payload, now);
                connection.commit();
                return Optional.of(new UnlinkedAccount(uuid, discordId));
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new DatabaseException("Could not unlink the Discord account.", exception);
        }
    }

    public void enqueueEvent(String eventType, String cluster, JsonObject payload) {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(payload, "payload");
        try (Connection connection = database.getConnection()) {
            insertOutbox(connection, eventType, cluster, payload, Instant.now().getEpochSecond());
        } catch (SQLException exception) {
            throw new DatabaseException("Could not queue a Discord bridge event.", exception);
        }
    }

    public JsonArray readPendingEvents(int limit) {
        int safeLimit = Math.max(1, Math.min(100, limit));
        JsonArray events = new JsonArray();
        String sql = """
                SELECT id, event_type, cluster, payload_json, created_at
                FROM discord_event_outbox
                WHERE acknowledged_at IS NULL
                ORDER BY id ASC
                LIMIT ?
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, safeLimit);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    JsonObject event = new JsonObject();
                    event.addProperty("id", result.getLong("id"));
                    event.addProperty("eventType", result.getString("event_type"));
                    String cluster = result.getString("cluster");
                    if (cluster == null) {
                        event.add("cluster", null);
                    } else {
                        event.addProperty("cluster", cluster);
                    }
                    JsonElement payload = JsonParser.parseString(result.getString("payload_json"));
                    event.add("payload", payload);
                    event.addProperty("createdAt", result.getLong("created_at"));
                    events.add(event);
                }
            }
            return events;
        } catch (SQLException | RuntimeException exception) {
            throw new DatabaseException("Could not read pending Discord events.", exception);
        }
    }

    public int acknowledgeEvents(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        String sql = "UPDATE discord_event_outbox SET acknowledged_at = ? "
                + "WHERE id = ? AND acknowledged_at IS NULL";
        int updated = 0;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            long now = Instant.now().getEpochSecond();
            for (Long id : ids) {
                if (id == null || id < 1) {
                    continue;
                }
                statement.setLong(1, now);
                statement.setLong(2, id);
                updated += statement.executeUpdate();
            }
            return updated;
        } catch (SQLException exception) {
            throw new DatabaseException("Could not acknowledge Discord events.", exception);
        }
    }

    public Optional<String> getCachedRequest(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return Optional.empty();
        }
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT response_json FROM discord_api_requests WHERE request_id = ?")) {
            statement.setString(1, requestId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(result.getString(1)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DatabaseException("Could not read Discord API request cache.", exception);
        }
    }

    public void cacheRequest(String requestId, String operation, String responseJson) {
        if (requestId == null || !requestId.matches("[A-Za-z0-9._:-]{8,128}")) {
            throw new IllegalArgumentException("requestId must contain 8-128 safe characters.");
        }
        String sql = """
                INSERT OR IGNORE INTO discord_api_requests(request_id, operation, response_json, created_at)
                VALUES(?,?,?,?)
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, requestId);
            statement.setString(2, operation);
            statement.setString(3, responseJson);
            statement.setLong(4, Instant.now().getEpochSecond());
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new DatabaseException("Could not cache Discord API request.", exception);
        }
    }

    private void insertOutbox(
            Connection connection,
            String eventType,
            String cluster,
            JsonObject payload,
            long createdAt
    ) throws SQLException {
        String sql = """
                INSERT INTO discord_event_outbox(event_type, cluster, payload_json, created_at)
                VALUES(?,?,?,?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, eventType);
            statement.setString(2, cluster);
            statement.setString(3, payload.toString());
            statement.setLong(4, createdAt);
            statement.executeUpdate();
        }
    }

    private static String hashCode(String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(code.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static void validateDiscordId(String discordId) {
        if (discordId == null || !discordId.matches("[0-9]{17,20}")) {
            throw new IllegalArgumentException("Discord ID không hợp lệ.");
        }
    }

    private static void validateCode(String code) {
        if (code == null || !code.trim().matches("[A-Za-z0-9-]{6,32}")) {
            throw new IllegalArgumentException("Mã liên kết không hợp lệ.");
        }
    }

    private static String safePlayerName(String name, UUID uuid) {
        if (name == null || !name.matches("[A-Za-z0-9_]{1,16}")) {
            return uuid.toString();
        }
        return name;
    }

    public record UnlinkedAccount(UUID minecraftUuid, String discordId) {
    }
}
