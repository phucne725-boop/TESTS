
package vn.phuc.pscore.auction.purchase;

import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.UUID;

/**
 * Adapter between AH purchase flow, listing storage, economy and inventory.
 * All methods that can be replayed during recovery must be idempotent for
 * the supplied transactionId.
 */
public interface AuctionPurchaseGateway {

    ListingSnapshot getListing(UUID listingId);

    boolean reserveListing(
            UUID listingId,
            UUID buyerId,
            UUID transactionId
    );

    boolean releaseListing(UUID listingId, UUID transactionId);

    boolean debitBuyer(UUID buyerId, long amount, UUID transactionId);

    boolean refundBuyer(UUID buyerId, long amount, UUID transactionId);

    /** Must deliver the full stack or leave the inventory unchanged. */
    boolean deliverItem(
            UUID buyerId,
            ItemStack item,
            UUID transactionId
    );

    /**
     * Removes only this transaction's delivered amount, preserving
     * pre-existing items in merged stacks.
     */
    boolean reclaimDeliveredItem(
            UUID buyerId,
            ItemStack item,
            UUID transactionId
    );

    boolean creditSeller(UUID sellerId, long amount, UUID transactionId);

    boolean withdrawSeller(UUID sellerId, long amount, UUID transactionId);

    boolean markListingSold(UUID listingId, UUID transactionId);

    /** Removes the hidden delivery token after SUCCESS has been persisted. */
    default void finalizeDelivery(UUID buyerId, UUID transactionId) {
        // Optional for non-Bukkit implementations.
    }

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
                throw new IllegalArgumentException("Invalid listing item");
            }
            if (price <= 0) {
                throw new IllegalArgumentException("Invalid listing price");
            }
            item = item.clone();
        }

        @Override
        public ItemStack item() {
            return item.clone();
        }
    }
}
