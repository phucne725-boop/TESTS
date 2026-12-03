package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class HomeMigrationV8 implements Migration {

    @Override
    public int getVersion() {
        return 8;
    }

    @Override
    public String getDescription() {
        return "Player homes";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_homes (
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

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_homes_player
                    ON player_homes(player_uuid)
                    """);
        }
    }
}
