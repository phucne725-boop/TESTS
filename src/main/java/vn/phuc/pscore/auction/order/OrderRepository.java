package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.auction.order.delivery.OrderDeliveryRecord;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository {

    void save(OrderListing order);

    void saveWithEscrow(
            OrderListing order,
            long totalAmount
    );

    Optional<OrderListing> findById(UUID orderId);

    List<OrderListing> findByOwner(UUID ownerUuid);

    List<OrderListing> findActive(
            OrderFilter filter,
            int offset,
            int limit
    );

    int countActive(OrderFilter filter);

    int countActiveByOwner(UUID ownerUuid);

    boolean updateProgress(
            UUID orderId,
            int expectedRemaining,
            int deliveredAmount,
            long updatedAt
    );

    boolean settleDelivery(
            OrderDeliveryRecord delivery,
            long updatedAt
    );

    boolean updateStatus(
            UUID orderId,
            OrderStatus expectedStatus,
            OrderStatus newStatus,
            long updatedAt
    );

    boolean closeWithRefund(
            UUID ownerUuid,
            UUID orderId,
            long updatedAt
    );

    int expireDueWithRefund(long now);

    int expireDue(long now);
}
