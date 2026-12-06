package vn.phuc.pscore.auction.order.delivery;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderDeliveryRepository {

    void save(OrderDeliveryRecord record);

    Optional<OrderDeliveryRecord> findById(UUID deliveryId);

    List<OrderDeliveryRecord> findByOrder(UUID orderId);

    List<OrderDeliveryRecord> findRecoverable();

    boolean updateStage(
            UUID deliveryId,
            OrderDeliveryStage expectedStage,
            OrderDeliveryStage newStage,
            OrderDeliveryStatus newStatus,
            String failureReason,
            long updatedAt
    );

    boolean updateStatus(
            UUID deliveryId,
            OrderDeliveryStatus expectedStatus,
            OrderDeliveryStatus newStatus,
            long updatedAt
    );
}
