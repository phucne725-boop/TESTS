package vn.phuc.pscore.auction.purchase;

import java.util.Objects;
import java.util.UUID;

/**
 * Durable journal record for an AH purchase.
 * itemData is Base64(ItemStack#serializeAsBytes()), including metadata,
 * enchantments, shulker contents and the original stack amount.
 */
public record AuctionPurchaseRecord(
        UUID requestId,
        UUID listingId,
        UUID buyerId,
        UUID sellerId,
        String itemType,
        int itemAmount,
        long price,
        String itemData,
        AuctionPurchaseStatus status,
        AuctionPurchaseStage stage,
        boolean rollbackRequested,
        AuctionPurchaseRollbackStage rollbackStage,
        String lastError,
        long createdAt,
        long updatedAt
) {
    public AuctionPurchaseRecord {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(buyerId, "buyerId");
        Objects.requireNonNull(sellerId, "sellerId");
        Objects.requireNonNull(itemType, "itemType");
        Objects.requireNonNull(itemData, "itemData");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(rollbackStage, "rollbackStage");

        if (itemType.isBlank()) {
            throw new IllegalArgumentException("itemType cannot be blank");
        }
        if (itemAmount <= 0) {
            throw new IllegalArgumentException("itemAmount must be positive");
        }
        if (price <= 0) {
            throw new IllegalArgumentException("price must be positive");
        }
        if (createdAt < 0 || updatedAt < createdAt) {
            throw new IllegalArgumentException("Invalid timestamps");
        }

        lastError = Objects.requireNonNullElse(lastError, "");
    }

    public AuctionPurchaseRecord withStage(
            AuctionPurchaseStage newStage,
            long timestamp
    ) {
        return copy(
                status,
                Objects.requireNonNull(newStage, "newStage"),
                rollbackRequested,
                rollbackStage,
                lastError,
                timestamp
        );
    }

    public AuctionPurchaseRecord withRollbackRequested(
            String reason,
            long timestamp
    ) {
        return copy(
                AuctionPurchaseStatus.PENDING,
                stage,
                true,
                rollbackStage,
                Objects.requireNonNullElse(reason, "Rollback requested"),
                timestamp
        );
    }

    public AuctionPurchaseRecord withRollbackStage(
            AuctionPurchaseRollbackStage newStage,
            long timestamp
    ) {
        return copy(
                status,
                stage,
                rollbackRequested,
                Objects.requireNonNull(newStage, "newStage"),
                lastError,
                timestamp
        );
    }

    public AuctionPurchaseRecord withError(
            String error,
            long timestamp
    ) {
        return copy(
                status,
                stage,
                rollbackRequested,
                rollbackStage,
                Objects.requireNonNullElse(error, ""),
                timestamp
        );
    }

    public AuctionPurchaseRecord withStatus(
            AuctionPurchaseStatus newStatus,
            long timestamp
    ) {
        return copy(
                Objects.requireNonNull(newStatus, "newStatus"),
                stage,
                false,
                rollbackStage,
                lastError,
                timestamp
        );
    }

    private AuctionPurchaseRecord copy(
            AuctionPurchaseStatus newStatus,
            AuctionPurchaseStage newStage,
            boolean newRollbackRequested,
            AuctionPurchaseRollbackStage newRollbackStage,
            String newLastError,
            long timestamp
    ) {
        return new AuctionPurchaseRecord(
                requestId,
                listingId,
                buyerId,
                sellerId,
                itemType,
                itemAmount,
                price,
                itemData,
                newStatus,
                newStage,
                newRollbackRequested,
                newRollbackStage,
                newLastError,
                createdAt,
                Math.max(timestamp, createdAt)
        );
    }

    public boolean belongsTo(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return buyerId.equals(playerId) || sellerId.equals(playerId);
    }

    public boolean matches(AuctionPurchaseRequest request) {
        Objects.requireNonNull(request, "request");
        return requestId.equals(request.requestId())
                && listingId.equals(request.listingId())
                && buyerId.equals(request.buyerId());
    }

    public boolean reached(AuctionPurchaseStage checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        return stage.ordinal() >= checkpoint.ordinal();
    }

    public boolean reached(AuctionPurchaseRollbackStage checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        return rollbackStage.ordinal() >= checkpoint.ordinal();
    }
}
