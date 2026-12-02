package vn.phuc.pscore.auction.escrow;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

public final class AuctionEscrowRecord {

    private final UUID escrowId;
    private final UUID transactionId;
    private final UUID ownerUuid;
    private final byte[] itemData;
    private final AuctionEscrowState state;
    private final long createdAt;
    private final long updatedAt;

    public AuctionEscrowRecord(
            UUID escrowId,
            UUID transactionId,
            UUID ownerUuid,
            byte[] itemData,
            AuctionEscrowState state,
            long createdAt,
            long updatedAt
    ) {
        this.escrowId = Objects.requireNonNull(escrowId);
        this.transactionId = Objects.requireNonNull(transactionId);
        this.ownerUuid = Objects.requireNonNull(ownerUuid);
        this.state = Objects.requireNonNull(state);

        if (itemData == null || itemData.length == 0) {
            throw new IllegalArgumentException("Escrow item data is required.");
        }
        if (createdAt < 0 || updatedAt < 0) {
            throw new IllegalArgumentException("Invalid escrow timestamp.");
        }

        this.itemData = Arrays.copyOf(itemData, itemData.length);
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public AuctionEscrowRecord withState(
            AuctionEscrowState next,
            long timestamp
    ) {
        if (!state.canTransitionTo(next)) {
            throw new IllegalStateException(
                    "Invalid escrow transition: " + state + " -> " + next
            );
        }

        return new AuctionEscrowRecord(
                escrowId,
                transactionId,
                ownerUuid,
                itemData,
                next,
                createdAt,
                timestamp
        );
    }

    public UUID getEscrowId() {
        return escrowId;
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public byte[] getItemData() {
        return Arrays.copyOf(itemData, itemData.length);
    }

    public AuctionEscrowState getState() {
        return state;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public boolean hasSameContents(AuctionEscrowRecord other) {
        return other != null
                && escrowId.equals(other.escrowId)
                && transactionId.equals(other.transactionId)
                && ownerUuid.equals(other.ownerUuid)
                && Arrays.equals(itemData, other.itemData);
    }
}
