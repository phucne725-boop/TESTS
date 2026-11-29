package vn.phuc.pscore.auction.purchase;

import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.UUID;

/**
 * Adapter kết nối giao dịch mua AH với listing, economy và inventory.
 *
 * Quy ước:
 * - true: thao tác đã hoàn tất.
 * - false: thao tác chắc chắn không tạo ra thay đổi.
 * - exception: kết quả không xác định; service sẽ đưa giao dịch
 *   vào NEEDS_REVIEW và không tự ý hoàn tác thao tác chưa rõ kết quả.
 *
 * Các thao tác có transactionId phải được triển khai idempotent.
 */
public interface AuctionPurchaseGateway {

    ListingSnapshot getListing(UUID listingId);

    boolean reserveListing(
            UUID listingId,
            UUID buyerId,
            UUID transactionId
    );

    boolean releaseListing(
            UUID listingId,
            UUID transactionId
    );

    boolean debitBuyer(
            UUID buyerId,
            long amount,
            UUID transactionId
    );

    boolean refundBuyer(
            UUID buyerId,
            long amount,
            UUID transactionId
    );

    /**
     * Phải giao toàn bộ ItemStack hoặc không giao gì.
     */
    boolean deliverItem(
            UUID buyerId,
            ItemStack item,
            UUID transactionId
    );

    /**
     * Phải thu hồi toàn bộ ItemStack hoặc không thu hồi gì.
     */
    boolean reclaimDeliveredItem(
            UUID buyerId,
            ItemStack item,
            UUID transactionId
    );

    boolean creditSeller(
            UUID sellerId,
            long amount,
            UUID transactionId
    );

    boolean withdrawSeller(
            UUID sellerId,
            long amount,
            UUID transactionId
    );

    boolean markListingSold(
            UUID listingId,
            UUID transactionId
    );

    record ListingSnapshot(
            UUID listingId,
            UUID sellerId,
            ItemStack item,
            long price
    ) {
        public ListingSnapshot {
            Objects.requireNonNull(listingId, "listingId");
            Objects.requireNonNull(sellerId, "sellerId");
            Objects.requireNonNull(item, "item");

            if (item.getType().isAir() || item.getAmount() <= 0) {
                throw new IllegalArgumentException(
                        "Invalid listing item"
                );
            }

            if (price <= 0) {
                throw new IllegalArgumentException(
                        "Invalid listing price"
                );
            }

            item = item.clone();
        }

        @Override
        public ItemStack item() {
            return item.clone();
        }
    }
}
