package vn.phuc.pscore.auction.order.delivery;

public enum OrderDeliveryStatus {
    PREPARED,
    COMPLETED,
    REJECTED,
    CANCELLED,
    NEEDS_REVIEW;

    public boolean isTerminal() {
        return this == COMPLETED
                || this == REJECTED
                || this == CANCELLED;
    }
}
