package vn.phuc.pscore.auction.purchase;

import java.util.Objects;
import java.util.UUID;

public record AuctionPurchaseRequest(
        UUID requestId,
        UUID listingId,
        UUID buyerId
) {
    public AuctionPurchaseRequest {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(buyerId, "buyerId");
    }

    public static AuctionPurchaseRequest create(
            UUID listingId,
            UUID buyerId
    ) {
        return new AuctionPurchaseRequest(
                UUID.randomUUID(),
                listingId,
                buyerId
        );
    }
}
