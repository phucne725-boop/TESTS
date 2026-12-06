package vn.phuc.pscore.auction;

import java.util.Comparator;

public enum AuctionSortOrder {

    CHEAPEST,
    HIGHEST,
    NEWEST,
    OLDEST;

    public Comparator<AuctionListing> comparator() {
        Comparator<AuctionListing> newestFirst =
                Comparator.comparingLong(
                        AuctionListing::getCreatedAt
                ).reversed();

        Comparator<AuctionListing> oldestFirst =
                Comparator.comparingLong(
                        AuctionListing::getCreatedAt
                );

        return switch (this) {
            case CHEAPEST ->
                    Comparator.comparingLong(
                            (AuctionListing listing) ->
                                    listing.getPrice().getAmount()
                    ).thenComparing(newestFirst);

            case HIGHEST ->
                    Comparator.comparingLong(
                            (AuctionListing listing) ->
                                    listing.getPrice().getAmount()
                    ).reversed().thenComparing(newestFirst);

            case NEWEST ->
                    newestFirst.thenComparingLong(
                            listing -> listing.getPrice().getAmount()
                    );

            case OLDEST ->
                    oldestFirst.thenComparingLong(
                            listing -> listing.getPrice().getAmount()
                    );
        };
    }

    public AuctionSortOrder next() {
        AuctionSortOrder[] values = values();

        return values[
                (ordinal() + 1) % values.length
        ];
    }
}
