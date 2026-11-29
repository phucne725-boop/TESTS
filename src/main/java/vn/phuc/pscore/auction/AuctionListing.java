package vn.phuc.pscore.auction;

import vn.phuc.pscore.economy.Money;

import java.util.Objects;
import java.util.UUID;

public final class AuctionListing {

    private final UUID listingId;
    private final UUID sellerUuid;
    private final AuctionItemData itemData;
    private final int quantity;
    private final Money price;
    private final AuctionListingStatus status;
    private final long createdAt;
    private final long updatedAt;

    public AuctionListing(
            UUID listingId,
            UUID sellerUuid,
            AuctionItemData itemData,
            int quantity,
            Money price,
            AuctionListingStatus status,
            long createdAt,
            long updatedAt
    ) {
        this.listingId = Objects.requireNonNull(listingId);
        this.sellerUuid = Objects.requireNonNull(sellerUuid);
        this.itemData = Objects.requireNonNull(itemData);
        this.price = Objects.requireNonNull(price);
        this.status = Objects.requireNonNull(status);

        if (quantity <= 0) {
            throw new IllegalArgumentException(
                    "Listing quantity must be positive."
            );
        }
        if (itemData.getAmount() != quantity) {
            throw new IllegalArgumentException(
                    "Item amount must match listing quantity."
            );
        }
        if (price.isZero()) {
            throw new IllegalArgumentException(
                    "Listing price must be positive."
            );
        }
        if (createdAt < 0 || updatedAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid listing timestamp."
            );
        }

        this.quantity = quantity;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public AuctionListing withStatus(
            AuctionListingStatus newStatus,
            long timestamp
    ) {
        return new AuctionListing(
                listingId,
                sellerUuid,
                itemData,
                quantity,
                price,
                newStatus,
                createdAt,
                timestamp
        );
    }

    public UUID getListingId() {
        return listingId;
    }

    public UUID getSellerUuid() {
        return sellerUuid;
    }

    public AuctionItemData getItemData() {
        return itemData;
    }

    public int getQuantity() {
        return quantity;
    }

    public Money getPrice() {
        return price;
    }

    public AuctionListingStatus getStatus() {
        return status;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public boolean isActive() {
        return status.isActive();
    }
}
