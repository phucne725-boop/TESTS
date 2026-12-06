package vn.phuc.pscore.auction;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.Objects;
import java.util.UUID;

/** Identifies the six-slot Auction House sell inventory and its owner. */
public final class AuctionSellMenuHolder implements InventoryHolder {

    private final UUID playerUuid;
    private Inventory inventory;
    private boolean itemsReturned;

    public AuctionSellMenuHolder(UUID playerUuid) {
        this.playerUuid = Objects.requireNonNull(
                playerUuid,
                "playerUuid"
        );
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public void bindInventory(Inventory inventory) {
        this.inventory = Objects.requireNonNull(
                inventory,
                "inventory"
        );
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public boolean isItemSlot(int slot) {
        return AuctionMenuSettings.SELL_ITEM_SLOTS.contains(slot);
    }

    /** Prevents close, quit and shutdown handlers from returning items twice. */
    public boolean markItemsReturned() {
        if (itemsReturned) {
            return false;
        }

        itemsReturned = true;
        return true;
    }
}
