package vn.phuc.pscore.auction.order.delivery;

public enum OrderDeliveryStage {
    PREPARED,
    ITEM_REMOVAL_STARTED,
    ITEM_REMOVED,
    SETTLED,
    NEEDS_REVIEW;

    public boolean isRecoverable() {
        return this == PREPARED
                || this == ITEM_REMOVAL_STARTED
                || this == ITEM_REMOVED;
    }

    public boolean isTerminal() {
        return this == SETTLED
                || this == NEEDS_REVIEW;
    }
}
