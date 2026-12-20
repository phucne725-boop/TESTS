package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Stores the original funding shares for every active bounty. */
public final class BountyContributionMigrationV29 implements Migration {

    @Override
    public int getVersion() {
        return 29;
    }

    @Override
    public String getDescription() {
        return "Track bounty contributors and settlement state";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS bounty_contributions (
                        transaction_id TEXT PRIMARY KEY,
                        target_uuid TEXT NOT NULL,
                        contributor_uuid TEXT NOT NULL,
                        contributor_name TEXT NOT NULL,
                        amount INTEGER NOT NULL CHECK (amount > 0),
                        status TEXT NOT NULL DEFAULT 'ACTIVE'
                            CHECK (status IN ('ACTIVE', 'CLAIMED', 'REFUNDED')),
                        created_at INTEGER NOT NULL,
                        FOREIGN KEY (transaction_id)
                            REFERENCES transaction_journal(transaction_id)
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_bounty_contributions_target_status
                    ON bounty_contributions(target_uuid, status, created_at)
                    """);

            // Reconstruct active funding shares from the original SYSTEM_DEDUCTION
            // journal entries. Only targets that still have a live bounty are backfilled.
            statement.execute("""
                    INSERT OR IGNORE INTO bounty_contributions (
                        transaction_id, target_uuid, contributor_uuid,
                        contributor_name, amount, status, created_at
                    )
                    SELECT j.transaction_id,
                           j.target_uuid,
                           j.actor_uuid,
                           COALESCE(a.username, j.actor_uuid),
                           j.amount,
                           'ACTIVE',
                           j.created_at
                    FROM transaction_journal j
                    JOIN player_bounties b
                      ON b.target_uuid = j.target_uuid
                    LEFT JOIN player_accounts a
                      ON a.uuid = j.actor_uuid
                    WHERE j.transaction_type = 'SYSTEM_DEDUCTION'
                      AND j.status = 'COMPLETED'
                      AND j.actor_uuid IS NOT NULL
                      AND j.target_uuid IS NOT NULL
                      AND j.amount > 0
                      AND j.payload LIKE 'Bounty placed on %'
                    """);
        }
    }
}
