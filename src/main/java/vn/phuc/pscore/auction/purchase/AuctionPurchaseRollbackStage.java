package vn.phuc.pscore.auction.purchase;

/** Durable checkpoints for the compensating operations of a rolled-back purchase. */
public enum AuctionPurchaseRollbackStage {
    NONE,
    SELLER_REVERSED,
    ITEM_RECLAIMED,
    BUYER_REFUNDED,
    LISTING_RELEASED
}
