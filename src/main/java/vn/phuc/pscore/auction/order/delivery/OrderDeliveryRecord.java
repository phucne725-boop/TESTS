package vn.phuc.pscore.auction.order.delivery;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

public final class OrderDeliveryRecord {

    private final UUID deliveryId;
    private final UUID orderId;
    private final UUID supplierUuid;
    private final byte[] offeredItemData;
    private final int offeredAmount;
    private final int acceptedAmount;
    private final int surplusAmount;
    private final OrderDeliveryStatus status;
    private final long createdAt;
    private final long updatedAt;

    public OrderDeliveryRecord(
            UUID deliveryId,
            UUID orderId,
            UUID supplierUuid,
            byte[] offeredItemData,
            int offeredAmount,
            int acceptedAmount,
            int surplusAmount,
            OrderDeliveryStatus status,
            long createdAt,
            long updatedAt
    ) {
        this.deliveryId = Objects.requireNonNull(deliveryId);
        this.orderId = Objects.requireNonNull(orderId);
        this.supplierUuid = Objects.requireNonNull(supplierUuid);
        this.status = Objects.requireNonNull(status);

        if (offeredItemData == null || offeredItemData.length == 0) {
            throw new IllegalArgumentException(
                    "Serialized offered item is required."
            );
        }

        if (offeredAmount <= 0
                || acceptedAmount < 0
                || surplusAmount < 0
                || (long) acceptedAmount + surplusAmount != offeredAmount) {
            throw new IllegalArgumentException(
                    "Invalid delivery quantities."
            );
        }

        if (createdAt < 0 || updatedAt < createdAt) {
            throw new IllegalArgumentException(
                    "Invalid delivery timestamps."
            );
        }

        this.offeredItemData = Arrays.copyOf(
                offeredItemData,
                offeredItemData.length
        );
        this.offeredAmount = offeredAmount;
        this.acceptedAmount = acceptedAmount;
        this.surplusAmount = surplusAmount;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public OrderDeliveryRecord withStatus(
            OrderDeliveryStatus newStatus,
            long timestamp
    ) {
        return new OrderDeliveryRecord(
                deliveryId,
                orderId,
                supplierUuid,
                offeredItemData,
                offeredAmount,
                acceptedAmount,
                surplusAmount,
                newStatus,
                createdAt,
                timestamp
        );
    }

    public UUID getDeliveryId() { return deliveryId; }
    public UUID getOrderId() { return orderId; }
    public UUID getSupplierUuid() { return supplierUuid; }

    public byte[] getOfferedItemData() {
        return Arrays.copyOf(
                offeredItemData,
                offeredItemData.length
        );
    }

    public int getOfferedAmount() { return offeredAmount; }
    public int getAcceptedAmount() { return acceptedAmount; }
    public int getSurplusAmount() { return surplusAmount; }
    public OrderDeliveryStatus getStatus() { return status; }
    public long getCreatedAt() { return createdAt; }
    public long getUpdatedAt() { return updatedAt; }
}
