package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds Discord linking and a durable event queue without changing player data. */
public final class DiscordIntegrationMigrationV33 implements Migration {

    @Override
    public int getVersion() {
        return 33;
    }

    @Override
    public String getDescription() {
        return "Discord account links, link codes, API idempotency and outbox";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS discord_account_links (
                        minecraft_uuid TEXT PRIMARY KEY,
                        discord_id TEXT NOT NULL UNIQUE,
                        linked_at INTEGER NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS discord_link_codes (
                        code_hash TEXT PRIMARY KEY,
                        discord_id TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        expires_at INTEGER NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE UNIQUE INDEX IF NOT EXISTS idx_discord_link_codes_discord
                    ON discord_link_codes(discord_id)
                    """);
            statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_discord_link_codes_expiry
                    ON discord_link_codes(expires_at)
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS discord_event_outbox (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        event_type TEXT NOT NULL,
                        cluster TEXT,
                        payload_json TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        acknowledged_at INTEGER
                    )
                    """);
            statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_discord_event_outbox_pending
                    ON discord_event_outbox(acknowledged_at, id)
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS discord_api_requests (
                        request_id TEXT PRIMARY KEY,
                        operation TEXT NOT NULL,
                        response_json TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """);
        }
    }
}
