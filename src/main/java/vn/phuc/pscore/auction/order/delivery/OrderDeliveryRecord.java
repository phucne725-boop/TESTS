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
    private final OrderDeliveryStage stage;
    private final String failureReason;
    private final long createdAt;
    private final long updatedAt;

    /**
     * Constructor tương thích với các bản ghi trước migration V14.
     */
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
        this(
                deliveryId,
                orderId,
                supplierUuid,
                offeredItemData,
                offeredAmount,
                acceptedAmount,
                surplusAmount,
                status,
                legacyStage(status),
                "",
                createdAt,
                updatedAt
        );
    }

    public OrderDeliveryRecord(
            UUID deliveryId,
            UUID orderId,
            UUID supplierUuid,
            byte[] offeredItemData,
            int offeredAmount,
            int acceptedAmount,
            int surplusAmount,
            OrderDeliveryStatus status,
            OrderDeliveryStage stage,
            String failureReason,
            long createdAt,
            long updatedAt
    ) {
        this.deliveryId = Objects.requireNonNull(
                deliveryId,
                "deliveryId"
        );

        this.orderId = Objects.requireNonNull(
                orderId,
                "orderId"
        );

        this.supplierUuid = Objects.requireNonNull(
                supplierUuid,
                "supplierUuid"
        );

        this.status = Objects.requireNonNull(
                status,
                "status"
        );

        this.stage = Objects.requireNonNull(
                stage,
                "stage"
        );

        if (offeredItemData == null || offeredItemData.length == 0) {
            throw new IllegalArgumentException(
                    "Serialized offered item is required."
            );
        }

        if (offeredAmount <= 0
                || acceptedAmount < 0
                || surplusAmount < 0
                || (long) acceptedAmount + surplusAmount
                        != offeredAmount) {
            throw new IllegalArgumentException(
                    "Invalid delivery quantities."
            );
        }

        if (stage.isRecoverable() && acceptedAmount <= 0) {
            throw new IllegalArgumentException(
                    "Recoverable delivery must accept at least one item."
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

        this.failureReason = failureReason == null
                ? ""
                : failureReason.trim();

        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    private static OrderDeliveryStage legacyStage(
            OrderDeliveryStatus status
    ) {
        return switch (status) {
            case COMPLETED, REJECTED, CANCELLED ->
                    OrderDeliveryStage.SETTLED;

            case NEEDS_REVIEW ->
                    OrderDeliveryStage.NEEDS_REVIEW;

            /*
             * Bản cũ không lưu checkpoint lấy vật phẩm.
             * Không thể biết PREPARED cũ đã lấy item hay chưa.
             */
            case PREPARED ->
                    OrderDeliveryStage.NEEDS_REVIEW;
        };
    }

    public OrderDeliveryRecord withStage(
            OrderDeliveryStage newStage,
            OrderDeliveryStatus newStatus,
            String reason,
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
                newStage,
                reason,
                createdAt,
                timestamp
        );
    }

    public UUID getDeliveryId() {
        return deliveryId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getSupplierUuid() {
        return supplierUuid;
    }

    public byte[] getOfferedItemData() {
        return Arrays.copyOf(
                offeredItemData,
                offeredItemData.length
        );
    }

    public int getOfferedAmount() {
        return offeredAmount;
    }

    public int getAcceptedAmount() {
        return acceptedAmount;
    }

    public int getSurplusAmount() {
        return surplusAmount;
    }

    public OrderDeliveryStatus getStatus() {
        return status;
    }

    public OrderDeliveryStage getStage() {
        return stage;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }
    }
