package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.auction.order.delivery.OrderDeliveryRecord;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryStage;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.Money;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

public final class SqliteOrderRepository implements OrderRepository {

    private static final long ORDER_LIFETIME_MILLIS =
            2L * 24 * 60 * 60 * 1000;

    private final DatabaseManager database;

    public SqliteOrderRepository(DatabaseManager database) {
        this.database = java.util.Objects.requireNonNull(
                database,
                "database"
        );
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
    public void saveWithEscrow(
            OrderListing order,
            long totalAmount
    ) {
        if (order == null || totalAmount <= 0) {
            throw new IllegalArgumentException(
                    "Invalid order escrow."
            );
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
            long accountTimestamp = order.getCreatedAt() / 1000L;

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
                debit.setLong(2, accountTimestamp);
                debit.setString(
                        3,
                        order.getOwnerUuid().toString()
                );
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

                escrow.setString(
                        1,
                        order.getOrderId().toString()
                );

                escrow.setString(
                        2,
                        order.getOwnerUuid().toString()
                );

                escrow.setLong(3, totalAmount);
                escrow.setLong(4, totalAmount);
                escrow.setLong(5, order.getCreatedAt());
                escrow.setLong(6, order.getUpdatedAt());

                escrow.executeUpdate();
            }

            return null;
        });
    }

    private void insertOrder(
            Connection connection,
            OrderListing order
    ) throws SQLException {

        String sql = """
                INSERT INTO player_orders (
                    order_id,
                    owner_uuid,
                    material_key,
                    quantity_total,
                    quantity_fulfilled,
                    unit_price,
                    required_enchantments,
                    status,
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    order.getOrderId().toString()
            );

            statement.setString(
                    2,
                    order.getOwnerUuid().toString()
            );

            statement.setString(
                    3,
                    order.getMaterialKey()
            );

            statement.setInt(
                    4,
                    order.getRequestedQuantity()
            );

            statement.setInt(
                    5,
                    order.getDeliveredQuantity()
            );

            statement.setLong(
                    6,
                    order.getUnitPrice().getAmount()
            );

            statement.setString(
                    7,
                    serializeEnchantments(
                            order.getRequiredEnchantments()
                    )
            );

            statement.setString(
                    8,
                    order.getStatus().name()
            );

            statement.setLong(
                    9,
                    order.getCreatedAt()
            );

            statement.setLong(
                    10,
                    order.getUpdatedAt()
            );

            statement.executeUpdate();
        }
    }

    @Override
    public Optional<OrderListing> findById(UUID orderId) {
        if (orderId == null) {
            throw new IllegalArgumentException(
                    "Order ID is required."
            );
        }

        String sql = """
                SELECT *
                FROM player_orders
                WHERE order_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    orderId.toString()
            );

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
    public List<OrderListing> findByOwner(UUID ownerUuid) {
        if (ownerUuid == null) {
            throw new IllegalArgumentException(
                    "Owner UUID is required."
            );
        }

        String sql = """
                SELECT *
                FROM player_orders
                WHERE owner_uuid = ?
                ORDER BY created_at DESC, order_id DESC
                """;

        List<OrderListing> orders = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    ownerUuid.toString()
            );

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    orders.add(mapOrder(result));
                }
            }

            return List.copyOf(orders);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load orders for owner.",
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
        if (filter == null || offset < 0 || limit <= 0) {
            throw new IllegalArgumentException(
                    "Invalid order page request."
            );
        }

        List<OrderListing> matches = loadActive(filter);

        int from = Math.min(
                offset,
                matches.size()
        );

        int to = (int) Math.min(
                (long) from + limit,
                matches.size()
        );

        return List.copyOf(
                matches.subList(from, to)
        );
    }

    @Override
    public int countActive(OrderFilter filter) {
        if (filter == null) {
            throw new IllegalArgumentException(
                    "Filter is required."
            );
        }

        return loadActive(filter).size();
    }

    @Override
    public int countActiveByOwner(UUID ownerUuid) {
        if (ownerUuid == null) {
            throw new IllegalArgumentException(
                    "Owner UUID is required."
            );
        }

        String sql = """
                SELECT COUNT(*)
                FROM player_orders
                WHERE owner_uuid = ?
                  AND status = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    ownerUuid.toString()
            );

            statement.setString(
                    2,
                    OrderStatus.ACTIVE.name()
            );

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? result.getInt(1)
                        : 0;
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
        if (orderId == null
                || expectedRemaining < 0
                || deliveredAmount <= 0
                || deliveredAmount > expectedRemaining
                || updatedAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery progress."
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

                statement.setString(
                        3,
                        OrderStatus.COMPLETED.name()
                );

                statement.setLong(4, updatedAt);

                statement.setString(
                        5,
                        orderId.toString()
                );

                statement.setString(
                        6,
                        OrderStatus.ACTIVE.name()
                );

                statement.setInt(7, expectedRemaining);

                return statement.executeUpdate() == 1;
            }
        });
    }

    /**
     * Thanh toán delivery bằng một SQLite transaction duy nhất.
     *
     * Order, escrow, tài khoản người giao, delivery checkpoint,
     * transaction journal và History cùng commit hoặc cùng rollback.
     */
    @Override
    public boolean settleDelivery(
            OrderDeliveryRecord delivery,
            long updatedAt
    ) {
        if (delivery == null || updatedAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid order delivery settlement."
            );
        }

        if (delivery.getStage()
                != OrderDeliveryStage.ITEM_REMOVED) {
            return false;
        }

        return database.getTransactions().execute(connection -> {
            UUID orderId = delivery.getOrderId();
            UUID ownerUuid;
            UUID supplierUuid = delivery.getSupplierUuid();
            UUID deliveryId = delivery.getDeliveryId();

            int totalQuantity;
            int fulfilledQuantity;
            long unitPrice;
            String orderStatus;

            try (PreparedStatement select =
                         connection.prepareStatement("""
                    SELECT owner_uuid,
                           quantity_total,
                           quantity_fulfilled,
                           unit_price,
                           status
                    FROM player_orders
                    WHERE order_id = ?
                    """)) {

                select.setString(
                        1,
                        orderId.toString()
                );

                try (ResultSet result = select.executeQuery()) {
                    if (!result.next()) {
                        return false;
                    }

                    ownerUuid = UUID.fromString(
                            result.getString("owner_uuid")
                    );

                    totalQuantity = result.getInt(
                            "quantity_total"
                    );

                    fulfilledQuantity = result.getInt(
                            "quantity_fulfilled"
                    );

                    unitPrice = result.getLong(
                            "unit_price"
                    );

                    orderStatus = result.getString("status");
                }
            }

            if (!OrderStatus.ACTIVE.name().equals(orderStatus)
                    || ownerUuid.equals(supplierUuid)) {
                return false;
            }

            int remaining = totalQuantity - fulfilledQuantity;
            int accepted = delivery.getAcceptedAmount();

            if (accepted <= 0 || accepted > remaining) {
                return false;
            }

            long payout = Math.multiplyExact(
                    unitPrice,
                    accepted
            );

            long escrowRemaining;
            String escrowStatus;

            try (PreparedStatement escrow =
                         connection.prepareStatement("""
                    SELECT remaining_amount, escrow_status
                    FROM order_money_escrow
                    WHERE order_id = ?
                      AND owner_uuid = ?
                    """)) {

                escrow.setString(
                        1,
                        orderId.toString()
                );

                escrow.setString(
                        2,
                        ownerUuid.toString()
                );

                try (ResultSet result = escrow.executeQuery()) {
                    if (!result.next()) {
                        return false;
                    }

                    escrowRemaining = result.getLong(
                            "remaining_amount"
                    );

                    escrowStatus = result.getString(
                            "escrow_status"
                    );
                }
            }

            if (!"ACTIVE".equals(escrowStatus)
                    || escrowRemaining < payout) {
                return false;
            }

            long accountTime = updatedAt / 1000L;

            try (PreparedStatement createAccount =
                         connection.prepareStatement("""
                    INSERT OR IGNORE INTO player_accounts (
                        uuid,
                        username,
                        balance,
                        created_at,
                        updated_at
                    ) VALUES (?, ?, 0, ?, ?)
                    """)) {

                createAccount.setString(
                        1,
                        supplierUuid.toString()
                );

                createAccount.setString(
                        2,
                        supplierUuid.toString()
                );

                createAccount.setLong(3, accountTime);
                createAccount.setLong(4, accountTime);

                createAccount.executeUpdate();
            }

            /*
             * Cộng tiền cho người giao, có kiểm tra tràn số.
             */
            try (PreparedStatement credit =
                         connection.prepareStatement("""
                    UPDATE player_accounts
                    SET balance = balance + ?,
                        updated_at = ?
                    WHERE uuid = ?
                      AND balance <= ?
                    """)) {

                credit.setLong(1, payout);
                credit.setLong(2, accountTime);

                credit.setString(
                        3,
                        supplierUuid.toString()
                );

                credit.setLong(
                        4,
                        Long.MAX_VALUE - payout
                );

                if (credit.executeUpdate() != 1) {
                    throw new SQLException(
                            "Could not credit order supplier."
                    );
                }
            }

            int newFulfilled = Math.addExact(
                    fulfilledQuantity,
                    accepted
            );

            String newStatus =
                    newFulfilled >= totalQuantity
                            ? OrderStatus.COMPLETED.name()
                            : OrderStatus.ACTIVE.name();

            try (PreparedStatement updateOrder =
                         connection.prepareStatement("""
                    UPDATE player_orders
                    SET quantity_fulfilled = ?,
                        status = ?,
                        updated_at = ?
                    WHERE order_id = ?
                      AND status = ?
                      AND quantity_fulfilled = ?
                    """)) {

                updateOrder.setInt(1, newFulfilled);
                updateOrder.setString(2, newStatus);
                updateOrder.setLong(3, updatedAt);

                updateOrder.setString(
                        4,
                        orderId.toString()
                );

                updateOrder.setString(
                        5,
                        OrderStatus.ACTIVE.name()
                );

                updateOrder.setInt(
                        6,
                        fulfilledQuantity
                );

                if (updateOrder.executeUpdate() != 1) {
                    throw new SQLException(
                            "Order progress changed during settlement."
                    );
                }
            }

            try (PreparedStatement updateEscrow =
                         connection.prepareStatement("""
                    UPDATE order_money_escrow
                    SET remaining_amount = remaining_amount - ?,
                        paid_amount = paid_amount + ?,
                        escrow_status = CASE
                            WHEN remaining_amount - ? = 0
                            THEN 'PAID'
                            ELSE 'ACTIVE'
                        END,
                        updated_at = ?
                    WHERE order_id = ?
                      AND owner_uuid = ?
                      AND escrow_status = 'ACTIVE'
                      AND remaining_amount >= ?
                    """)) {

                updateEscrow.setLong(1, payout);
                updateEscrow.setLong(2, payout);
                updateEscrow.setLong(3, payout);
                updateEscrow.setLong(4, updatedAt);

                updateEscrow.setString(
                        5,
                        orderId.toString()
                );

                updateEscrow.setString(
                        6,
                        ownerUuid.toString()
                );

                updateEscrow.setLong(7, payout);

                if (updateEscrow.executeUpdate() != 1) {
                    throw new SQLException(
                            "Could not update order escrow."
                    );
                }
            }

            /*
             * Chỉ delivery đang ở ITEM_REMOVED mới được quyết toán.
             * Điều kiện này ngăn thanh toán cùng delivery ID hai lần.
             */
            try (PreparedStatement updateDelivery =
                         connection.prepareStatement("""
                    UPDATE order_delivery_records
                    SET stage = 'SETTLED',
                        status = 'COMPLETED',
                        failure_reason = '',
                        updated_at = ?
                    WHERE delivery_id = ?
                      AND order_id = ?
                      AND supplier_uuid = ?
                      AND stage = 'ITEM_REMOVED'
                    """)) {

                updateDelivery.setLong(1, updatedAt);

                updateDelivery.setString(
                        2,
                        deliveryId.toString()
                );

                updateDelivery.setString(
                        3,
                        orderId.toString()
                );

                updateDelivery.setString(
                        4,
                        supplierUuid.toString()
                );

                if (updateDelivery.executeUpdate() != 1) {
                    throw new SQLException(
                            "Delivery checkpoint changed during settlement."
                    );
                }
            }

            /*
             * Delivery ID là transaction ID để không ghi trùng journal.
             */
            try (PreparedStatement journal =
                         connection.prepareStatement("""
                    INSERT INTO transaction_journal (
                        transaction_id,
                        transaction_type,
                        status,
                        actor_uuid,
                        target_uuid,
                        amount,
                        payload,
                        created_at,
                        updated_at
                    ) VALUES (
                        ?,
                        'ORDER_DELIVERY',
                        'COMPLETED',
                        ?,
                        ?,
                        ?,
                        ?,
                        ?,
                        ?
                    )
                    """)) {

                journal.setString(
                        1,
                        deliveryId.toString()
                );

                journal.setString(
                        2,
                        ownerUuid.toString()
                );

                journal.setString(
                        3,
                        supplierUuid.toString()
                );

                journal.setLong(4, payout);

                journal.setString(
                        5,
                        "Delivery for order " + orderId
                );

                journal.setLong(6, accountTime);
                journal.setLong(7, accountTime);

                journal.executeUpdate();
            }

            insertHistory(
                    connection,
                    supplierUuid,
                    "Đã giao đơn mua",
                    "Đã giao " + accepted
                            + "x " + materialKey(connection, orderId)
                            + " cho đơn " + orderId
                            + " và nhận " + payout + "$.",
                    payout,
                    deliveryId,
                    "supplier",
                    updatedAt
            );

            insertHistory(
                    connection,
                    ownerUuid,
                    "Đơn mua đã nhận vật phẩm",
                    "Đơn " + orderId
                            + " đã nhận " + accepted
                            + " vật phẩm từ " + supplierUuid + ".",
                    payout,
                    deliveryId,
                    "owner",
                    updatedAt
            );

            return true;
        });
    }

    private String materialKey(
            Connection connection,
            UUID orderId
    ) throws SQLException {

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                    SELECT material_key
                    FROM player_orders
                    WHERE order_id = ?
                    """)) {

            statement.setString(
                    1,
                    orderId.toString()
            );

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? result.getString("material_key")
                        : "vật phẩm";
            }
        }
    }

    private void insertHistory(
            Connection connection,
            UUID playerUuid,
            String title,
            String details,
            long amount,
            UUID deliveryId,
            String participant,
            long occurredAt
    ) throws SQLException {

        UUID historyId = UUID.nameUUIDFromBytes(
                (deliveryId + ":" + participant)
                        .getBytes(StandardCharsets.UTF_8)
        );

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                    INSERT OR IGNORE INTO player_history (
                        history_id,
                        player_uuid,
                        category,
                        title,
                        details,
                        amount,
                        occurred_at
                    ) VALUES (?, ?, 'ORDER', ?, ?, ?, ?)
                    """)) {

            statement.setString(
                    1,
                    historyId.toString()
            );

            statement.setString(
                    2,
                    playerUuid.toString()
            );

            statement.setString(3, title);
            statement.setString(4, details);
            statement.setLong(5, amount);
            statement.setLong(6, occurredAt);

            statement.executeUpdate();
        }
    }

    @Override
    public boolean updateStatus(
            UUID orderId,
            OrderStatus expectedStatus,
            OrderStatus newStatus,
            long updatedAt
    ) {
        if (orderId == null
                || expectedStatus == null
                || newStatus == null
                || updatedAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid order status update."
            );
        }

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

                statement.setString(
                        1,
                        newStatus.name()
                );

                statement.setLong(2, updatedAt);

                statement.setString(
                        3,
                        orderId.toString()
                );

                statement.setString(
                        4,
                        expectedStatus.name()
                );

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
        if (ownerUuid == null
                || orderId == null
                || updatedAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid order close request."
            );
        }

        return database.getTransactions().execute(connection -> {
            String sql = """
                    UPDATE player_orders
                    SET status = ?,
                        updated_at = ?
                    WHERE order_id = ?
                      AND owner_uuid = ?
                      AND status = ?
                      AND NOT EXISTS (
                          SELECT 1
                          FROM order_delivery_records d
                          WHERE d.order_id = player_orders.order_id
                            AND d.stage <> 'SETTLED'
                      )
                    """;

            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

                statement.setString(
                        1,
                        OrderStatus.CLOSED.name()
                );

                statement.setLong(2, updatedAt);

                statement.setString(
                        3,
                        orderId.toString()
                );

                statement.setString(
                        4,
                        ownerUuid.toString()
                );

                statement.setString(
                        5,
                        OrderStatus.ACTIVE.name()
                );

                if (statement.executeUpdate() != 1) {
                    return false;
                }
            }

            refundEscrow(
                    connection,
                    orderId,
                    ownerUuid,
                    updatedAt
            );

            return true;
        });
    }

    @Override
    public int expireDueWithRefund(long now) {
        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid current timestamp."
            );
        }

        long cutoff = now - ORDER_LIFETIME_MILLIS;

        return database.getTransactions().execute(connection -> {
            List<UUID> dueOrders = new ArrayList<>();

            try (PreparedStatement select =
                         connection.prepareStatement("""
                    SELECT order_id
                    FROM player_orders
                    WHERE status = ?
                      AND created_at <= ?
                      AND NOT EXISTS (
                          SELECT 1
                          FROM order_delivery_records d
                          WHERE d.order_id = player_orders.order_id
                            AND d.stage <> 'SETTLED'
                      )
                    """)) {

                select.setString(
                        1,
                        OrderStatus.ACTIVE.name()
                );

                select.setLong(2, cutoff);

                try (ResultSet result = select.executeQuery()) {
                    while (result.next()) {
                        dueOrders.add(
                                UUID.fromString(
                                        result.getString("order_id")
                                )
                        );
                    }
                }
            }

            int expired = 0;

            for (UUID orderId : dueOrders) {
                UUID ownerUuid = null;

                try (PreparedStatement ownerQuery =
                             connection.prepareStatement("""
                    SELECT owner_uuid
                    FROM player_orders
                    WHERE order_id = ?
                    """)) {

                    ownerQuery.setString(
                            1,
                            orderId.toString()
                    );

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

                try (PreparedStatement update =
                             connection.prepareStatement("""
                    UPDATE player_orders
                    SET status = ?,
                        updated_at = ?
                    WHERE order_id = ?
                      AND status = ?
                    """)) {

                    update.setString(
                            1,
                            OrderStatus.EXPIRED.name()
                    );

                    update.setLong(2, now);

                    update.setString(
                            3,
                            orderId.toString()
                    );

                    update.setString(
                            4,
                            OrderStatus.ACTIVE.name()
                    );

                    if (update.executeUpdate() == 1) {
                        refundEscrow(
                                connection,
                                orderId,
                                ownerUuid,
                                now
                        );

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

        try (PreparedStatement select =
                     connection.prepareStatement("""
                    SELECT remaining_amount, escrow_status
                    FROM order_money_escrow
                    WHERE order_id = ?
                      AND owner_uuid = ?
                    """)) {

            select.setString(
                    1,
                    orderId.toString()
            );

            select.setString(
                    2,
                    ownerUuid.toString()
            );

            try (ResultSet result = select.executeQuery()) {
                if (!result.next()
                        || !"ACTIVE".equals(
                                result.getString("escrow_status")
                        )) {
                    return;
                }

                remaining = result.getLong(
                        "remaining_amount"
                );
            }
        }

        if (remaining > 0) {
            long accountTime = now / 1000L;

            try (PreparedStatement credit =
                         connection.prepareStatement("""
                    UPDATE player_accounts
                    SET balance = balance + ?,
                        updated_at = ?
                    WHERE uuid = ?
                      AND balance <= ?
                    """)) {

                credit.setLong(1, remaining);
                credit.setLong(2, accountTime);

                credit.setString(
                        3,
                        ownerUuid.toString()
                );

                credit.setLong(
                        4,
                        Long.MAX_VALUE - remaining
                );

                if (credit.executeUpdate() != 1) {
                    throw new SQLException(
                            "Could not refund order escrow."
                    );
                }
            }
        }

        try (PreparedStatement update =
                     connection.prepareStatement("""
                    UPDATE order_money_escrow
                    SET remaining_amount = 0,
                        escrow_status = 'REFUNDED',
                        updated_at = ?
                    WHERE order_id = ?
                      AND owner_uuid = ?
                      AND escrow_status = 'ACTIVE'
                    """)) {

            update.setLong(1, now);

            update.setString(
                    2,
                    orderId.toString()
            );

            update.setString(
                    3,
                    ownerUuid.toString()
            );

            if (update.executeUpdate() != 1) {
                throw new SQLException(
                        "Could not close order escrow."
                );
            }
        }

        if (remaining > 0) {
            insertRefundJournal(
                    connection,
                    ownerUuid,
                    orderId,
                    remaining,
                    now
            );

            insertRefundHistory(
                    connection,
                    ownerUuid,
                    orderId,
                    remaining,
                    now
            );
        }
    }

    private void insertRefundJournal(
            Connection connection,
            UUID ownerUuid,
            UUID orderId,
            long amount,
            long now
    ) throws SQLException {

        long accountTime = now / 1000L;

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                    INSERT INTO transaction_journal (
                        transaction_id,
                        transaction_type,
                        status,
                        actor_uuid,
                        target_uuid,
                        amount,
                        payload,
                        created_at,
                        updated_at
                    ) VALUES (?, 'ORDER_REFUND', 'COMPLETED',
                              NULL, ?, ?, ?, ?, ?)
                    """)) {

            statement.setString(
                    1,
                    UUID.randomUUID().toString()
            );

            statement.setString(
                    2,
                    ownerUuid.toString()
            );

            statement.setLong(3, amount);

            statement.setString(
                    4,
                    "Refund remaining escrow for order " + orderId
            );

            statement.setLong(5, accountTime);
            statement.setLong(6, accountTime);

            statement.executeUpdate();
        }
    }

    private void insertRefundHistory(
            Connection connection,
            UUID ownerUuid,
            UUID orderId,
            long amount,
            long now
    ) throws SQLException {

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                    INSERT INTO player_history (
                        history_id,
                        player_uuid,
                        category,
                        title,
                        details,
                        amount,
                        occurred_at
                    ) VALUES (?, ?, 'ORDER', ?, ?, ?, ?)
                    """)) {

            statement.setString(
                    1,
                    UUID.randomUUID().toString()
            );

            statement.setString(
                    2,
                    ownerUuid.toString()
            );

            statement.setString(
                    3,
                    "Hoàn tiền đơn mua"
            );

            statement.setString(
                    4,
                    "Đã hoàn " + amount
                            + "$ tiền escrow còn lại của đơn "
                            + orderId + "."
            );

            statement.setLong(5, amount);
            statement.setLong(6, now);

            statement.executeUpdate();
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
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    OrderStatus.ACTIVE.name()
            );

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

        matches.sort(
                comparatorFor(filter.getSortOrder())
        );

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
                            order.getUnitPrice().getAmount()
                    )
                    .reversed()
                    .thenComparing(newest);

            case MOST_REMAINING -> Comparator
                    .comparingInt(
                            OrderListing::getRemainingQuantity
                    )
                    .reversed()
                    .thenComparing(newest);

            case MOST_DELIVERED -> Comparator
                    .comparingInt(
                            OrderListing::getDeliveredQuantity
                    )
                    .reversed()
                    .thenComparing(newest);

            case NEWEST -> newest;
        };
    }

    private String serializeEnchantments(
            Map<String, Integer> enchantments
    ) {
        if (enchantments == null || enchantments.isEmpty()) {
            return "";
        }

        return enchantments.entrySet()
                .stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry ->
                        entry.getKey() + "=" + entry.getValue()
                )
                .collect(Collectors.joining(","));
    }

    private Map<String, Integer> parseEnchantments(
            String serialized
    ) {
        if (serialized == null || serialized.isBlank()) {
            return Map.of();
        }

        Map<String, Integer> result = new java.util.LinkedHashMap<>();

        for (String part : serialized.split(",")) {
            String[] pair = part.split("=", 2);

            if (pair.length != 2 || pair[0].isBlank()) {
                continue;
            }

            try {
                int level = Integer.parseInt(pair[1]);

                if (level > 0) {
                    result.put(
                            pair[0],
                            level
                    );
                }

            } catch (NumberFormatException ignored) {
                // Bỏ qua dữ liệu enchantment cũ không hợp lệ.
            }
        }

        return Map.copyOf(result);
    }

    private OrderListing mapOrder(ResultSet result)
            throws SQLException {

        int total = result.getInt("quantity_total");
        int delivered = result.getInt("quantity_fulfilled");
        int remaining = total - delivered;
        long createdAt = result.getLong("created_at");

        return new OrderListing(
                UUID.fromString(
                        result.getString("order_id")
                ),
                UUID.fromString(
                        result.getString("owner_uuid")
                ),
                result.getString("material_key"),
                OrderCategory.classify(
                        result.getString("material_key")
                ),
                total,
                remaining,
                delivered,
                Money.of(
                        result.getLong("unit_price")
                ),
                parseEnchantments(
                        result.getString("required_enchantments")
                ),
                OrderStatus.valueOf(
                        result.getString("status")
                ),
                createdAt,
                Math.addExact(
                        createdAt,
                        ORDER_LIFETIME_MILLIS
                ),
                result.getLong("updated_at")
        );
    }
    }
