package vn.phuc.pscore.auction;

public enum AuctionListingStatus {
    ACTIVE,
    SOLD,
    CANCELLED,
    EXPIRED;

    public boolean isActive() {
        return this == ACTIVE;
    }
}
