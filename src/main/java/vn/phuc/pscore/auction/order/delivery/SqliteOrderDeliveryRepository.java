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
        this.database = database;
    }

    @Override
    public void save(OrderDeliveryRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("Delivery record is required.");
        }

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
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, record.getDeliveryId().toString());
                statement.setString(2, record.getOrderId().toString());
                statement.setString(3, record.getSupplierUuid().toString());
                statement.setBytes(4, record.getOfferedItemData());
                statement.setInt(5, record.getOfferedAmount());
                statement.setInt(6, record.getAcceptedAmount());
                statement.setInt(7, record.getSurplusAmount());
                statement.setString(8, record.getStatus().name());
                statement.setLong(9, record.getCreatedAt());
                statement.setLong(10, record.getUpdatedAt());
                statement.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public Optional<OrderDeliveryRecord> findById(UUID deliveryId) {
        if (deliveryId == null) {
            throw new IllegalArgumentException("Delivery ID is required.");
        }

        String sql = """
                SELECT *
                FROM order_delivery_records
                WHERE delivery_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, deliveryId.toString());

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
            throw new IllegalArgumentException("Order ID is required.");
        }

        String sql = """
                SELECT *
                FROM order_delivery_records
                WHERE order_id = ?
                ORDER BY created_at DESC
                """;

        List<OrderDeliveryRecord> records = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, orderId.toString());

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

        // Không cho phép chuyển ngược hoặc hoàn tất qua thao tác trạng thái đơn lẻ.
        if (expectedStatus != OrderDeliveryStatus.PREPARED
                || (newStatus != OrderDeliveryStatus.CANCELLED
                && newStatus != OrderDeliveryStatus.NEEDS_REVIEW)) {
            return false;
        }

        String sql = """
                UPDATE order_delivery_records
                SET status = ?,
                    updated_at = ?
                WHERE delivery_id = ?
                  AND status = ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, newStatus.name());
                statement.setLong(2, updatedAt);
                statement.setString(3, deliveryId.toString());
                statement.setString(4, expectedStatus.name());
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
                result.getInt("offered_amount"),
                result.getInt("accepted_amount"),
                result.getInt("surplus_amount"),
                OrderDeliveryStatus.valueOf(result.getString("status")),
                result.getLong("created_at"),
                result.getLong("updated_at")
        );
    }
        }
