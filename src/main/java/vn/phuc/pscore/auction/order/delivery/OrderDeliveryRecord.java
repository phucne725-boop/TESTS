package vn.phuc.pscore.auction.order.delivery;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/** A delivery ledger entry. offeredItemData is recovery evidence; acceptedItemData is claimable cargo. */
public final class OrderDeliveryRecord {

    private final UUID deliveryId;
    private final UUID orderId;
    private final UUID supplierUuid;
    private final byte[] offeredItemData;
    private final byte[] acceptedItemData;
    private final int offeredAmount;
    private final int acceptedAmount;
    private final int surplusAmount;
    private final int claimedAmount;
    private final int claimReservedAmount;
    private final String claimStatus;
    private final OrderDeliveryStatus status;
    private final OrderDeliveryStage stage;
    private final String failureReason;
    private final long createdAt;
    private final long updatedAt;
    private final long claimUpdatedAt;

    /** Compatibility constructor for records created before V14. */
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
                deliveryId, orderId, supplierUuid, offeredItemData, null,
                offeredAmount, acceptedAmount, surplusAmount,
                0, 0, "UNAVAILABLE", status, legacyStage(status), "",
                createdAt, updatedAt, 0L
        );
    }

    /** Compatibility constructor for records created with delivery stages but without receive payloads. */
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
        this(
                deliveryId, orderId, supplierUuid, offeredItemData, null,
                offeredAmount, acceptedAmount, surplusAmount,
                0, 0, "UNAVAILABLE", status, stage, failureReason,
                createdAt, updatedAt, 0L
        );
    }

    public OrderDeliveryRecord(
            UUID deliveryId,
            UUID orderId,
            UUID supplierUuid,
            byte[] offeredItemData,
            byte[] acceptedItemData,
            int offeredAmount,
            int acceptedAmount,
            int surplusAmount,
            int claimedAmount,
            int claimReservedAmount,
            String claimStatus,
            OrderDeliveryStatus status,
            OrderDeliveryStage stage,
            String failureReason,
            long createdAt,
            long updatedAt,
            long claimUpdatedAt
    ) {
        this.deliveryId = Objects.requireNonNull(deliveryId, "deliveryId");
        this.orderId = Objects.requireNonNull(orderId, "orderId");
        this.supplierUuid = Objects.requireNonNull(supplierUuid, "supplierUuid");
        this.status = Objects.requireNonNull(status, "status");
        this.stage = Objects.requireNonNull(stage, "stage");

        if (offeredItemData == null || offeredItemData.length == 0) {
            throw new IllegalArgumentException("Serialized offered item is required.");
        }
        if (offeredAmount <= 0 || acceptedAmount < 0 || surplusAmount < 0
                || (long) acceptedAmount + surplusAmount != offeredAmount) {
            throw new IllegalArgumentException("Invalid delivery quantities.");
        }
        if (claimedAmount < 0 || claimedAmount > acceptedAmount
                || claimReservedAmount < 0
                || (long) claimedAmount + claimReservedAmount > acceptedAmount) {
            throw new IllegalArgumentException("Invalid delivery claim quantities.");
        }
        if (acceptedItemData != null && acceptedItemData.length == 0) {
            throw new IllegalArgumentException("Accepted payload cannot be empty.");
        }
        if (acceptedItemData == null && isClaimableState(claimStatus)) {
            throw new IllegalArgumentException("Claimable delivery requires an accepted payload.");
        }
        if (createdAt < 0 || updatedAt < createdAt || claimUpdatedAt < 0) {
            throw new IllegalArgumentException("Invalid delivery timestamps.");
        }

        this.offeredItemData = Arrays.copyOf(offeredItemData, offeredItemData.length);
        this.acceptedItemData = acceptedItemData == null
                ? null : Arrays.copyOf(acceptedItemData, acceptedItemData.length);
        this.offeredAmount = offeredAmount;
        this.acceptedAmount = acceptedAmount;
        this.surplusAmount = surplusAmount;
        this.claimedAmount = claimedAmount;
        this.claimReservedAmount = claimReservedAmount;
        this.claimStatus = normalizeClaimStatus(claimStatus);
        this.failureReason = failureReason == null ? "" : failureReason.trim();
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.claimUpdatedAt = claimUpdatedAt;
    }

    private static boolean isClaimableState(String value) {
        return "PENDING".equalsIgnoreCase(value) || "PARTIAL".equalsIgnoreCase(value)
                || "CLAIMING".equalsIgnoreCase(value);
    }

    private static String normalizeClaimStatus(String value) {
        if (value == null || value.isBlank()) {
            return "UNAVAILABLE";
        }
        String normalized = value.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (normalized) {
            case "UNAVAILABLE", "PENDING", "PARTIAL", "CLAIMING", "CLAIMED", "NEEDS_REVIEW" -> normalized;
            default -> throw new IllegalArgumentException("Unknown claim status: " + value);
        };
    }

    private static OrderDeliveryStage legacyStage(OrderDeliveryStatus status) {
        return switch (status) {
            case COMPLETED, REJECTED, CANCELLED -> OrderDeliveryStage.SETTLED;
            case NEEDS_REVIEW, PREPARED -> OrderDeliveryStage.NEEDS_REVIEW;
        };
    }

    public OrderDeliveryRecord withStage(
            OrderDeliveryStage newStage,
            OrderDeliveryStatus newStatus,
            String reason,
            long timestamp
    ) {
        return new OrderDeliveryRecord(
                deliveryId, orderId, supplierUuid, offeredItemData, acceptedItemData,
                offeredAmount, acceptedAmount, surplusAmount, claimedAmount,
                claimReservedAmount, claimStatus, newStatus, newStage, reason,
                createdAt, timestamp, claimUpdatedAt
        );
    }

    public UUID getDeliveryId() { return deliveryId; }
    public UUID getOrderId() { return orderId; }
    public UUID getSupplierUuid() { return supplierUuid; }
    public byte[] getOfferedItemData() { return Arrays.copyOf(offeredItemData, offeredItemData.length); }
    public byte[] getAcceptedItemData() {
        return acceptedItemData == null ? null : Arrays.copyOf(acceptedItemData, acceptedItemData.length);
    }
    public int getOfferedAmount() { return offeredAmount; }
    public int getAcceptedAmount() { return acceptedAmount; }
    public int getSurplusAmount() { return surplusAmount; }
    public int getClaimedAmount() { return claimedAmount; }
    public int getClaimReservedAmount() { return claimReservedAmount; }
    public String getClaimStatus() { return claimStatus; }
    public OrderDeliveryStatus getStatus() { return status; }
    public OrderDeliveryStage getStage() { return stage; }
    public String getFailureReason() { return failureReason; }
    public long getCreatedAt() { return createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public long getClaimUpdatedAt() { return claimUpdatedAt; }

    public int getUnclaimedAmount() {
        return Math.max(0, acceptedAmount - claimedAmount);
    }

    public boolean isClaimable() {
        return acceptedItemData != null
                && stage == OrderDeliveryStage.SETTLED
                && status == OrderDeliveryStatus.COMPLETED
                && ("PENDING".equals(claimStatus) || "PARTIAL".equals(claimStatus))
                && claimedAmount < acceptedAmount;
    }
        }
