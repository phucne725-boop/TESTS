package vn.phuc.pscore.auction.order;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class OrderMenuHolder implements InventoryHolder {

    public enum Action {
        PREVIOUS_PAGE,
        NEXT_PAGE,
        CHANGE_CATEGORY,
        CHANGE_SORT,
        SEARCH,
        CREATE_ORDER,
        OPEN_MANAGEMENT,
        BACK_TO_BOARD,
        CLOSE,
        ORDER_ENTRY,
        SELECT_MATERIAL,
        SEARCH_MATERIAL,
        CONFIRM_CREATE,
        CANCEL_CREATE,
        OPEN_RECEIVE_WAREHOUSE,
        DELIVER_ALL,
        DELIVER_AMOUNT,
        CLAIM_ALL,
        CLAIM_AMOUNT,
        CLAIM_DELIVERY,
        CLOSE_ORDER,
        BACK_TO_ORDER_DETAIL
    }

    private final UUID playerUuid;
    private final OrderMenuSession.View view;
    private final Map<Integer, Action> actions = new HashMap<>();
    private final Map<Integer, UUID> orderIds = new HashMap<>();
    private final Map<Integer, UUID> deliveryIds = new HashMap<>();
    private final Map<Integer, String> materialKeys = new HashMap<>();
    private Inventory inventory;

    public OrderMenuHolder(UUID playerUuid, OrderMenuSession.View view) {
        this.playerUuid = playerUuid;
        this.view = view;
    }

    public UUID getPlayerUuid() { return playerUuid; }
    public OrderMenuSession.View getView() { return view; }
    public void bindInventory(Inventory inventory) { this.inventory = inventory; }

    @Override
    public Inventory getInventory() { return inventory; }

    public void setAction(int slot, Action action) { actions.put(slot, action); }
    public Optional<Action> getAction(int slot) { return Optional.ofNullable(actions.get(slot)); }

    public void setOrder(int slot, UUID orderId) {
        orderIds.put(slot, orderId);
        actions.put(slot, Action.ORDER_ENTRY);
    }

    public Optional<UUID> getOrderId(int slot) { return Optional.ofNullable(orderIds.get(slot)); }

    public void setDelivery(int slot, UUID deliveryId) {
        deliveryIds.put(slot, deliveryId);
        actions.put(slot, Action.CLAIM_DELIVERY);
    }

    public Optional<UUID> getDeliveryId(int slot) { return Optional.ofNullable(deliveryIds.get(slot)); }

    public void setMaterial(int slot, String materialKey) {
        materialKeys.put(slot, materialKey);
        actions.put(slot, Action.SELECT_MATERIAL);
    }

    public Optional<String> getMaterialKey(int slot) { return Optional.ofNullable(materialKeys.get(slot)); }
}
