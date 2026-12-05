
package vn.phuc.pscore.auction;

public enum AuctionListingFilter {

    ALL,
    SINGLE_ITEM,
    STACK,
    NON_STACKABLE,
    SHULKER;

    public boolean matches(AuctionItemData item) {
        if (item == null) {
            return false;
        }

        return switch (this) {
            case ALL -> true;

            case SINGLE_ITEM ->
                    item.getAmount() == 1
                            && !item.isNonStackable()
                            && !item.isShulker();

            case STACK ->
                    item.getAmount() > 1
                            && !item.isNonStackable()
                            && !item.isShulker();

            case NON_STACKABLE ->
                    item.isNonStackable()
                            && !item.isShulker();

            case SHULKER -> item.isShulker();
        };
    }

    public AuctionListingFilter next() {
        AuctionListingFilter[] values = values();

        return values[
                (ordinal() + 1) % values.length
        ];
    }
}
