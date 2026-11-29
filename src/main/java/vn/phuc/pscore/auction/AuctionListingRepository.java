package vn.phuc.pscore.auction;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuctionListingRepository {

    void save(AuctionListing listing);

    Optional<AuctionListing> findById(UUID listingId);

    List<AuctionListing> findActiveListings();

    int countActiveBySeller(UUID sellerUuid);

    boolean updateStatus(
            UUID listingId,
            AuctionListingStatus expectedStatus,
            AuctionListingStatus newStatus,
            long updatedAt
    );
}
