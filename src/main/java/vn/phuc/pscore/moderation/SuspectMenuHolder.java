package vn.phuc.pscore.moderation;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SuspectMenuHolder implements InventoryHolder {

    public enum Screen {
        LIST,
        DETAIL
    }

    public enum Action {
        OPEN,
        PREVIOUS,
        NEXT,
        REFRESH,
        TELEPORT,
        DISMISS,
        BACK,
        CLOSE
    }

    private final UUID viewerId;
    private final Screen screen;
    private final int page;

    private final Map<Integer, Action> actions = new HashMap<>();
    private final Map<Integer, UUID> suspectSlots = new HashMap<>();

    private UUID targetId;
    private Inventory inventory;

    public SuspectMenuHolder(
            UUID viewerId,
            Screen screen,
            int page
    ) {
        this.viewerId = viewerId;
        this.screen = screen;
        this.page = Math.max(0, page);
    }

    public UUID viewerId() {
        return viewerId;
    }

    public Screen screen() {
        return screen;
    }

    public int page() {
        return page;
    }

    public UUID targetId() {
        return targetId;
    }

    public void targetId(UUID targetId) {
        this.targetId = targetId;
    }

    public void action(int slot, Action action) {
        actions.put(slot, action);
    }

    public Action action(int slot) {
        return actions.get(slot);
    }

    public void suspect(int slot, UUID playerId) {
        suspectSlots.put(slot, playerId);
    }

    public UUID suspect(int slot) {
        return suspectSlots.get(slot);
    }

    public void bind(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
