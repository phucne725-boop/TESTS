package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class SettingsMigrationV9 implements Migration {

    @Override
    public int getVersion() {
        return 9;
    }

    @Override
    public String getDescription() {
        return "Persistent player settings";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_settings (
                        player_uuid TEXT PRIMARY KEY,
                        mob_spawning_enabled INTEGER NOT NULL DEFAULT 1,
                        quick_buy_enabled INTEGER NOT NULL DEFAULT 0,
                        scoreboard_enabled INTEGER NOT NULL DEFAULT 1,
                        night_vision_enabled INTEGER NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_spawn_egg_rules (
                        player_uuid TEXT NOT NULL,
                        egg_material TEXT NOT NULL,
                        disabled INTEGER NOT NULL DEFAULT 1,
                        PRIMARY KEY (player_uuid, egg_material),
                        FOREIGN KEY (player_uuid)
                            REFERENCES player_settings(player_uuid)
                            ON DELETE CASCADE
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_spawn_egg_rules_player
                    ON player_spawn_egg_rules(player_uuid)
                    """);
        }
    }
}
