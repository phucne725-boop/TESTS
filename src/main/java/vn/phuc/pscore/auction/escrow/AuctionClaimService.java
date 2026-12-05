package vn.phuc.pscore.auction.escrow;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import vn.phuc.pscore.auction.AuctionListing;
import vn.phuc.pscore.auction.AuctionListingRepository;
import vn.phuc.pscore.auction.AuctionListingStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class AuctionClaimService {

    private final AuctionListingRepository listings;
    private final AuctionEscrowRepository escrows;

    public AuctionClaimService(
            AuctionListingRepository listings,
            AuctionEscrowRepository escrows
    ) {
        this.listings = Objects.requireNonNull(listings, "listings");
        this.escrows = Objects.requireNonNull(escrows, "escrows");
    }

    public List<AuctionListing> getClaimableListings(UUID ownerUuid) {
        Objects.requireNonNull(ownerUuid, "ownerUuid");
        List<AuctionListing> result = new ArrayList<>();

        for (AuctionEscrowRecord escrow : escrows.findByOwner(
                ownerUuid,
                AuctionEscrowState.CLAIMABLE
        )) {
            AuctionListing listing = listings.findById(
                    escrow.getTransactionId()
            ).orElse(null);

            if (listing == null
                    || !ownerUuid.equals(listing.getSellerUuid())
                    || !isClosed(listing.getStatus())) {
                continue;
            }

            if (!java.util.Arrays.equals(
                    escrow.getItemData(),
                    listing.getItemData().getSerializedItem()
            )) {
                continue;
            }

            result.add(listing);
        }

        return List.copyOf(result);
    }

    public boolean claim(Player player, UUID listingId) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(listingId, "listingId");

        if (!player.isOnline()) {
            return false;
        }

        UUID ownerUuid = player.getUniqueId();
        AuctionListing listing = listings.findById(listingId).orElse(null);
        if (listing == null
                || !ownerUuid.equals(listing.getSellerUuid())
                || !isClosed(listing.getStatus())) {
            return false;
        }

        AuctionEscrowRecord escrow = escrows.findByTransactionId(listingId)
                .filter(record -> ownerUuid.equals(record.getOwnerUuid()))
                .filter(record -> record.getState() == AuctionEscrowState.CLAIMABLE)
                .orElse(null);

        if (escrow == null
                || !java.util.Arrays.equals(
                        escrow.getItemData(),
                        listing.getItemData().getSerializedItem()
                )) {
            return false;
        }

        ItemStack item = listing.getItemData().toItemStack();
        PlayerInventory inventory = player.getInventory();

        if (!canFit(inventory, item)) {
            return false;
        }

        if (!escrows.transition(
                escrow.getEscrowId(),
                AuctionEscrowState.CLAIMABLE,
                AuctionEscrowState.RELEASED,
                System.currentTimeMillis()
        )) {
            return false;
        }

        var leftovers = inventory.addItem(item);
        if (!leftovers.isEmpty()) {
            leftovers.values().forEach(leftover ->
                    player.getWorld().dropItemNaturally(
                            player.getLocation(),
                            leftover
                    )
            );
        }

        return true;
    }

    private static boolean isClosed(AuctionListingStatus status) {
        return status == AuctionListingStatus.CANCELLED
                || status == AuctionListingStatus.EXPIRED;
    }

    private static boolean canFit(
            PlayerInventory inventory,
            ItemStack incoming
    ) {
        ItemStack[] simulated = inventory.getStorageContents();

        for (int slot = 0; slot < simulated.length; slot++) {
            if (simulated[slot] != null) {
                simulated[slot] = simulated[slot].clone();
            }
        }

        int remaining = incoming.getAmount();
        int maxStack = Math.min(
                incoming.getMaxStackSize(),
                inventory.getMaxStackSize()
        );

        for (ItemStack existing : simulated) {
            if (existing == null || existing.getType().isAir()
                    || !existing.isSimilar(incoming)) {
                continue;
            }

            int limit = Math.min(existing.getMaxStackSize(), maxStack);
            int available = Math.max(0, limit - existing.getAmount());
            int moved = Math.min(remaining, available);
            existing.setAmount(existing.getAmount() + moved);
            remaining -= moved;

            if (remaining <= 0) {
                return true;
            }
        }

        for (int slot = 0; slot < simulated.length; slot++) {
            ItemStack existing = simulated[slot];
            if (existing != null && !existing.getType().isAir()) {
                continue;
            }

            int moved = Math.min(remaining, maxStack);
            simulated[slot] = incoming.clone();
            simulated[slot].setAmount(moved);
            remaining -= moved;

            if (remaining <= 0) {
                return true;
            }
        }

        return remaining <= 0;
    }
                        }
