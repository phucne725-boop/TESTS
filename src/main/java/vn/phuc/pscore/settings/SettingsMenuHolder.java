package vn.phuc.pscore.settings;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SettingsMenuHolder implements InventoryHolder {

    public enum Screen {
        MAIN,
        SPAWN_EGGS
    }

    private final UUID playerId;
    private final Screen screen;
    private final Map<Integer, Material> eggSlots = new HashMap<>();

    private int page;
    private Inventory inventory;

    public SettingsMenuHolder(UUID playerId, Screen screen) {
        this.playerId = playerId;
        this.screen = screen;
    }

    public UUID playerId() {
        return playerId;
    }

    public Screen screen() {
        return screen;
    }

    public int page() {
        return page;
    }

    public void page(int page) {
        this.page = Math.max(0, page);
    }

    public void bind(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void eggSlot(int slot, Material material) {
        eggSlots.put(slot, material);
    }

    public Material eggAt(int slot) {
        return eggSlots.get(slot);
    }
}
