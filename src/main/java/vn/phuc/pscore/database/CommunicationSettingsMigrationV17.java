package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Creates persistent, independent player communication preferences. */
public final class CommunicationSettingsMigrationV17 implements Migration {

    @Override
    public int getVersion() {
        return 17;
    }

    @Override
    public String getDescription() {
        return "Player communication preferences";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_communication_settings (
                        player_uuid TEXT PRIMARY KEY,
                        public_chat_enabled INTEGER NOT NULL DEFAULT 1,
                        private_messages_enabled INTEGER NOT NULL DEFAULT 1,
                        death_announcements_enabled INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL
                    )
                    """);
        }
    }
}
