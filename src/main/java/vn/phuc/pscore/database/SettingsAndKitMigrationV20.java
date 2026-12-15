package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds Duel invitation preferences and persistent 24-hour kit claim state. */
public final class SettingsAndKitMigrationV20 implements Migration {

    @Override
    public int getVersion() {
        return 20;
    }

    @Override
    public String getDescription() {
        return "Duel invitation setting and persistent kit cooldown claims";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        ensureColumn(
                connection,
                "duel_invites_enabled",
                "INTEGER NOT NULL DEFAULT 1"
        );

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
}
