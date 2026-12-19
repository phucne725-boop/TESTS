package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Moves player preferences to cluster-scoped tables without deleting legacy rows. */
public final class ClusterSettingsMigrationV28 implements Migration {

    @Override
    public int getVersion() {
        return 28;
    }

    @Override
    public String getDescription() {
        return "Cluster-scoped player preferences";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        createCoreSettings(connection);
        createSpawnEggSettings(connection);
        createCommunicationSettings(connection);
        createPaySettings(connection);
        createRespawnSettings(connection);

        copyLegacyPlayerSettings(connection);
        copyLegacySpawnEggSettings(connection);
        copyLegacyCommunicationSettings(connection);
        copyLegacyPaySettings(connection);
        copyLegacyRespawnSettings(connection);
    }

    private void createCoreSettings(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_cluster_settings (
                        player_uuid TEXT NOT NULL,
                        cluster_id TEXT NOT NULL CHECK (cluster_id IN ('eco', 'survival')),
                        mob_spawning_enabled INTEGER NOT NULL DEFAULT 1,
                        monster_spawning_enabled INTEGER NOT NULL DEFAULT 1,
                        quick_buy_enabled INTEGER NOT NULL DEFAULT 0,
                        scoreboard_enabled INTEGER NOT NULL DEFAULT 1,
                        night_vision_enabled INTEGER NOT NULL DEFAULT 0,
                        tp_auto_enabled INTEGER NOT NULL DEFAULT 0,
                        receive_tpa_requests INTEGER NOT NULL DEFAULT 1,
                        receive_tpahere_requests INTEGER NOT NULL DEFAULT 1,
                        duel_invites_enabled INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (player_uuid, cluster_id)
                    )
                    """);
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_cluster_settings_cluster
                    ON player_cluster_settings(cluster_id, player_uuid)
                    """);
        }
    }

    private void createSpawnEggSettings(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_cluster_spawn_egg_rules (
                        player_uuid TEXT NOT NULL,
                        cluster_id TEXT NOT NULL CHECK (cluster_id IN ('eco', 'survival')),
                        egg_material TEXT NOT NULL,
                        disabled INTEGER NOT NULL DEFAULT 1,
                        PRIMARY KEY (player_uuid, cluster_id, egg_material),
                        FOREIGN KEY (player_uuid, cluster_id)
                            REFERENCES player_cluster_settings(player_uuid, cluster_id)
                            ON DELETE CASCADE
                    )
                    """);
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_cluster_spawn_egg_rules_player
                    ON player_cluster_spawn_egg_rules(player_uuid, cluster_id)
                    """);
        }
    }

    private void createCommunicationSettings(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_cluster_communication_settings (
                        player_uuid TEXT NOT NULL,
                        cluster_id TEXT NOT NULL CHECK (cluster_id IN ('eco', 'survival')),
                        public_chat_enabled INTEGER NOT NULL DEFAULT 1,
                        private_messages_enabled INTEGER NOT NULL DEFAULT 1,
                        death_announcements_enabled INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (player_uuid, cluster_id)
                    )
                    """);
        }
    }

    private void createPaySettings(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_cluster_pay_settings (
                        player_uuid TEXT NOT NULL,
                        cluster_id TEXT NOT NULL CHECK (cluster_id IN ('eco', 'survival')),
                        allow_sending INTEGER NOT NULL DEFAULT 1,
                        allow_receiving INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (player_uuid, cluster_id)
                    )
                    """);
        }
    }

    private void createRespawnSettings(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_cluster_respawn_preferences (
                        player_uuid TEXT NOT NULL,
                        cluster_id TEXT NOT NULL CHECK (cluster_id IN ('eco', 'survival')),
                        respawn_to_spawn INTEGER NOT NULL DEFAULT 0
                            CHECK (respawn_to_spawn IN (0, 1)),
                        updated_at INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (player_uuid, cluster_id)
                    )
                    """);
        }
    }

    private void copyLegacyPlayerSettings(Connection connection) throws SQLException {
        if (!tableExists(connection, "player_settings")) {
            return;
        }

        String mob = columnExists(connection, "player_settings", "mob_spawning_enabled")
                ? "mob_spawning_enabled" : "1";
        String monsters = columnExists(connection, "player_settings", "monster_spawning_enabled")
                ? "monster_spawning_enabled" : "1";
        String quickBuy = columnExists(connection, "player_settings", "quick_buy_enabled")
                ? "quick_buy_enabled" : "0";
        String scoreboard = columnExists(connection, "player_settings", "scoreboard_enabled")
                ? "scoreboard_enabled" : "1";
        String nightVision = columnExists(connection, "player_settings", "night_vision_enabled")
                ? "night_vision_enabled" : "0";
        String tpAuto = columnExists(connection, "player_settings", "tp_auto_enabled")
                ? "tp_auto_enabled" : "0";
        String receiveTpa = columnExists(connection, "player_settings", "receive_tpa_requests")
                ? "receive_tpa_requests" : "1";
        String receiveTpahere = columnExists(connection, "player_settings", "receive_tpahere_requests")
                ? "receive_tpahere_requests" : "1";
        String duelInvites = columnExists(connection, "player_settings", "duel_invites_enabled")
                ? "duel_invites_enabled" : "1";
        String updatedAt = columnExists(connection, "player_settings", "updated_at")
                ? "updated_at" : "0";

        String sql = """
                INSERT OR IGNORE INTO player_cluster_settings (
                    player_uuid, cluster_id,
                    mob_spawning_enabled, monster_spawning_enabled,
                    quick_buy_enabled, scoreboard_enabled, night_vision_enabled,
                    tp_auto_enabled, receive_tpa_requests, receive_tpahere_requests,
                    duel_invites_enabled, updated_at
                )
                SELECT player_uuid, '%s', %s, %s, %s, %s, %s, %s, %s, %s, %s, %s
                FROM player_settings
                """;

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql.formatted(
                    "eco", mob, monsters, quickBuy, scoreboard, nightVision,
                    tpAuto, receiveTpa, receiveTpahere, duelInvites, updatedAt
            ));
            statement.executeUpdate(sql.formatted(
                    "survival", mob, monsters, quickBuy, scoreboard, nightVision,
                    tpAuto, receiveTpa, receiveTpahere, duelInvites, updatedAt
            ));
        }
    }

    private void copyLegacySpawnEggSettings(Connection connection) throws SQLException {
        if (!tableExists(connection, "player_spawn_egg_rules")) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO player_cluster_spawn_egg_rules (
                        player_uuid, cluster_id, egg_material, disabled
                    )
                    SELECT r.player_uuid, 'eco', r.egg_material, r.disabled
                    FROM player_spawn_egg_rules r
                    JOIN player_cluster_settings s
                      ON s.player_uuid = r.player_uuid AND s.cluster_id = 'eco'
                    """);
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO player_cluster_spawn_egg_rules (
                        player_uuid, cluster_id, egg_material, disabled
                    )
                    SELECT r.player_uuid, 'survival', r.egg_material, r.disabled
                    FROM player_spawn_egg_rules r
                    JOIN player_cluster_settings s
                      ON s.player_uuid = r.player_uuid AND s.cluster_id = 'survival'
                    """);
        }
    }

    private void copyLegacyCommunicationSettings(Connection connection) throws SQLException {
        if (!tableExists(connection, "player_communication_settings")) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO player_cluster_communication_settings (
                        player_uuid, cluster_id, public_chat_enabled,
                        private_messages_enabled, death_announcements_enabled, updated_at
                    )
                    SELECT player_uuid, 'eco', public_chat_enabled,
                           private_messages_enabled, death_announcements_enabled, updated_at
                    FROM player_communication_settings
                    """);
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO player_cluster_communication_settings (
                        player_uuid, cluster_id, public_chat_enabled,
                        private_messages_enabled, death_announcements_enabled, updated_at
                    )
                    SELECT player_uuid, 'survival', public_chat_enabled,
                           private_messages_enabled, death_announcements_enabled, updated_at
                    FROM player_communication_settings
                    """);
        }
    }

    private void copyLegacyPaySettings(Connection connection) throws SQLException {
        if (!tableExists(connection, "player_pay_settings")) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO player_cluster_pay_settings (
                        player_uuid, cluster_id, allow_sending, allow_receiving, updated_at
                    )
                    SELECT player_uuid, 'eco', allow_sending, allow_receiving, updated_at
                    FROM player_pay_settings
                    """);
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO player_cluster_pay_settings (
                        player_uuid, cluster_id, allow_sending, allow_receiving, updated_at
                    )
                    SELECT player_uuid, 'survival', allow_sending, allow_receiving, updated_at
                    FROM player_pay_settings
                    """);
        }
    }

    private void copyLegacyRespawnSettings(Connection connection) throws SQLException {
        if (!tableExists(connection, "player_respawn_preferences")) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO player_cluster_respawn_preferences (
                        player_uuid, cluster_id, respawn_to_spawn, updated_at
                    )
                    SELECT player_uuid, 'eco', respawn_to_spawn, updated_at
                    FROM player_respawn_preferences
                    """);
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO player_cluster_respawn_preferences (
                        player_uuid, cluster_id, respawn_to_spawn, updated_at
                    )
                    SELECT player_uuid, 'survival', respawn_to_spawn, updated_at
                    FROM player_respawn_preferences
                    """);
        }
    }

    private boolean tableExists(Connection connection, String table) throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT 1 FROM sqlite_master
                WHERE type = 'table' AND name = ? LIMIT 1
                """)) {
            statement.setString(1, table);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean columnExists(Connection connection, String table, String column)
            throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (result.next()) {
                if (column.equalsIgnoreCase(result.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }
}
