package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.economy.Money;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class OrderMenuSession {

    public enum View {
        BOARD,
        MANAGEMENT,
        MATERIAL_PICKER,
        CONFIRM_CREATE,
        ORDER_DETAIL,
        RECEIVE_WAREHOUSE
    }

    public enum Input {
        SEARCH_ORDER,
        SEARCH_MATERIAL,
        QUANTITY,
        UNIT_PRICE,
        DELIVERY_QUANTITY,
        CLAIM_QUANTITY
    }

    private final UUID playerUuid;
    private View view = View.BOARD;
    private View returnView = View.BOARD;
    private OrderCategory category = OrderCategory.ALL;
    private OrderSortOrder sortOrder = OrderSortOrder.NEWEST;
    private String searchQuery = "";
    private String materialQuery = "";
    private int page;
    private int pickerPage;
    private String selectedMaterialKey;
    private int quantity;
    private Money unitPrice;
    private Map<String, Integer> requiredEnchantments = Map.of();
    private UUID selectedOrderId;
    private UUID selectedDeliveryId;

    public OrderMenuSession(UUID playerUuid, String initialQuery) {
        this.playerUuid = Objects.requireNonNull(playerUuid, "playerUuid");
        setSearchQuery(initialQuery);
    }

    public UUID getPlayerUuid() { return playerUuid; }
    public View getView() { return view; }
    public void setView(View view) { this.view = Objects.requireNonNull(view, "view"); }
    public View getReturnView() { return returnView; }
    public void setReturnView(View view) { returnView = Objects.requireNonNull(view, "view"); }

    public void openOrderDetail(UUID orderId) {
        selectedOrderId = Objects.requireNonNull(orderId, "orderId");
        returnView = view == View.MANAGEMENT ? View.MANAGEMENT : View.BOARD;
        view = View.ORDER_DETAIL;
    }

    public UUID getSelectedOrderId() { return selectedOrderId; }
    public UUID getSelectedDeliveryId() { return selectedDeliveryId; }
    public void setSelectedDeliveryId(UUID id) { selectedDeliveryId = id; }

    public OrderCategory getCategory() { return category; }
    public void nextCategory() {
        OrderCategory[] values = OrderCategory.values();
        category = values[(category.ordinal() + 1) % values.length];
        page = 0;
    }
    public OrderSortOrder getSortOrder() { return sortOrder; }
    public void nextSortOrder() {
        OrderSortOrder[] values = OrderSortOrder.values();
        sortOrder = values[(sortOrder.ordinal() + 1) % values.length];
        page = 0;
    }

    public String getSearchQuery() { return searchQuery; }
    public void setSearchQuery(String query) {
        searchQuery = query == null ? "" : query.trim();
        page = 0;
    }
    public String getMaterialQuery() { return materialQuery; }
    public void setMaterialQuery(String query) {
        materialQuery = query == null ? "" : query.trim();
        pickerPage = 0;
    }

    public int getPage() { return page; }
    public void setPage(int page) { this.page = Math.max(0, page); }
    public void previousPage() { page = Math.max(0, page - 1); }
    public void nextPage(int totalPages) { if (page + 1 < Math.max(1, totalPages)) page++; }
    public int getPickerPage() { return pickerPage; }
    public void previousPickerPage() { pickerPage = Math.max(0, pickerPage - 1); }
    public void nextPickerPage(int totalPages) { if (pickerPage + 1 < Math.max(1, totalPages)) pickerPage++; }

    public String getSelectedMaterialKey() { return selectedMaterialKey; }
    public void setSelectedMaterialKey(String key) { selectedMaterialKey = key; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public Money getUnitPrice() { return unitPrice; }
    public void setUnitPrice(Money unitPrice) { this.unitPrice = unitPrice; }
    public Map<String, Integer> getRequiredEnchantments() { return requiredEnchantments; }
    public void setRequiredEnchantments(Map<String, Integer> enchantments) {
        requiredEnchantments = enchantments == null ? Map.of() : Map.copyOf(enchantments);
    }

    public void resetCreation() {
        selectedMaterialKey = null;
        quantity = 0;
        unitPrice = null;
        requiredEnchantments = Map.of();
        materialQuery = "";
        pickerPage = 0;
    }
}
