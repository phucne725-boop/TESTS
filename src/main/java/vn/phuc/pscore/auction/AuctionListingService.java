package vn.phuc.pscore.auction;

import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.role.RoleLimitService;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class AuctionListingService {

    public static final int NORMAL_LISTING_LIMIT = 20;
    public static final int ROLE_LISTING_LIMIT = 25;

    private final AuctionListingRepository repository;
    private final RoleLimitService roleLimits;

    public AuctionListingService(AuctionListingRepository repository) {
        this(repository, null);
    }

    public AuctionListingService(
            AuctionListingRepository repository,
            RoleLimitService roleLimits
    ) {
        this.repository = Objects.requireNonNull(
                repository,
                "repository"
        );
        this.roleLimits = roleLimits;
    }

    public int getListingLimit(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        return roleLimits == null
                ? NORMAL_LISTING_LIMIT
                : roleLimits.getAuctionListingLimit(playerId);
    }

    public AuctionListing createListing(
            UUID sellerUuid,
            AuctionItemData itemData,
            Money price
    ) {
        return createListing(
                sellerUuid,
                itemData,
                price,
                getListingLimit(sellerUuid)
        );
    }

    private AuctionListing createListing(
            UUID sellerUuid,
            AuctionItemData itemData,
            Money price,
            int activeLimit
    ) {
        Objects.requireNonNull(sellerUuid, "sellerUuid");
        Objects.requireNonNull(itemData, "itemData");
        Objects.requireNonNull(price, "price");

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
                getListingLimit(sellerUuid)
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
                getListingLimit(sellerUuid)
        );
    }

    public Optional<AuctionListing> findListing(UUID listingId) {
        return repository.findById(
                Objects.requireNonNull(listingId, "listingId")
        );
    }

    public AuctionListingPage getActivePage(
            AuctionListingFilter filter,
            AuctionSortOrder sortOrder,
            AuctionListingSearch search,
            int pageIndex,
            int pageSize
    ) {
        Objects.requireNonNull(filter, "filter");
        Objects.requireNonNull(sortOrder, "sortOrder");
        Objects.requireNonNull(search, "search");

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
        long requestedStart = (long) pageIndex * pageSize;
        int start = (int) Math.min(total, requestedStart);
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
        return repository.findActiveListingsBySeller(
                Objects.requireNonNull(sellerUuid, "sellerUuid")
        );
    }

    public List<AuctionListing> getAllActiveListings() {
        return repository.findActiveListings();
    }

    public boolean markSold(UUID listingId) {
        long now = System.currentTimeMillis();

        return repository.updateStatus(
                listingId,
                AuctionListingStatus.ACTIVE,
                AuctionListingStatus.SOLD,
                now
        ) || repository.updateStatus(
                listingId,
                AuctionListingStatus.RESERVED,
                AuctionListingStatus.SOLD,
                now
        );
    }

    public boolean cancel(UUID listingId) {
        return changeStatus(
                listingId,
                AuctionListingStatus.ACTIVE,
                AuctionListingStatus.CANCELLED
        );
    }

    public boolean expire(UUID listingId) {
        return changeStatus(
                listingId,
                AuctionListingStatus.ACTIVE,
                AuctionListingStatus.EXPIRED
        );
    }

    public int countActive(UUID sellerUuid) {
        return repository.countActiveBySeller(
                Objects.requireNonNull(sellerUuid, "sellerUuid")
        );
    }

    private boolean changeStatus(
            UUID listingId,
            AuctionListingStatus expectedStatus,
            AuctionListingStatus newStatus
    ) {
        return repository.updateStatus(
                Objects.requireNonNull(listingId, "listingId"),
                expectedStatus,
                newStatus,
                System.currentTimeMillis()
        );
    }
            }
