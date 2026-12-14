package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Durable Duel match and player-recovery records. */
public final class DuelMigrationV19 implements Migration {

    @Override
    public int getVersion() {
        return 19;
    }

    @Override
    public String getDescription() {
        return "Duel matches, wager state and player recovery snapshots";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS duel_matches (
                        match_id TEXT PRIMARY KEY,
                        arena_key TEXT NOT NULL,
                        player_a TEXT NOT NULL,
                        player_b TEXT NOT NULL,
                        mode TEXT NOT NULL,
                        rounds INTEGER NOT NULL CHECK(rounds BETWEEN 1 AND 10),
                        bet INTEGER NOT NULL DEFAULT 0 CHECK(bet >= 0),
                        state TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS duel_player_recovery (
                        player_uuid TEXT PRIMARY KEY,
                        match_id TEXT NOT NULL,
                        snapshot_data TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        FOREIGN KEY(match_id) REFERENCES duel_matches(match_id)
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_duel_matches_state
                    ON duel_matches(state, updated_at)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_duel_recovery_match
                    ON duel_player_recovery(match_id)
                    """);
        }
    }
}
