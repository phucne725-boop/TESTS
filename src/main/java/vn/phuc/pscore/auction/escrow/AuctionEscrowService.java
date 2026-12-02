package vn.phuc.pscore.auction.escrow;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class AuctionEscrowService {

    private final AuctionEscrowRepository repository;

    public AuctionEscrowService(AuctionEscrowRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    /**
     * Lưu vật phẩm vào Escrow.
     *
     * itemData phải là dữ liệu đã serialize của vật phẩm.
     * Hàm này chỉ lưu dữ liệu; không tự xóa vật phẩm khỏi inventory.
     */
    public AuctionEscrowRecord hold(
            UUID ownerUuid,
            byte[] itemData,
            UUID transactionId
    ) {
        Objects.requireNonNull(ownerUuid, "ownerUuid");
        Objects.requireNonNull(transactionId, "transactionId");

        if (itemData == null || itemData.length == 0) {
            throw new IllegalArgumentException(
                    "Dữ liệu vật phẩm không hợp lệ."
            );
        }

        long now = System.currentTimeMillis();

        AuctionEscrowRecord record = new AuctionEscrowRecord(
                UUID.randomUUID(),
                transactionId,
                ownerUuid,
                itemData,
                AuctionEscrowState.HELD,
                now,
                now
        );

        repository.create(record);
        return record;
    }

    public Optional<AuctionEscrowRecord> find(UUID escrowId) {
        Objects.requireNonNull(escrowId, "escrowId");
        return repository.findById(escrowId);
    }

    public Optional<AuctionEscrowRecord> findByTransaction(
            UUID transactionId
    ) {
        Objects.requireNonNull(transactionId, "transactionId");
        return repository.findByTransactionId(transactionId);
    }

    public List<AuctionEscrowRecord> getClaimable(UUID ownerUuid) {
        Objects.requireNonNull(ownerUuid, "ownerUuid");

        return repository.findByOwner(
                ownerUuid,
                AuctionEscrowState.CLAIMABLE
        );
    }

    /**
     * Đánh dấu vật phẩm có thể được chủ sở hữu nhận lại.
     * Chỉ chuyển được từ HELD sang CLAIMABLE.
     */
    public boolean makeClaimable(UUID escrowId) {
        return transition(
                escrowId,
                AuctionEscrowState.HELD,
                AuctionEscrowState.CLAIMABLE
        );
    }

    /**
     * Đánh dấu vật phẩm đã được bàn giao khỏi Escrow.
     * Chỉ gọi sau khi quy trình giao vật phẩm đã xác nhận thành công.
     */
    public boolean markReleased(UUID escrowId) {
        return transition(
                escrowId,
                AuctionEscrowState.CLAIMABLE,
                AuctionEscrowState.RELEASED
        );
    }

    /**
     * Đánh dấu vật phẩm đã được tiêu thụ bởi giao dịch mua.
     * Chỉ chuyển được từ HELD sang CONSUMED.
     */
    public boolean markConsumed(UUID escrowId) {
        return transition(
                escrowId,
                AuctionEscrowState.HELD,
                AuctionEscrowState.CONSUMED
        );
    }

    private boolean transition(
            UUID escrowId,
            AuctionEscrowState expected,
            AuctionEscrowState next
    ) {
        Objects.requireNonNull(escrowId, "escrowId");

        return repository.transition(
                escrowId,
                expected,
                next,
                System.currentTimeMillis()
        );
    }
}
