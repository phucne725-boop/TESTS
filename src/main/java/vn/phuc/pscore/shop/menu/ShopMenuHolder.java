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
        CONFIRM
    }

    public enum Action {
        CATEGORY,
        PRODUCT,
        BACK,
        NEXT,
        PREVIOUS,
        MINUS_64,
        MINUS_10,
        MINUS_1,
        PLUS_1,
        PLUS_10,
        PLUS_64,
        SIGN,
        MAX,
        CONFIRM,
        CANCEL,
        HISTORY,
        CLOSE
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

    public void bind(Inventory inventory) {
        this.inventory = inventory;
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

    public void category(String category) {
        this.category = category;
    }

    public String material() {
        return material;
    }

    public void material(String material) {
        this.material = material;
    }

    public int page() {
        return page;
    }

    public void page(int page) {
        this.page = Math.max(0, page);
    }

    public int amount() {
        return amount;
    }

    public void amount(int amount) {
        this.amount = Math.max(1, Math.min(2304, amount));
    }
}
