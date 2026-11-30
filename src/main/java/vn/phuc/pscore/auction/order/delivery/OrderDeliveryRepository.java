package vn.phuc.pscore.auction.order.delivery;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderDeliveryRepository {

    void save(OrderDeliveryRecord record);

    Optional<OrderDeliveryRecord> findById(UUID deliveryId);

    List<OrderDeliveryRecord> findByOrder(UUID orderId);

    boolean updateStatus(
            UUID deliveryId,
            OrderDeliveryStatus expectedStatus,
            OrderDeliveryStatus newStatus,
            long updatedAt
    );
}
