package vn.phuc.pscore.auction.purchase;

/** Durable forward checkpoints for one AH purchase. */
public enum AuctionPurchaseStage {
    CREATED,
    LISTING_RESERVED,
    BUYER_DEBITED,
    ITEM_DELIVERY_STARTED,
    ITEM_DELIVERED,
    SELLER_CREDITED,
    LISTING_SOLD
}
