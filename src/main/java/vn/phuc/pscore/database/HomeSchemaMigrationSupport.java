package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class HomeSchemaMigrationSupport {

    private static final String LEGACY_SOURCE_TABLE =
            "player_homes_legacy_source_v11";

    private static final String UNKNOWN_WORLD_UUID =
            "00000000-0000-0000-0000-000000000000";

    private HomeSchemaMigrationSupport() {
    }

    public static void ensureCurrentSchema(Connection connection)
            throws SQLException {
        Set<String> columns = readColumns(
                connection,
                "player_homes"
        );

        if (columns.isEmpty()) {
            createCurrentTable(connection, "player_homes");
            createPlayerIndex(connection);
            return;
        }

        if (isCurrentSchema(columns)) {
            createPlayerIndex(connection);
            return;
        }

        if (isLegacySchema(columns)) {
            migrateLegacySchema(connection);
            createPlayerIndex(connection);
            return;
        }

        throw new SQLException(
                "Unsupported player_homes schema. Found columns: "
                        + columns
        );
    }

    private static Set<String> readColumns(
            Connection connection,
            String tableName
    ) throws SQLException {
        Set<String> columns = new HashSet<>();

        try (
                Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(
                        "PRAGMA table_info(" + tableName + ")"
                )
        ) {
            while (result.next()) {
                columns.add(
                        result.getString("name")
                                .toLowerCase(Locale.ROOT)
                );
            }
        }

        return columns;
    }

    private static boolean isCurrentSchema(Set<String> columns) {
        return columns.containsAll(Set.of(
                "player_uuid",
                "home_key",
                "world_uuid",
                "world_name",
                "x",
                "y",
                "z",
                "yaw",
                "pitch",
                "created_at"
        ));
    }

    private static boolean isLegacySchema(Set<String> columns) {
        return columns.containsAll(Set.of(
                "id",
                "owner_uuid",
                "home_name",
                "world_name",
                "x",
                "y",
                "z",
                "yaw",
                "pitch",
                "created_at"
        ));
    }

    private static void migrateLegacySchema(Connection connection)
            throws SQLException {
        if (tableExists(connection, LEGACY_SOURCE_TABLE)) {
            throw new SQLException(
                    "A previous player homes migration source table "
                            + "already exists. Refusing to overwrite it."
            );
        }

        archiveLegacyRows(connection);

        try (Statement statement = connection.createStatement()) {
            statement.execute(
                    "ALTER TABLE player_homes RENAME TO "
                            + LEGACY_SOURCE_TABLE
            );
        }

        createCurrentTable(connection, "player_homes");
        copyLegacyHomesIntoCurrentSlots(connection);

        try (Statement statement = connection.createStatement()) {
            statement.execute(
                    "DROP TABLE " + LEGACY_SOURCE_TABLE
            );
        }
    }

    private static void archiveLegacyRows(Connection connection)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_homes_legacy_archive (
                        legacy_id INTEGER PRIMARY KEY,
                        owner_uuid TEXT NOT NULL,
                        home_name TEXT NOT NULL,
                        world_name TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL,
                        pitch REAL NOT NULL,
                        created_at INTEGER NOT NULL,
                        archived_at INTEGER NOT NULL
                    )
                    """);

            statement.execute("""
                    INSERT OR IGNORE INTO player_homes_legacy_archive (
                        legacy_id, owner_uuid, home_name, world_name,
                        x, y, z, yaw, pitch, created_at, archived_at
                    )
                    SELECT id, owner_uuid, home_name, world_name,
                           x, y, z, yaw, pitch, created_at,
                           CAST(strftime('%s', 'now') AS INTEGER)
                    FROM player_homes
                    """);
        }
    }

    private static void createCurrentTable(
            Connection connection,
            String tableName
    ) throws SQLException {
        if (!"player_homes".equals(tableName)) {
            throw new IllegalArgumentException(
                    "Unexpected table name."
            );
        }

        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE player_homes (
                        player_uuid TEXT NOT NULL,
                        home_key TEXT NOT NULL,
                        world_uuid TEXT NOT NULL,
                        world_name TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL,
                        pitch REAL NOT NULL,
                        created_at INTEGER NOT NULL,
                        PRIMARY KEY (player_uuid, home_key)
                    )
                    """);
        }
    }

    private static void copyLegacyHomesIntoCurrentSlots(
            Connection connection
    ) throws SQLException {
        String sql = """
                WITH ranked_homes AS (
                    SELECT owner_uuid,
                           world_name,
                           x,
                           y,
                           z,
                           yaw,
                           pitch,
                           created_at,
                           ROW_NUMBER() OVER (
                               PARTITION BY owner_uuid
                               ORDER BY id ASC
                           ) AS home_slot
                    FROM player_homes_legacy_source_v11
                )
                INSERT INTO player_homes (
                    player_uuid, home_key, world_uuid, world_name,
                    x, y, z, yaw, pitch, created_at
                )
                SELECT owner_uuid,
                       'home' || home_slot,
                       ?,
                       world_name,
                       x, y, z, yaw, pitch, created_at
                FROM ranked_homes
                WHERE home_slot <= 4
                """;

        try (
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, UNKNOWN_WORLD_UUID);
            statement.executeUpdate();
        }
    }

    private static void createPlayerIndex(Connection connection)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_homes_player
                    ON player_homes(player_uuid)
                    """);
        }
    }

    private static boolean tableExists(
            Connection connection,
            String tableName
    ) throws SQLException {
        try (
                PreparedStatement statement =
                        connection.prepareStatement("""
                                SELECT 1
                                FROM sqlite_master
                                WHERE type = 'table' AND name = ?
                                """)
        ) {
            statement.setString(1, tableName);

            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }
}
