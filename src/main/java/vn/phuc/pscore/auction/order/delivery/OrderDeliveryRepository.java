package vn.phuc.pscore.auction.order.delivery;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderDeliveryRepository {

    void save(OrderDeliveryRecord record);

    Optional<OrderDeliveryRecord> findById(UUID deliveryId);

    List<OrderDeliveryRecord> findByOrder(UUID orderId);

    List<OrderDeliveryRecord> findRecoverable();

    List<OrderDeliveryRecord> findClaimableByOrder(UUID orderId);

    boolean setLegacyAcceptedPayload(UUID deliveryId, byte[] acceptedPayload, long updatedAt);

    boolean reserveClaim(
            UUID ownerUuid,
            UUID orderId,
            UUID deliveryId,
            int expectedClaimedAmount,
            int reservedAmount,
            long updatedAt
    );

    boolean finishClaim(
            UUID deliveryId,
            int expectedClaimedAmount,
            int claimedAmountAfter,
            byte[] remainingPayload,
            String claimStatus,
            long updatedAt
    );

    int recoverInterruptedClaims(long now);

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
