
package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds durable per-player daily quests and the Survival daily-tool craft limit. */
public final class DailyQuestAndToolCraftMigrationV32 implements Migration {

    @Override
    public int getVersion() {
        return 32;
    }

    @Override
    public String getDescription() {
        return "Add per-player daily quests and Survival daily tool crafting limit";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS daily_quest_assignments (
                        player_uuid TEXT NOT NULL,
                        quest_date TEXT NOT NULL,
                        quest_key TEXT NOT NULL,
                        progress INTEGER NOT NULL DEFAULT 0 CHECK (progress >= 0),
                        progress_data TEXT NOT NULL DEFAULT '',
                        status TEXT NOT NULL DEFAULT 'ACTIVE'
                            CHECK (status IN ('ACTIVE', 'COMPLETED', 'CLAIMED')),
                        assigned_at INTEGER NOT NULL,
                        completed_at INTEGER,
                        claimed_at INTEGER,
                        PRIMARY KEY (player_uuid, quest_date)
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_daily_quest_pending_claims
                    ON daily_quest_assignments(player_uuid, status, quest_date)
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS survival_daily_tool_crafts (
                        player_uuid TEXT NOT NULL,
                        craft_date TEXT NOT NULL,
                        tool_key TEXT NOT NULL,
                        crafted_at INTEGER NOT NULL,
                        PRIMARY KEY (player_uuid, craft_date)
                    )
                    """);
        }
    }
}
