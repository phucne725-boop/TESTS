package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Stores each player's independent choice between Spawn and Death RTP. */
public final class PlayerRespawnPreferenceMigrationV24 implements Migration {

    @Override
    public int getVersion() {
        return 24;
    }

    @Override
    public String getDescription() {
        return "Per-player Spawn or RTP respawn preference";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_respawn_preferences (
                        player_uuid TEXT PRIMARY KEY,
                        respawn_to_spawn INTEGER NOT NULL DEFAULT 0
                            CHECK (respawn_to_spawn IN (0, 1)),
                        updated_at INTEGER NOT NULL
                    )
                    """);
        }
    }
}
