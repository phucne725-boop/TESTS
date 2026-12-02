package vn.phuc.pscore.auction.escrow;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuctionEscrowRepository {

    void create(AuctionEscrowRecord record);

    Optional<AuctionEscrowRecord> findById(UUID escrowId);

    Optional<AuctionEscrowRecord> findByTransactionId(
            UUID transactionId
    );

    List<AuctionEscrowRecord> findByOwner(
            UUID ownerUuid,
            AuctionEscrowState state
    );

    boolean transition(
            UUID escrowId,
            AuctionEscrowState expectedState,
            AuctionEscrowState nextState,
            long updatedAt
    );
}
