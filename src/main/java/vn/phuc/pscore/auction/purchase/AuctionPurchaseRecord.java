package vn.phuc.pscore.auction.purchase;

import java.util.Objects;
import java.util.UUID;

public record AuctionPurchaseRecord(
        UUID requestId,
        UUID listingId,
        UUID buyerId,
        UUID sellerId,
        String itemType,
        int itemAmount,
        long price,
        AuctionPurchaseStatus status,
        long createdAt,
        long updatedAt
) {
    public AuctionPurchaseRecord {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(buyerId, "buyerId");
        Objects.requireNonNull(sellerId, "sellerId");
        Objects.requireNonNull(itemType, "itemType");
        Objects.requireNonNull(status, "status");

        if (itemType.isBlank()) {
            throw new IllegalArgumentException(
                    "itemType cannot be blank"
            );
        }

        if (itemAmount <= 0) {
            throw new IllegalArgumentException(
                    "itemAmount must be positive"
            );
        }

        if (price <= 0) {
            throw new IllegalArgumentException(
                    "price must be positive"
            );
        }

        if (createdAt < 0 || updatedAt < createdAt) {
            throw new IllegalArgumentException(
                    "Invalid timestamps"
            );
        }
    }

    public AuctionPurchaseRecord withStatus(
            AuctionPurchaseStatus newStatus,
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
                Objects.requireNonNull(newStatus, "newStatus"),
                createdAt,
                Math.max(timestamp, createdAt)
        );
    }

    public boolean belongsTo(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        return buyerId.equals(playerId)
                || sellerId.equals(playerId);
    }

    public boolean matches(AuctionPurchaseRequest request) {
        Objects.requireNonNull(request, "request");

        return requestId.equals(request.requestId())
                && listingId.equals(request.listingId())
                && buyerId.equals(request.buyerId());
    }
}
