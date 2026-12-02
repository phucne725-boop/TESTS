package vn.phuc.pscore.auction.escrow;

public enum AuctionEscrowState {
    HELD,
    CLAIMABLE,
    RELEASED,
    CONSUMED;

    public boolean canTransitionTo(AuctionEscrowState next) {
        if (next == null || this == next) {
            return false;
        }

        return switch (this) {
            case HELD -> next == CLAIMABLE || next == CONSUMED;
            case CLAIMABLE -> next == RELEASED;
            case RELEASED, CONSUMED -> false;
        };
    }
}
