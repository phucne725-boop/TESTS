package vn.phuc.pscore.auction;

import vn.phuc.pscore.economy.Money;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class AuctionListingService {

    public static final int NORMAL_LISTING_LIMIT = 20;
    public static final int ROLE_LISTING_LIMIT = 25;

    private final AuctionListingRepository repository;

    public AuctionListingService(AuctionListingRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public AuctionListing createListing(
            UUID sellerUuid,
            AuctionItemData itemData,
            Money price,
            int activeLimit
    ) {
        Objects.requireNonNull(sellerUuid);
        Objects.requireNonNull(itemData);
        Objects.requireNonNull(price);

        if (activeLimit <= 0) {
            throw new IllegalArgumentException(
                    "Active listing limit must be positive."
            );
        }

        if (price.isZero()) {
            throw new IllegalArgumentException(
                    "Listing price must be positive."
            );
        }

        if (repository.countActiveBySeller(sellerUuid) >= activeLimit) {
            throw new IllegalStateException(
                    "Auction listing limit reached."
            );
        }

        long now = System.currentTimeMillis();

        AuctionListing listing = new AuctionListing(
                UUID.randomUUID(),
                sellerUuid,
                itemData,
                itemData.getAmount(),
                price,
                AuctionListingStatus.ACTIVE,
                now,
                now
        );

        repository.save(listing);
        return listing;
    }

    public AuctionListing createNormalListing(
            UUID sellerUuid,
            AuctionItemData itemData,
            Money price
    ) {
        return createListing(
                sellerUuid,
                itemData,
                price,
                NORMAL_LISTING_LIMIT
        );
    }

    public AuctionListing createRoleListing(
            UUID sellerUuid,
            AuctionItemData itemData,
            Money price
    ) {
        return createListing(
                sellerUuid,
                itemData,
                price,
                ROLE_LISTING_LIMIT
        );
    }

    public Optional<AuctionListing> findListing(UUID listingId) {
        return repository.findById(
                Objects.requireNonNull(listingId)
        );
    }

    public AuctionListingPage getActivePage(
            AuctionListingFilter filter,
            AuctionSortOrder sortOrder,
            AuctionListingSearch search,
            int pageIndex,
            int pageSize
    ) {
        Objects.requireNonNull(filter);
        Objects.requireNonNull(sortOrder);
        Objects.requireNonNull(search);

        if (pageIndex < 0 || pageSize <= 0) {
            throw new IllegalArgumentException(
                    "Invalid page information."
            );
        }

        List<AuctionListing> matching = new ArrayList<>();

        for (AuctionListing listing : repository.findActiveListings()) {
            if (!filter.matches(listing.getItemData())) {
                continue;
            }

            if (!search.matches(listing.getItemData())) {
                continue;
            }

            matching.add(listing);
        }

        matching.sort(sortOrder.comparator());

        int total = matching.size();
        int start = Math.min(total, pageIndex * pageSize);
        int end = Math.min(total, start + pageSize);

        return new AuctionListingPage(
                matching.subList(start, end),
                pageIndex,
                pageSize,
                total
        );
    }

    public List<AuctionListing> getActiveListingsBySeller(
            UUID sellerUuid
    ) {
        Objects.requireNonNull(sellerUuid);
        return repository.findActiveListingsBySeller(sellerUuid);
    }

    public boolean markSold(UUID listingId) {
        return changeStatus(
                listingId,
                AuctionListingStatus.SOLD
        );
    }

    public boolean cancel(UUID listingId) {
        return changeStatus(
                listingId,
                AuctionListingStatus.CANCELLED
        );
    }

    public boolean expire(UUID listingId) {
        return changeStatus(
                listingId,
                AuctionListingStatus.EXPIRED
        );
    }

    public int countActive(UUID sellerUuid) {
        return repository.countActiveBySeller(
                Objects.requireNonNull(sellerUuid)
        );
    }

    private boolean changeStatus(
            UUID listingId,
            AuctionListingStatus newStatus
    ) {
        return repository.updateStatus(
                Objects.requireNonNull(listingId),
                AuctionListingStatus.ACTIVE,
                newStatus,
                System.currentTimeMillis()
        );
    }
}
