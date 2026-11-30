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

        database.getTransactions().execute(connection -> {
            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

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

            return null;
        });
    }

    @Override
    public Optional<OrderListing> findById(UUID orderId) {
        String sql = """
                SELECT *
                FROM player_orders
                WHERE order_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, orderId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(mapOrder(result))
                        : Optional.empty();
            }

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load order.",
                    exception
            );
        }
    }

    @Override
    public List<OrderListing> findActive(
            OrderFilter filter,
            int offset,
            int limit
    ) {
        if (offset < 0 || limit <= 0) {
            throw new IllegalArgumentException(
                    "Invalid order page range."
            );
        }

        List<OrderListing> matches = loadActive(filter);

        int from = Math.min(offset, matches.size());
        int to = (int) Math.min(
                (long) from + limit,
                matches.size()
        );

        return List.copyOf(matches.subList(from, to));
    }

    @Override
    public int countActive(OrderFilter filter) {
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
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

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
                || deliveredAmount > expectedRemaining) {
            throw new IllegalArgumentException(
                    "Invalid delivery quantity."
            );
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
            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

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
        String sql = """
                UPDATE player_orders
                SET status = ?,
                    updated_at = ?
                WHERE order_id = ?
                  AND status = ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

                statement.setString(1, newStatus.name());
                statement.setLong(2, updatedAt);
                statement.setString(3, orderId.toString());
                statement.setString(4, expectedStatus.name());

                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public int expireDue(long now) {
        long expiryCutoff = now - ORDER_LIFETIME_MILLIS;

        String sql = """
                UPDATE player_orders
                SET status = ?,
                    updated_at = ?
                WHERE status = ?
                  AND created_at <= ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

                statement.setString(1, OrderStatus.EXPIRED.name());
                statement.setLong(2, now);
                statement.setString(3, OrderStatus.ACTIVE.name());
                statement.setLong(4, expiryCutoff);

                return statement.executeUpdate();
            }
        });
    }

    private List<OrderListing> loadActive(OrderFilter filter) {
        String sql = """
                SELECT *
                FROM player_orders
                WHERE status = ?
                """;

        List<OrderListing> matches = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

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

    private Comparator<OrderListing> comparatorFor(
            OrderSortOrder sortOrder
    ) {
        Comparator<OrderListing> newest =
                Comparator.comparingLong(
                        OrderListing::getCreatedAt
                ).reversed();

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

    private OrderListing mapOrder(ResultSet result)
            throws SQLException {

        int total = result.getInt("quantity_total");
        int delivered = result.getInt("quantity_fulfilled");
        int remaining = total - delivered;
        long createdAt = result.getLong("created_at");

        return new OrderListing(
                UUID.fromString(result.getString("order_id")),
                UUID.fromString(result.getString("owner_uuid")),
                result.getString("material_key"),
                OrderCategory.classify(
                        result.getString("material_key")
                ),
                total,
                remaining,
                delivered,
                Money.of(result.getLong("unit_price")),
                OrderStatus.valueOf(result.getString("status")),
                createdAt,
                Math.addExact(
                        createdAt,
                        ORDER_LIFETIME_MILLIS
                ),
                result.getLong("updated_at")
        );
    }
                           }
