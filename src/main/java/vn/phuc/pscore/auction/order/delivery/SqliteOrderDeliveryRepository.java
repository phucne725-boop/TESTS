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
                    accepted_item_data,
                    offered_amount,
                    accepted_amount,
                    surplus_amount,
                    claimed_amount,
                    claim_reserved_amount,
                    claim_status,
                    claim_updated_at,
                    status,
                    stage,
                    failure_reason,
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, record.getDeliveryId().toString());
            statement.setString(2, record.getOrderId().toString());
            statement.setString(3, record.getSupplierUuid().toString());
            statement.setBytes(4, record.getOfferedItemData());
            statement.setBytes(5, record.getAcceptedItemData());
            statement.setInt(6, record.getOfferedAmount());
            statement.setInt(7, record.getAcceptedAmount());
            statement.setInt(8, record.getSurplusAmount());
            statement.setInt(9, record.getClaimedAmount());
            statement.setInt(10, record.getClaimReservedAmount());
            statement.setString(11, record.getClaimStatus());
            statement.setLong(12, record.getClaimUpdatedAt());
            statement.setString(13, record.getStatus().name());
            statement.setString(14, record.getStage().name());
            statement.setString(15, record.getFailureReason());
            statement.setLong(16, record.getCreatedAt());
            statement.setLong(17, record.getUpdatedAt());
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
    public List<OrderDeliveryRecord> findClaimableByOrder(UUID orderId) {
        if (orderId == null) {
            throw new IllegalArgumentException("Order ID is required.");
        }

        String sql = """
                SELECT *
                FROM order_delivery_records
                WHERE order_id = ?
                  AND stage = 'SETTLED'
                  AND status = 'COMPLETED'
                  AND accepted_item_data IS NOT NULL
                  AND claim_status IN ('PENDING', 'PARTIAL')
                  AND claimed_amount < accepted_amount
                ORDER BY created_at ASC, delivery_id ASC
                """;

        List<OrderDeliveryRecord> records = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, orderId.toString());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) records.add(mapRecord(result));
            }
            return List.copyOf(records);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load claimable Order deliveries.", exception);
        }
    }

    @Override
    public boolean setLegacyAcceptedPayload(UUID deliveryId, byte[] acceptedPayload, long updatedAt) {
        if (deliveryId == null || acceptedPayload == null || acceptedPayload.length == 0 || updatedAt < 0) {
            throw new IllegalArgumentException("Invalid legacy Order payload recovery.");
        }
        String sql = """
                UPDATE order_delivery_records
                SET accepted_item_data = ?,
                    claim_status = 'PENDING',
                    claim_updated_at = ?
                WHERE delivery_id = ?
                  AND accepted_item_data IS NULL
                  AND claim_status = 'UNAVAILABLE'
                  AND stage = 'SETTLED'
                  AND status = 'COMPLETED'
                """;
        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setBytes(1, acceptedPayload);
                statement.setLong(2, updatedAt);
                statement.setString(3, deliveryId.toString());
                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean reserveClaim(
            UUID ownerUuid,
            UUID orderId,
            UUID deliveryId,
            int expectedClaimedAmount,
            int reservedAmount,
            long updatedAt
    ) {
        if (ownerUuid == null || orderId == null || deliveryId == null
                || expectedClaimedAmount < 0 || reservedAmount <= 0 || updatedAt < 0) {
            throw new IllegalArgumentException("Invalid Order claim reservation.");
        }

        String sql = """
                UPDATE order_delivery_records
                SET claim_status = 'CLAIMING',
                    claim_reserved_amount = ?,
                    claim_updated_at = ?
                WHERE delivery_id = ?
                  AND order_id = ?
                  AND claimed_amount = ?
                  AND accepted_amount - claimed_amount >= ?
                  AND accepted_item_data IS NOT NULL
                  AND stage = 'SETTLED'
                  AND status = 'COMPLETED'
                  AND claim_status IN ('PENDING', 'PARTIAL')
                  AND EXISTS (
                      SELECT 1 FROM player_orders o
                      WHERE o.order_id = order_delivery_records.order_id
                        AND o.owner_uuid = ?
                  )
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, reservedAmount);
                statement.setLong(2, updatedAt);
                statement.setString(3, deliveryId.toString());
                statement.setString(4, orderId.toString());
                statement.setInt(5, expectedClaimedAmount);
                statement.setInt(6, reservedAmount);
                statement.setString(7, ownerUuid.toString());
                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean finishClaim(
            UUID deliveryId,
            int expectedClaimedAmount,
            int claimedAmountAfter,
            byte[] remainingPayload,
            String claimStatus,
            long updatedAt
    ) {
        if (deliveryId == null || expectedClaimedAmount < 0
                || claimedAmountAfter < expectedClaimedAmount || updatedAt < 0
                || !List.of("PENDING", "PARTIAL", "CLAIMED").contains(claimStatus)) {
            throw new IllegalArgumentException("Invalid Order claim completion.");
        }
        if (("PENDING".equals(claimStatus) || "PARTIAL".equals(claimStatus))
                && (remainingPayload == null || remainingPayload.length == 0)) {
            throw new IllegalArgumentException("Unclaimed Order delivery requires a remaining payload.");
        }
        if ("CLAIMED".equals(claimStatus) && remainingPayload != null) {
            throw new IllegalArgumentException("Fully claimed Order delivery cannot retain a payload.");
        }

        String sql = """
                UPDATE order_delivery_records
                SET accepted_item_data = ?,
                    claimed_amount = ?,
                    claim_reserved_amount = 0,
                    claim_status = ?,
                    claim_updated_at = ?
                WHERE delivery_id = ?
                  AND claimed_amount = ?
                  AND claim_status = 'CLAIMING'
                  AND ? <= accepted_amount
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setBytes(1, remainingPayload);
                statement.setInt(2, claimedAmountAfter);
                statement.setString(3, claimStatus);
                statement.setLong(4, updatedAt);
                statement.setString(5, deliveryId.toString());
                statement.setInt(6, expectedClaimedAmount);
                statement.setInt(7, claimedAmountAfter);
                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public int recoverInterruptedClaims(long now) {
        if (now < 0) throw new IllegalArgumentException("Invalid recovery timestamp.");
        String sql = """
                UPDATE order_delivery_records
                SET claim_status = 'NEEDS_REVIEW',
                    claim_reserved_amount = 0,
                    claim_updated_at = ?
                WHERE claim_status = 'CLAIMING'
                """;
        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setLong(1, now);
                return statement.executeUpdate();
            }
        });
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
                UUID.fromString(result.getString("delivery_id")),
                UUID.fromString(result.getString("order_id")),
                UUID.fromString(result.getString("supplier_uuid")),
                result.getBytes("offered_item_data"),
                result.getBytes("accepted_item_data"),
                result.getInt("offered_amount"),
                result.getInt("accepted_amount"),
                result.getInt("surplus_amount"),
                result.getInt("claimed_amount"),
                result.getInt("claim_reserved_amount"),
                result.getString("claim_status"),
                OrderDeliveryStatus.valueOf(result.getString("status")),
                OrderDeliveryStage.valueOf(result.getString("stage")),
                result.getString("failure_reason"),
                result.getLong("created_at"),
                result.getLong("updated_at"),
                result.getLong("claim_updated_at")
        );
    }
                                    }
