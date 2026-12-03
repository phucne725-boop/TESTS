package vn.phuc.pscore.auction;

import java.util.Comparator;

public enum AuctionSortOrder {

    CHEAPEST,
    HIGHEST,
    NEWEST,
    OLDEST;

    public Comparator<AuctionListing> comparator() {
        return switch (this) {
            case CHEAPEST ->
                    Comparator
                            .comparingLong((AuctionListing listing) ->
                                    listing.getPrice().getAmount())
                            .thenComparing(
                                    AuctionListing::getCreatedAt,
                                    Comparator.reverseOrder()
                            );

            case HIGHEST ->
                    Comparator
                            .comparingLong((AuctionListing listing) ->
                                    listing.getPrice().getAmount())
                            .reversed();

            case NEWEST ->
                    Comparator
                            .comparingLong((AuctionListing listing) ->
                                    listing.getCreatedAt())
                            .reversed();

            case OLDEST ->
                    Comparator
                            .comparingLong((AuctionListing listing) ->
                                    listing.getCreatedAt());

        };
    }

    public AuctionSortOrder next() {
        AuctionSortOrder[] values = values();

        return values[
                (ordinal() + 1) % values.length
        ];
    }
}
