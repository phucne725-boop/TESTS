package vn.phuc.pscore.sell.menu;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SellMenuSession {

    private final UUID playerId;
    private SellMenuType type = SellMenuType.DEPOSIT;

    private final List<ItemStack> pendingItems =
            new ArrayList<>();

    private boolean transitioning;

    public SellMenuSession(UUID playerId) {
        this.playerId = playerId;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public SellMenuType getType() {
        return type;
    }

    public void setType(SellMenuType value) {
        type = value;
    }

    public List<ItemStack> getPendingItems() {
        return pendingItems.stream()
                .map(ItemStack::clone)
                .toList();
    }

    public void setPendingItems(List<ItemStack> items) {
        pendingItems.clear();

        if (items != null) {
            for (ItemStack item : items) {
                if (item != null
                        && !item.getType().isAir()
                        && item.getAmount() > 0) {
                    pendingItems.add(item.clone());
                }
            }
        }
    }

    public List<ItemStack> takePendingItems() {
        List<ItemStack> copy = getPendingItems();
        pendingItems.clear();
        return copy;
    }

    public boolean hasPendingItems() {
        return !pendingItems.isEmpty();
    }

    public boolean isTransitioning() {
        return transitioning;
    }

    public void setTransitioning(boolean value) {
        transitioning = value;
    }
}
