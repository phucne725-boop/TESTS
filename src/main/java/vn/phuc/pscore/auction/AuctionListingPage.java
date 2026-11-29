package vn.phuc.pscore.auction;

import java.util.List;

public final class AuctionListingPage {

    private final List<AuctionListing> listings;
    private final int pageIndex;
    private final int pageSize;
    private final int totalItems;

    public AuctionListingPage(
            List<AuctionListing> listings,
            int pageIndex,
            int pageSize,
            int totalItems
    ) {
        if (pageIndex < 0 || pageSize <= 0 || totalItems < 0) {
            throw new IllegalArgumentException(
                    "Invalid auction page information."
            );
        }

        this.listings = List.copyOf(listings);
        this.pageIndex = pageIndex;
        this.pageSize = pageSize;
        this.totalItems = totalItems;
    }

    public List<AuctionListing> getListings() {
        return listings;
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public int getPageSize() {
        return pageSize;
    }

    public int getTotalItems() {
        return totalItems;
    }

    public int getTotalPages() {
        return Math.max(
                1,
                (int) Math.ceil((double) totalItems / pageSize)
        );
    }

    public boolean hasNextPage() {
        return pageIndex + 1 < getTotalPages();
    }

    public boolean hasPreviousPage() {
        return pageIndex > 0;
    }
}
