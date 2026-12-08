package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds player blocks, Pay preferences and persistent bounties. */
public final class InteractionBountyMigrationV16 implements Migration {

    @Override
    public int getVersion() {
        return 16;
    }

    @Override
    public String getDescription() {
        return "Player blocks, Pay preferences and bounty system";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_blocks (
                        blocker_uuid TEXT NOT NULL,
                        blocked_uuid TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        PRIMARY KEY (blocker_uuid, blocked_uuid),
                        CHECK (blocker_uuid <> blocked_uuid),
                        FOREIGN KEY (blocker_uuid)
                            REFERENCES player_accounts(uuid) ON DELETE CASCADE,
                        FOREIGN KEY (blocked_uuid)
                            REFERENCES player_accounts(uuid) ON DELETE CASCADE
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_blocks_blocked
                    ON player_blocks(blocked_uuid, blocker_uuid)
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_pay_settings (
                        player_uuid TEXT PRIMARY KEY,
                        allow_sending INTEGER NOT NULL DEFAULT 1,
                        allow_receiving INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL,
                        FOREIGN KEY (player_uuid)
                            REFERENCES player_accounts(uuid) ON DELETE CASCADE
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_bounties (
                        target_uuid TEXT PRIMARY KEY,
                        target_name TEXT NOT NULL,
                        amount INTEGER NOT NULL CHECK (amount > 0),
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        FOREIGN KEY (target_uuid)
                            REFERENCES player_accounts(uuid) ON DELETE CASCADE
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_bounties_top
                    ON player_bounties(amount DESC, updated_at ASC)
                    """);
        }
    }
}
