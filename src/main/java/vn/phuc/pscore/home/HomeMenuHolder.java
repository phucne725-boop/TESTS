package vn.phuc.pscore.home;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.Objects;
import java.util.UUID;

public final class HomeMenuHolder implements InventoryHolder {

    private final UUID ownerId;
    private Inventory inventory;

    public HomeMenuHolder(UUID ownerId) {
        this.ownerId = Objects.requireNonNull(ownerId);
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = Objects.requireNonNull(inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
