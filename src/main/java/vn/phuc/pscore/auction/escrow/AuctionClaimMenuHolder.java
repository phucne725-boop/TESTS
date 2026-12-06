package vn.phuc.pscore.auction.escrow;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class AuctionClaimMenuHolder implements InventoryHolder {

    private final UUID playerUuid;
    private final int pageIndex;

    private final Map<Integer, UUID> listingIds = new HashMap<>();

    private Inventory inventory;

    public AuctionClaimMenuHolder(
            UUID playerUuid,
            int pageIndex
    ) {
        if (playerUuid == null) {
            throw new IllegalArgumentException(
                    "Player UUID is required."
            );
        }

        if (pageIndex < 0) {
            throw new IllegalArgumentException(
                    "Page index cannot be negative."
            );
        }

        this.playerUuid = playerUuid;
        this.pageIndex = pageIndex;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public void bindInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void setListing(int slot, UUID listingId) {
        if (listingId == null) {
            throw new IllegalArgumentException(
                    "Listing ID is required."
            );
        }

        listingIds.put(slot, listingId);
    }

    public Optional<UUID> getListingId(int slot) {
        return Optional.ofNullable(listingIds.get(slot));
    }
}
