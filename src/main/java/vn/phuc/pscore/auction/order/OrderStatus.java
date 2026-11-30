package vn.phuc.pscore.auction.order;

public enum OrderStatus {
    ACTIVE,
    COMPLETED,
    CLOSED,
    EXPIRED;

    public boolean isActive() {
        return this == ACTIVE;
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == CLOSED || this == EXPIRED;
    }
}
