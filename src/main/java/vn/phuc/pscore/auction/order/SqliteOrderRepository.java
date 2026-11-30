package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.Money;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class SqliteOrderRepository implements OrderRepository {

    private static final long ORDER_LIFETIME_MILLIS =
            2L * 24 * 60 * 60 * 1000;

    private final DatabaseManager database;

    public SqliteOrderRepository(DatabaseManager database) {
        this.database = database;
    }

    @Override
    public void save(OrderListing order) {
        long total = Math.multiplyExact(
                (long) order.getRequestedQuantity(),
                order.getUnitPrice().getAmount()
        );
        saveWithEscrow(order, total);
    }

    @Override
    public void saveWithEscrow(OrderListing order, long totalAmount) {
        if (order == null || totalAmount <= 0) {
            throw new IllegalArgumentException("Invalid order escrow.");
        }

        long expectedTotal = Math.multiplyExact(
                (long) order.getRequestedQuantity(),
                order.getUnitPrice().getAmount()
        );

        if (totalAmount != expectedTotal) {
            throw new IllegalArgumentException(
                    "Escrow amount does not match order total."
            );
        }

        database.getTransactions().execute(connection -> {
            String debitSql = """
                    UPDATE player_accounts
                    SET balance = balance - ?,
                        updated_at = ?
                    WHERE uuid = ?
                      AND balance >= ?
                    """;

            try (PreparedStatement debit =
                         connection.prepareStatement(debitSql)) {
                debit.setLong(1, totalAmount);
                debit.setLong(2, order.getCreatedAt());
                debit.setString(3, order.getOwnerUuid().toString());
                debit.setLong(4, totalAmount);

                if (debit.executeUpdate() != 1) {
                    throw new IllegalStateException(
                            "Order owner account is missing or has insufficient funds."
                    );
                }
            }

            insertOrder(connection, order);

            String escrowSql = """
                    INSERT INTO order_money_escrow (
                        order_id,
                        owner_uuid,
                        total_amount,
                        remaining_amount,
                        paid_amount,
                        escrow_status,
                        created_at,
                        updated_at
                    ) VALUES (?, ?, ?, ?, 0, 'ACTIVE', ?, ?)
                    """;

            try (PreparedStatement escrow =
                         connection.prepareStatement(escrowSql)) {
                escrow.setString(1, order.getOrderId().toString());
                escrow.setString(2, order.getOwnerUuid().toString());
                escrow.setLong(3, totalAmount);
                escrow.setLong(4, totalAmount);
                escrow.setLong(5, order.getCreatedAt());
                escrow.setLong(6, order.getUpdatedAt());
                escrow.executeUpdate();
            }

            return null;
        });
    }

    private void insertOrder(Connection connection, OrderListing order)
            throws SQLException {
        String sql = """
                INSERT INTO player_orders (
                    order_id,
                    owner_uuid,
                    material_key,
                    quantity_total,
                    quantity_fulfilled,
                    unit_price,
                    status,
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, order.getOrderId().toString());
            statement.setString(2, order.getOwnerUuid().toString());
            statement.setString(3, order.getMaterialKey());
            statement.setInt(4, order.getRequestedQuantity());
            statement.setInt(5, order.getDeliveredQuantity());
            statement.setLong(6, order.getUnitPrice().getAmount());
            statement.setString(7, order.getStatus().name());
            statement.setLong(8, order.getCreatedAt());
            statement.setLong(9, order.getUpdatedAt());
            statement.executeUpdate();
        }
    }

    @Override
    public Optional<OrderListing> findById(UUID orderId) {
        String sql = """
                SELECT *
                FROM player_orders
                WHERE order_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, orderId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(mapOrder(result))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load order.", exception);
        }
    }

    @Override
    public List<OrderListing> findActive(
            OrderFilter filter,
            int offset,
            int limit
    ) {
        if (filter == null || offset < 0 || limit <= 0) {
            throw new IllegalArgumentException("Invalid order page request.");
        }

        List<OrderListing> matches = loadActive(filter);
        int from = Math.min(offset, matches.size());
        int to = (int) Math.min((long) from + limit, matches.size());

        return List.copyOf(matches.subList(from, to));
    }

    @Override
    public int countActive(OrderFilter filter) {
        if (filter == null) {
            throw new IllegalArgumentException("Filter is required.");
        }
        return loadActive(filter).size();
    }

    @Override
    public int countActiveByOwner(UUID ownerUuid) {
        String sql = """
                SELECT COUNT(*)
                FROM player_orders
                WHERE owner_uuid = ?
                  AND status = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, ownerUuid.toString());
            statement.setString(2, OrderStatus.ACTIVE.name());

            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not count owner's active orders.",
                    exception
            );
        }
    }

    @Override
    public boolean updateProgress(
            UUID orderId,
            int expectedRemaining,
            int deliveredAmount,
            long updatedAt
    ) {
        if (expectedRemaining < 0
                || deliveredAmount <= 0
                || deliveredAmount > expectedRemaining
                || updatedAt < 0) {
            throw new IllegalArgumentException("Invalid delivery progress.");
        }

        String sql = """
                UPDATE player_orders
                SET quantity_fulfilled = quantity_fulfilled + ?,
                    status = CASE
                        WHEN quantity_fulfilled + ? >= quantity_total
                        THEN ?
                        ELSE status
                    END,
                    updated_at = ?
                WHERE order_id = ?
                  AND status = ?
                  AND quantity_total - quantity_fulfilled = ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, deliveredAmount);
                statement.setInt(2, deliveredAmount);
                statement.setString(3, OrderStatus.COMPLETED.name());
                statement.setLong(4, updatedAt);
                statement.setString(5, orderId.toString());
                statement.setString(6, OrderStatus.ACTIVE.name());
                statement.setInt(7, expectedRemaining);
                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean updateStatus(
            UUID orderId,
            OrderStatus expectedStatus,
            OrderStatus newStatus,
            long updatedAt
    ) {
        if (orderId == null || expectedStatus == null || newStatus == null
                || updatedAt < 0) {
            throw new IllegalArgumentException("Invalid order status update.");
        }

        String sql = """
                UPDATE player_orders
                SET status = ?,
                    updated_at = ?
                WHERE order_id = ?
                  AND status = ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, newStatus.name());
                statement.setLong(2, updatedAt);
                statement.setString(3, orderId.toString());
                statement.setString(4, expectedStatus.name());
                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean closeWithRefund(
            UUID ownerUuid,
            UUID orderId,
            long updatedAt
    ) {
        if (ownerUuid == null || orderId == null || updatedAt < 0) {
            throw new IllegalArgumentException("Invalid order close request.");
        }

        return database.getTransactions().execute(connection -> {
            String orderSql = """
                    UPDATE player_orders
                    SET status = ?,
                        updated_at = ?
                    WHERE order_id = ?
                      AND owner_uuid = ?
                      AND status = ?
                    """;

            try (PreparedStatement order = connection.prepareStatement(orderSql)) {
                order.setString(1, OrderStatus.CLOSED.name());
                order.setLong(2, updatedAt);
                order.setString(3, orderId.toString());
                order.setString(4, ownerUuid.toString());
                order.setString(5, OrderStatus.ACTIVE.name());

                if (order.executeUpdate() != 1) {
                    return false;
                }
            }

            refundEscrow(connection, orderId, ownerUuid, updatedAt);
            return true;
        });
    }

    @Override
    public int expireDueWithRefund(long now) {
        if (now < 0) {
            throw new IllegalArgumentException("Invalid current timestamp.");
        }

        long cutoff = now - ORDER_LIFETIME_MILLIS;

        return database.getTransactions().execute(connection -> {
            List<UUID> dueOrders = new ArrayList<>();

            String selectSql = """
                    SELECT order_id
                    FROM player_orders
                    WHERE status = ?
                      AND created_at <= ?
                    """;

            try (PreparedStatement select =
                         connection.prepareStatement(selectSql)) {
                select.setString(1, OrderStatus.ACTIVE.name());
                select.setLong(2, cutoff);

                try (ResultSet result = select.executeQuery()) {
                    while (result.next()) {
                        dueOrders.add(UUID.fromString(
                                result.getString("order_id")
                        ));
                    }
                }
            }

            int expired = 0;

            for (UUID orderId : dueOrders) {
                UUID ownerUuid = null;

                try (PreparedStatement ownerQuery = connection.prepareStatement(
                        "SELECT owner_uuid FROM player_orders WHERE order_id = ?"
                )) {
                    ownerQuery.setString(1, orderId.toString());
                    try (ResultSet result = ownerQuery.executeQuery()) {
                        if (result.next()) {
                            ownerUuid = UUID.fromString(
                                    result.getString("owner_uuid")
                            );
                        }
                    }
                }

                if (ownerUuid == null) {
                    continue;
                }

                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE player_orders
                        SET status = ?, updated_at = ?
                        WHERE order_id = ? AND status = ?
                        """)) {
                    update.setString(1, OrderStatus.EXPIRED.name());
                    update.setLong(2, now);
                    update.setString(3, orderId.toString());
                    update.setString(4, OrderStatus.ACTIVE.name());

                    if (update.executeUpdate() == 1) {
                        refundEscrow(connection, orderId, ownerUuid, now);
                        expired++;
                    }
                }
            }

            return expired;
        });
    }

    private void refundEscrow(
            Connection connection,
            UUID orderId,
            UUID ownerUuid,
            long now
    ) throws SQLException {
        long remaining;

        String selectSql = """
                SELECT remaining_amount, escrow_status
                FROM order_money_escrow
                WHERE order_id = ?
                  AND owner_uuid = ?
                """;

        try (PreparedStatement select = connection.prepareStatement(selectSql)) {
            select.setString(1, orderId.toString());
            select.setString(2, ownerUuid.toString());

            try (ResultSet result = select.executeQuery()) {
                if (!result.next()
                        || !"ACTIVE".equals(result.getString("escrow_status"))) {
                    return;
                }
                remaining = result.getLong("remaining_amount");
            }
        }

        if (remaining > 0) {
            String creditSql = """
                    UPDATE player_accounts
                    SET balance = balance + ?,
                        updated_at = ?
                    WHERE uuid = ?
                      AND balance <= ?
                    """;

            try (PreparedStatement credit = connection.prepareStatement(creditSql)) {
                credit.setLong(1, remaining);
                credit.setLong(2, now);
                credit.setString(3, ownerUuid.toString());
                credit.setLong(4, Long.MAX_VALUE - remaining);

                if (credit.executeUpdate() != 1) {
                    throw new SQLException("Could not refund order escrow.");
                }
            }
        }

        String escrowSql = """
                UPDATE order_money_escrow
                SET remaining_amount = 0,
                    escrow_status = 'REFUNDED',
                    updated_at = ?
                WHERE order_id = ?
                  AND owner_uuid = ?
                  AND escrow_status = 'ACTIVE'
                """;

        try (PreparedStatement update = connection.prepareStatement(escrowSql)) {
            update.setLong(1, now);
            update.setString(2, orderId.toString());
            update.setString(3, ownerUuid.toString());
            update.executeUpdate();
        }
    }

    @Override
    public int expireDue(long now) {
        return expireDueWithRefund(now);
    }

    private List<OrderListing> loadActive(OrderFilter filter) {
        String sql = """
                SELECT *
                FROM player_orders
                WHERE status = ?
                """;

        List<OrderListing> matches = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, OrderStatus.ACTIVE.name());

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    OrderListing order = mapOrder(result);
                    if (filter.matches(order)) {
                        matches.add(order);
                    }
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load active orders.",
                    exception
            );
        }

        matches.sort(comparatorFor(filter.getSortOrder()));
        return matches;
    }

    private Comparator<OrderListing> comparatorFor(OrderSortOrder sortOrder) {
        Comparator<OrderListing> newest =
                Comparator.comparingLong(OrderListing::getCreatedAt).reversed();

        return switch (sortOrder) {
            case HIGHEST_UNIT_PRICE -> Comparator
                    .comparingLong((OrderListing order) ->
                            order.getUnitPrice().getAmount())
                    .reversed()
                    .thenComparing(newest);

            case MOST_REMAINING -> Comparator
                    .comparingInt(OrderListing::getRemainingQuantity)
                    .reversed()
                    .thenComparing(newest);

            case MOST_DELIVERED -> Comparator
                    .comparingInt(OrderListing::getDeliveredQuantity)
                    .reversed()
                    .thenComparing(newest);

            case NEWEST -> newest;
        };
    }

    private OrderListing mapOrder(ResultSet result) throws SQLException {
        int total = result.getInt("quantity_total");
        int delivered = result.getInt("quantity_fulfilled");
        int remaining = total - delivered;
        long createdAt = result.getLong("created_at");

        return new OrderListing(
                UUID.fromString(result.getString("order_id")),
                UUID.fromString(result.getString("owner_uuid")),
                result.getString("material_key"),
                OrderCategory.classify(result.getString("material_key")),
                total,
                remaining,
                delivered,
                Money.of(result.getLong("unit_price")),
                OrderStatus.valueOf(result.getString("status")),
                createdAt,
                Math.addExact(createdAt, ORDER_LIFETIME_MILLIS),
                result.getLong("updated_at")
        );
    }
                               }
