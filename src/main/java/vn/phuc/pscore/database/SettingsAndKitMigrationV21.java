package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Repairs the historical V20 migration collision and guarantees all schemas
 * needed by Kit, Duel invitation preferences and suspect evidence.
 * Every operation is idempotent so existing databases are preserved.
 */
public final class SettingsAndKitMigrationV21 implements Migration {

    @Override
    public int getVersion() {
        return 21;
    }

    @Override
    public String getDescription() {
        return "Kit claims, Duel invitation preferences and V20 schema reconciliation";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        ensurePlayerSettingsTable(connection);
        ensureColumn(
                connection,
                "duel_invites_enabled",
                "INTEGER NOT NULL DEFAULT 1"
        );
        createKitStateTable(connection);
        ensureSuspectEvidenceTable(connection);
    }

    private void ensurePlayerSettingsTable(Connection connection)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_settings (
                        player_uuid TEXT PRIMARY KEY,
                        mob_spawning_enabled INTEGER NOT NULL DEFAULT 1,
                        quick_buy_enabled INTEGER NOT NULL DEFAULT 0,
                        scoreboard_enabled INTEGER NOT NULL DEFAULT 1,
                        night_vision_enabled INTEGER NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL DEFAULT 0
                    )
                    """);
        }
    }

    private void ensureColumn(
            Connection connection,
            String columnName,
            String definition
    ) throws SQLException {
        if (columnExists(connection, columnName)) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute(
                    "ALTER TABLE player_settings ADD COLUMN "
                            + columnName + " " + definition
            );
        }
    }

    private boolean columnExists(
            Connection connection,
            String expectedName
    ) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "PRAGMA table_info(player_settings)")) {
            while (result.next()) {
                if (expectedName.equalsIgnoreCase(result.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private void createKitStateTable(Connection connection)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_kit_state (
                        player_uuid TEXT PRIMARY KEY,
                        reset_at INTEGER NOT NULL,
                        claimed_mask INTEGER NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_kit_state_reset
                    ON player_kit_state(reset_at)
                    """);
        }
    }

    private void ensureSuspectEvidenceTable(Connection connection)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS suspect_evidence (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        player_uuid TEXT NOT NULL,
                        player_name TEXT NOT NULL,
                        world_name TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        detail TEXT NOT NULL,
                        weight INTEGER NOT NULL,
                        detected_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_suspect_evidence_player_time
                    ON suspect_evidence(player_uuid, detected_at)
                    """);
            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_suspect_evidence_time
                    ON suspect_evidence(detected_at)
                    """);
        }
    }
}
