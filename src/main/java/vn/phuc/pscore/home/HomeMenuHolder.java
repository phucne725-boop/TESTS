package vn.phuc.pscore.home;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class HomeMenuHolder implements InventoryHolder {

    private final UUID ownerId;
    private final Map<Integer, String> homeKeysBySlot;
    private final String deleteKey;

    private Inventory inventory;

    public HomeMenuHolder(
            UUID ownerId,
            Map<Integer, String> homeKeysBySlot
    ) {
        this(ownerId, homeKeysBySlot, null);
    }

    public HomeMenuHolder(
            UUID ownerId,
            String deleteKey
    ) {
        this(
                ownerId,
                Map.of(),
                Objects.requireNonNull(deleteKey)
        );
    }

    private HomeMenuHolder(
            UUID ownerId,
            Map<Integer, String> homeKeysBySlot,
            String deleteKey
    ) {
        this.ownerId = Objects.requireNonNull(ownerId);
        this.homeKeysBySlot = new HashMap<>(homeKeysBySlot);
        this.deleteKey = deleteKey;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getHomeKey(int slot) {
        return homeKeysBySlot.get(slot);
    }

    public void setHomeKey(int slot, String homeKey) {
        if (deleteKey != null) {
            throw new IllegalStateException(
                    "Delete confirmation holders cannot store home slots."
            );
        }

        homeKeysBySlot.put(
                slot,
                Objects.requireNonNull(homeKey)
        );
    }

    public boolean isDeleteConfirmation() {
        return deleteKey != null;
    }

    public String getDeleteKey() {
        return deleteKey;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = Objects.requireNonNull(inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
