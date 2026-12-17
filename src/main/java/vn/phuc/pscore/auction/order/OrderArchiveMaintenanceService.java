package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.database.DatabaseManager;

import java.util.Objects;

/**
 * Archives fully delivered Orders only after every accepted delivery
 * has been completely claimed by the order owner.
 */
public final class OrderArchiveMaintenanceService {

    private final DatabaseManager database;

    public OrderArchiveMaintenanceService(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public int archiveEligible(long now) {
        if (now < 0L) {
            throw new IllegalArgumentException(
                    "Invalid archive timestamp."
            );
        }

        return database.getTransactions().execute(connection -> {
            String sql = """
                    UPDATE player_orders
                    SET status = 'ARCHIVED',
                        archived_at = ?,
                        updated_at = ?
                    WHERE status = 'COMPLETED'
                      AND quantity_fulfilled >= quantity_total
                      AND EXISTS (
                          SELECT 1
                          FROM order_delivery_records d
                          WHERE d.order_id = player_orders.order_id
                      )
                      AND NOT EXISTS (
                          SELECT 1
                          FROM order_delivery_records d
                          WHERE d.order_id = player_orders.order_id
                            AND d.accepted_amount > 0
                            AND (
                                d.stage <> 'SETTLED'
                                OR d.status <> 'COMPLETED'
                                OR d.claim_status <> 'CLAIMED'
                                OR d.claimed_amount < d.accepted_amount
                            )
                      )
                    """;

            try (var statement = connection.prepareStatement(sql)) {
                statement.setLong(1, now);
                statement.setLong(2, now);
                return statement.executeUpdate();
            }
        });
    }
}
