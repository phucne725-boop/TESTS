package vn.phuc.pscore.auction.purchase;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class AuctionPurchaseHistoryService {

    private final AuctionPurchaseHistoryRepository repository;

    public AuctionPurchaseHistoryService(
            AuctionPurchaseHistoryRepository repository
    ) {
        this.repository = Objects.requireNonNull(
                repository, "repository");
    }

    public List<AuctionPurchaseRecord> getPage(
            UUID playerId,
            int page,
            int pageSize
    ) {
        Objects.requireNonNull(playerId, "playerId");

        if (page < 0) {
            throw new IllegalArgumentException(
                    "Page cannot be negative"
            );
        }

        if (pageSize < 1 || pageSize > 100) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and 100"
            );
        }

        int offset = Math.multiplyExact(page, pageSize);

        return repository.findByPlayer(
                playerId,
                pageSize,
                offset
        );
    }

    public List<AuctionPurchaseRecord> getRecent(
            UUID playerId,
            int limit
    ) {
        Objects.requireNonNull(playerId, "playerId");

        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException(
                    "Limit must be between 1 and 100"
            );
        }

        return repository.findByPlayer(
                playerId,
                limit,
                0
        );
    }
}
