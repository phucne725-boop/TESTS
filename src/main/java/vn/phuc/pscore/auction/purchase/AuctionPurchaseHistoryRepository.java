package vn.phuc.pscore.auction.purchase;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuctionPurchaseHistoryRepository {

    void initialize();

    boolean insertIfAbsent(AuctionPurchaseRecord record);

    boolean update(AuctionPurchaseRecord record);

    Optional<AuctionPurchaseRecord> findByRequestId(UUID requestId);

    List<AuctionPurchaseRecord> findByPlayer(
            UUID playerId,
            int limit,
            int offset
    );
}
