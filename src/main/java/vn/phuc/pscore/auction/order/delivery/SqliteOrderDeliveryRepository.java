package vn.phuc.pscore.auction.order.delivery;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class SqliteOrderDeliveryRepository
        implements OrderDeliveryRepository {

    private final DatabaseManager database;

    public SqliteOrderDeliveryRepository(DatabaseManager database) {
        this.database = java.util.Objects.requireNonNull(
                database,
                "database"
        );
    }

    @Override
    public void save(OrderDeliveryRecord record) {
        if (record == null) {
            throw new IllegalArgumentException(
                    "Delivery record is required."
            );
        }

        database.getTransactions().execute(connection -> {
            validateAndReserveQuantity(connection, record);
            insertRecord(connection, record);
            return null;
        });
    }

    private void validateAndReserveQuantity(
            Connection connection,
            OrderDeliveryRecord record
    ) throws SQLException {

        String ownerUuid;
        String status;
        int remaining;

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                    SELECT owner_uuid,
                           status,
                           quantity_total - quantity_fulfilled
                               AS remaining
                    FROM player_orders
                    WHERE order_id = ?
                    """)) {

            statement.setString(
                    1,
                    record.getOrderId().toString()
            );

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalStateException(
                            "Order no longer exists."
                    );
                }

                ownerUuid = result.getString("owner_uuid");
                status = result.getString("status");
                remaining = result.getInt("remaining");
            }
        }

        if (!"ACTIVE".equals(status)) {
            throw new IllegalStateException(
                    "Order is no longer active."
            );
        }

        if (record.getSupplierUuid().toString().equals(ownerUuid)) {
            throw new IllegalArgumentException(
                    "Order owner cannot deliver to their own order."
            );
        }

        int reserved = 0;

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                    SELECT COALESCE(SUM(accepted_amount), 0)
                    FROM order_delivery_records
                    WHERE order_id = ?
                      AND stage <> 'SETTLED'
                    """)) {

            statement.setString(
                    1,
                    record.getOrderId().toString()
            );

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    reserved = result.getInt(1);
                }
            }
        }

        if (record.getAcceptedAmount() > remaining - reserved) {
            throw new IllegalStateException(
                    "Another delivery has already reserved this order quantity."
            );
        }
    }

    private void insertRecord(
            Connection connection,
            OrderDeliveryRecord record
    ) throws SQLException {

        String sql = """
                INSERT INTO order_delivery_records (
                    delivery_id,
                    order_id,
                    supplier_uuid,
                    offered_item_data,
                    offered_amount,
                    accepted_amount,
                    surplus_amount,
                    status,
                    stage,
                    failure_reason,
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    record.getDeliveryId().toString()
            );

            statement.setString(
                    2,
                    record.getOrderId().toString()
            );

            statement.setString(
                    3,
                    record.getSupplierUuid().toString()
            );

            statement.setBytes(
                    4,
                    record.getOfferedItemData()
            );

            statement.setInt(
                    5,
                    record.getOfferedAmount()
            );

            statement.setInt(
                    6,
                    record.getAcceptedAmount()
            );

            statement.setInt(
                    7,
                    record.getSurplusAmount()
            );

            statement.setString(
                    8,
                    record.getStatus().name()
            );

            statement.setString(
                    9,
                    record.getStage().name()
            );

            statement.setString(
                    10,
                    record.getFailureReason()
            );

            statement.setLong(
                    11,
                    record.getCreatedAt()
            );

            statement.setLong(
                    12,
                    record.getUpdatedAt()
            );

            statement.executeUpdate();
        }
    }

    @Override
    public Optional<OrderDeliveryRecord> findById(UUID deliveryId) {
        if (deliveryId == null) {
            throw new IllegalArgumentException(
                    "Delivery ID is required."
            );
        }

        String sql = """
                SELECT *
                FROM order_delivery_records
                WHERE delivery_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    deliveryId.toString()
            );

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(mapRecord(result))
                        : Optional.empty();
            }

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load order delivery record.",
                    exception
            );
        }
    }

    @Override
    public List<OrderDeliveryRecord> findByOrder(UUID orderId) {
        if (orderId == null) {
            throw new IllegalArgumentException(
                    "Order ID is required."
            );
        }

        String sql = """
                SELECT *
                FROM order_delivery_records
                WHERE order_id = ?
                ORDER BY created_at DESC, delivery_id DESC
                """;

        List<OrderDeliveryRecord> records = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    orderId.toString()
            );

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    records.add(mapRecord(result));
                }
            }

            return List.copyOf(records);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load order delivery history.",
                    exception
            );
        }
    }

    @Override
    public List<OrderDeliveryRecord> findRecoverable() {
        String sql = """
                SELECT *
                FROM order_delivery_records
                WHERE stage IN (
                    'PREPARED',
                    'ITEM_REMOVAL_STARTED',
                    'ITEM_REMOVED'
                )
                ORDER BY created_at ASC, delivery_id ASC
                """;

        List<OrderDeliveryRecord> records = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {

            while (result.next()) {
                records.add(mapRecord(result));
            }

            return List.copyOf(records);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load recoverable order deliveries.",
                    exception
            );
        }
    }

    @Override
    public boolean updateStage(
            UUID deliveryId,
            OrderDeliveryStage expectedStage,
            OrderDeliveryStage newStage,
            OrderDeliveryStatus newStatus,
            String failureReason,
            long updatedAt
    ) {
        if (deliveryId == null
                || expectedStage == null
                || newStage == null
                || newStatus == null
                || updatedAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery stage update."
            );
        }

        String sql = """
                UPDATE order_delivery_records
                SET stage = ?,
                    status = ?,
                    failure_reason = ?,
                    updated_at = ?
                WHERE delivery_id = ?
                  AND stage = ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

                statement.setString(
                        1,
                        newStage.name()
                );

                statement.setString(
                        2,
                        newStatus.name()
                );

                statement.setString(
                        3,
                        failureReason == null
                                ? ""
                                : failureReason
                );

                statement.setLong(
                        4,
                        updatedAt
                );

                statement.setString(
                        5,
                        deliveryId.toString()
                );

                statement.setString(
                        6,
                        expectedStage.name()
                );

                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean updateStatus(
            UUID deliveryId,
            OrderDeliveryStatus expectedStatus,
            OrderDeliveryStatus newStatus,
            long updatedAt
    ) {
        if (deliveryId == null
                || expectedStatus == null
                || newStatus == null
                || updatedAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery status update."
            );
        }

        String sql = """
                UPDATE order_delivery_records
                SET status = ?,
                    updated_at = ?
                WHERE delivery_id = ?
                  AND status = ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

                statement.setString(
                        1,
                        newStatus.name()
                );

                statement.setLong(
                        2,
                        updatedAt
                );

                statement.setString(
                        3,
                        deliveryId.toString()
                );

                statement.setString(
                        4,
                        expectedStatus.name()
                );

                return statement.executeUpdate() == 1;
            }
        });
    }

    private OrderDeliveryRecord mapRecord(ResultSet result)
            throws SQLException {

        return new OrderDeliveryRecord(
                UUID.fromString(
                        result.getString("delivery_id")
                ),
                UUID.fromString(
                        result.getString("order_id")
                ),
                UUID.fromString(
                        result.getString("supplier_uuid")
                ),
                result.getBytes("offered_item_data"),
                result.getInt("offered_amount"),
                result.getInt("accepted_amount"),
                result.getInt("surplus_amount"),
                OrderDeliveryStatus.valueOf(
                        result.getString("status")
                ),
                OrderDeliveryStage.valueOf(
                        result.getString("stage")
                ),
                result.getString("failure_reason"),
                result.getLong("created_at"),
                result.getLong("updated_at")
        );
    }
                    }
