package vn.phuc.pscore.moderation;

import vn.phuc.pscore.database.Migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds persistent Anti-Cheat evidence without altering existing player data. */
public final class SuspectEvidenceMigrationV20 implements Migration {

    @Override
    public int getVersion() {
        return 20;
    }

    @Override
    public String getDescription() {
        return "Persistent Anti-Cheat suspect evidence";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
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

            statement.execute(
                    "CREATE INDEX IF NOT EXISTS idx_suspect_evidence_player_time "
                            + "ON suspect_evidence(player_uuid, detected_at)"
            );

            statement.execute(
                    "CREATE INDEX IF NOT EXISTS idx_suspect_evidence_time "
                            + "ON suspect_evidence(detected_at)"
            );
        }
    }
}
