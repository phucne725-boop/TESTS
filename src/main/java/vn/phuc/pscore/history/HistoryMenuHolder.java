package vn.phuc.pscore.history;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class HistoryMenuHolder implements InventoryHolder {

    public enum Action {
        PREVIOUS,
        ALL,
        AH,
        ORDER,
        DIE,
        KILL,
        SELL,
        SHOP,
        NEXT,
        CLOSE
    }

    private final UUID playerId;
    private final HistoryCategory category;
    private final int page;
    private final Map<Integer, Action> actions = new HashMap<>();

    private Inventory inventory;

    public HistoryMenuHolder(
            UUID playerId,
            HistoryCategory category,
            int page
    ) {
        this.playerId = Objects.requireNonNull(playerId);
        this.category = category;

        if (page < 0) {
            throw new IllegalArgumentException(
                    "History page cannot be negative."
            );
        }

        this.page = page;
    }

    public UUID playerId() {
        return playerId;
    }

    public HistoryCategory category() {
        return category;
    }

    public int page() {
        return page;
    }

    public void bind(Inventory inventory) {
        this.inventory = Objects.requireNonNull(inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void action(int slot, Action action) {
        if (slot < 0 || slot >= 54) {
            throw new IllegalArgumentException(
                    "Invalid history menu slot."
            );
        }

        actions.put(slot, Objects.requireNonNull(action));
    }

    public Action action(int slot) {
        return actions.get(slot);
    }
}
