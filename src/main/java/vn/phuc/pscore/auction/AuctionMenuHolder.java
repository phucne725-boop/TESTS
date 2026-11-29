package vn.phuc.pscore.auction;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class AuctionMenuHolder implements InventoryHolder {

    private final UUID playerUuid;
    private final AuctionMenuType menuType;

    private final Map<Integer, AuctionMenuAction> actions =
            new HashMap<>();

    private final Map<Integer, UUID> listingIds =
            new HashMap<>();

    private Inventory inventory;

    public AuctionMenuHolder(
            UUID playerUuid,
            AuctionMenuType menuType
    ) {
        this.playerUuid = playerUuid;
        this.menuType = menuType;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public AuctionMenuType getMenuType() {
        return menuType;
    }

    public void bindInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void setAction(int slot, AuctionMenuAction action) {
        actions.put(slot, action);
    }

    public Optional<AuctionMenuAction> getAction(int slot) {
        return Optional.ofNullable(actions.get(slot));
    }

    public void setListing(int slot, UUID listingId) {
        listingIds.put(slot, listingId);
        actions.put(slot, AuctionMenuAction.LISTING);
    }

    public Optional<UUID> getListingId(int slot) {
        return Optional.ofNullable(listingIds.get(slot));
    }
}
