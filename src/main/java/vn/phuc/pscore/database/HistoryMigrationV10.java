package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class HistoryMigrationV10 implements Migration {

    @Override
    public int getVersion() {
        return 10;
    }

    @Override
    public String getDescription() {
        return "Player activity and transaction history";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_history (
                        history_id TEXT PRIMARY KEY,
                        player_uuid TEXT NOT NULL,
                        category TEXT NOT NULL,
                        title TEXT NOT NULL,
                        details TEXT NOT NULL,
                        amount INTEGER NOT NULL DEFAULT 0,
                        occurred_at INTEGER NOT NULL,
                        CHECK (
                            category IN (
                                'AH',
                                'ORDER',
                                'DIE',
                                'KILL',
                                'SELL',
                                'SHOP'
                            )
                        )
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_history_recent
                    ON player_history(
                        player_uuid,
                        occurred_at DESC,
                        history_id DESC
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_player_history_category
                    ON player_history(
                        player_uuid,
                        category,
                        occurred_at DESC
                    )
                    """);
        }
    }
}
