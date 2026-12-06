package vn.phuc.pscore.auction.purchase;

/** Durable checkpoints for one auction purchase. */
public enum AuctionPurchaseStage {
    CREATED,
    LISTING_RESERVED,
    BUYER_DEBITED,
    ITEM_DELIVERED,
    SELLER_CREDITED,
    LISTING_SOLD
}
