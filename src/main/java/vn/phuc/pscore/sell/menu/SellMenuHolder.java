package vn.phuc.pscore.sell.menu;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class SellMenuHolder implements InventoryHolder {

    private final UUID playerId;
    private final SellMenuType type;

    private final Map<Integer, SellMenuAction> actions =
            new HashMap<>();

    private Inventory inventory;

    public SellMenuHolder(
            UUID playerId,
            SellMenuType type
    ) {
        this.playerId = playerId;
        this.type = type;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public SellMenuType getType() {
        return type;
    }

    public void bind(Inventory value) {
        inventory = value;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void setAction(int slot, SellMenuAction action) {
        actions.put(slot, action);
    }

    public Optional<SellMenuAction> getAction(int slot) {
        return Optional.ofNullable(actions.get(slot));
    }
}
