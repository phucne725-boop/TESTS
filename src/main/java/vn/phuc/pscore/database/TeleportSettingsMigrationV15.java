package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds the final Mob Spawn and teleport-request preferences to player settings. */
public final class TeleportSettingsMigrationV15 implements Migration {

    @Override
    public int getVersion() {
        return 15;
    }

    @Override
    public String getDescription() {
        return "Mob Spawn categories and teleport request settings";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        ensureColumn(
                connection,
                "monster_spawning_enabled",
                "INTEGER NOT NULL DEFAULT 1"
        );
        ensureColumn(
                connection,
                "tp_auto_enabled",
                "INTEGER NOT NULL DEFAULT 0"
        );
        ensureColumn(
                connection,
                "receive_tpa_requests",
                "INTEGER NOT NULL DEFAULT 1"
        );
        ensureColumn(
                connection,
                "receive_tpahere_requests",
                "INTEGER NOT NULL DEFAULT 1"
        );
    }

    private void ensureColumn(
            Connection connection,
            String columnName,
            String definition
    ) throws SQLException {
        if (columnExists(connection, columnName)) {
            return;
        }

        String sql = "ALTER TABLE player_settings ADD COLUMN "
                + columnName + " " + definition;

        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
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
