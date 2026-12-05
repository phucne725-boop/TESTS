
package vn.phuc.pscore.auction;

public enum AuctionListingStatus {

    ACTIVE,
    RESERVED,
    SOLD,
    CANCELLED,
    EXPIRED;

    public boolean isActive() {
        return this == ACTIVE;
    }

    public boolean canBePurchased() {
        return this == ACTIVE;
    }

    public boolean isClosed() {
        return this == SOLD
                || this == CANCELLED
                || this == EXPIRED;
    }
}
