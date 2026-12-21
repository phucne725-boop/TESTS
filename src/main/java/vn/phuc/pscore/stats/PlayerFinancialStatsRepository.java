
package vn.phuc.pscore.stats;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

/** Reads persisted lifetime Sell revenue and Shop spending for /stats. */
public final class PlayerFinancialStatsRepository {

    private final DatabaseManager database;

    public PlayerFinancialStatsRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public Totals find(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        String sql = """
                SELECT
                    COALESCE((
                        SELECT SUM(j.amount)
                        FROM transaction_journal j
                        WHERE j.actor_uuid = ?
                          AND j.transaction_type = 'SERVER_SELL'
                          AND j.status = 'COMPLETED'
                    ), 0) AS sell_revenue,
                    COALESCE((
                        SELECT SUM(h.total_price)
                        FROM shop_purchase_history h
                        WHERE h.player_uuid = ?
                    ), 0) AS shop_spending
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, playerId.toString());

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return new Totals(0L, 0L);
                }
                return new Totals(
                        Math.max(0L, result.getLong("sell_revenue")),
                        Math.max(0L, result.getLong("shop_spending"))
                );
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load player Sell and Shop totals.",
                    exception
            );
        }
    }

    public record Totals(long sellRevenue, long shopSpending) {
        public Totals {
            if (sellRevenue < 0L || shopSpending < 0L) {
                throw new IllegalArgumentException(
                        "Financial statistics cannot be negative."
                );
            }
        }
    }
}
