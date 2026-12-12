package vn.phuc.pscore.shop.menu;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ShopMenuHolder implements InventoryHolder {

    public enum Screen {
        CATEGORIES,
        PRODUCTS,
        DETAIL,
        CONFIRM,
        COMING_SOON
    }

    public enum Action {
        CATEGORY,
        PRODUCT,
        BACK,
        PREVIOUS,
        NEXT,
        MINUS_64,
        MINUS_10,
        MINUS_1,
        PLUS_1,
        PLUS_10,
        PLUS_64,
        SIGN,
        CONFIRM,
        CANCEL,
        HISTORY
    }

    private final UUID playerId;
    private final Screen screen;
    private final Map<Integer, Action> actions = new HashMap<>();

    private String category;
    private String material;
    private int page;
    private int amount = 1;
    private Inventory inventory;

    public ShopMenuHolder(UUID playerId, Screen screen) {
        this.playerId = playerId;
        this.screen = screen;
    }

    public UUID playerId() {
        return playerId;
    }

    public Screen screen() {
        return screen;
    }

    public void bind(Inventory value) {
        inventory = value;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void action(int slot, Action action) {
        actions.put(slot, action);
    }

    public Action action(int slot) {
        return actions.get(slot);
    }

    public String category() {
        return category;
    }

    public void category(String value) {
        category = value;
    }

    public String material() {
        return material;
    }

    public void material(String value) {
        material = value;
    }

    public int page() {
        return page;
    }

    public void page(int value) {
        page = Math.max(0, value);
    }

    public int amount() {
        return amount;
    }

    public void amount(int value) {
        amount = Math.max(1, Math.min(2304, value));
    }
}
