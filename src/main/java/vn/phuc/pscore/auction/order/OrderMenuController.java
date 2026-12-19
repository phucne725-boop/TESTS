package vn.phuc.pscore.auction.order;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.enchantments.Enchantment;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryMatcher;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryRecord;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryStage;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryService;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyParser;
import vn.phuc.pscore.sound.SoundCue;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class OrderMenuController implements Listener {

    private final PSCore plugin;
    private final OrderService service;
    private final OrderDeliveryService deliveryService;
    private final OrderInputFormService inputForms;
    private final OrderDeliveryMatcher matcher =
            new OrderDeliveryMatcher();

    private final Map<UUID, OrderMenuSession> sessions =
            new ConcurrentHashMap<>();

    private final Map<UUID, OrderMenuSession.Input> pendingInputs =
            new ConcurrentHashMap<>();

    public OrderMenuController(
            PSCore plugin,
            OrderService service,
            OrderDeliveryService deliveryService,
            OrderInputFormService inputForms
    ) {
        this.plugin = plugin;
        this.service = service;
        this.deliveryService = deliveryService;
        this.inputForms = inputForms;
    }

    public void open(Player player, String initialQuery) {
        OrderMenuSession session = new OrderMenuSession(
                player.getUniqueId(),
                normalizeOrderSearch(initialQuery)
        );

        sessions.put(player.getUniqueId(), session);
        show(player, session);
    }

    public void shutdown() {
        sessions.clear();
        pendingInputs.clear();
    }

    private void show(
            Player player,
            OrderMenuSession session
    ) {
        Inventory inventory;

        if (session.getView()
                == OrderMenuSession.View.MANAGEMENT) {
            inventory = renderer().render(
                    player,
                    session,
                    getOwnOrders(player.getUniqueId())
            );
        } else {
            inventory = renderer().render(
                    player,
                    session
            );
        }

        player.openInventory(inventory);
    }

    private OrderMenuRenderer renderer() {
        return new OrderMenuRenderer(service, deliveryService);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof OrderMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!holder.getPlayerUuid().equals(player.getUniqueId())
                || event.getClickedInventory() != top) {
            return;
        }

        OrderMenuSession session = sessions.get(
                player.getUniqueId()
        );

        if (session == null) {
            return;
        }

        int slot = event.getRawSlot();

        Optional<OrderMenuHolder.Action> action =
                holder.getAction(slot);

        if (action.isEmpty()) {
            return;
        }

        handleAction(
                player,
                session,
                holder,
                slot,
                action.get(),
                event.isRightClick()
        );
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof OrderMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        OrderMenuSession.Input input =
                pendingInputs.remove(playerId);

        if (input == null) {
            return;
        }

        event.setCancelled(true);

        String message = event.getMessage().trim();

        Bukkit.getScheduler().runTask(
                plugin,
                () -> processInput(player, input, message)
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();

        sessions.remove(playerId);
        pendingInputs.remove(playerId);
        inputForms.cancel(playerId);
    }

    private void handleAction(
            Player player,
            OrderMenuSession session,
            OrderMenuHolder holder,
            int slot,
            OrderMenuHolder.Action action,
            boolean rightClick
    ) {
        switch (action) {
            case PREVIOUS_PAGE -> {
                if (session.getView()
                        == OrderMenuSession.View.MATERIAL_PICKER) {
                    session.previousPickerPage();
                } else {
                    session.previousPage();
                }
            }

            case NEXT_PAGE -> {
                if (session.getView()
                        == OrderMenuSession.View.MATERIAL_PICKER) {

                    int total = getPickerMaterials(
                            session.getMaterialQuery()
                    ).size();

                    int pages = Math.max(
                            1,
                            (total + OrderMenuRenderer.PAGE_SIZE - 1)
                                    / OrderMenuRenderer.PAGE_SIZE
                    );

                    session.nextPickerPage(pages);

                } else if (session.getView()
                        == OrderMenuSession.View.MANAGEMENT) {

                    int total = getOwnOrders(
                            player.getUniqueId()
                    ).size();

                    int pages = Math.max(
                            1,
                            (total + OrderMenuRenderer.PAGE_SIZE - 1)
                                    / OrderMenuRenderer.PAGE_SIZE
                    );

                    session.nextPage(pages);

                } else if (session.getView()
                        == OrderMenuSession.View.RECEIVE_WAREHOUSE) {
                    UUID orderId = session.getSelectedOrderId();
                    int total = orderId == null ? 0
                            : deliveryService.findClaimableByOwner(
                                    player.getUniqueId(), orderId
                            ).size();
                    int pages = Math.max(
                            1,
                            (total + OrderMenuRenderer.PAGE_SIZE - 1)
                                    / OrderMenuRenderer.PAGE_SIZE
                    );
                    session.nextPage(pages);

                } else {
                    OrderPage page = service.getPage(
                            currentFilter(session),
                            session.getPage()
                    );

                    int pages = Math.max(
                            1,
                            (page.getTotalOrders()
                                    + page.getPageSize() - 1)
                                    / page.getPageSize()
                    );

                    session.nextPage(pages);
                }
            }

            case CHANGE_CATEGORY -> {
                session.setView(OrderMenuSession.View.BOARD);
                session.nextCategory();
            }

            case CHANGE_SORT -> {
                session.setView(OrderMenuSession.View.BOARD);
                session.nextSortOrder();
            }

            case SEARCH -> beginInput(
                    player,
                    OrderMenuSession.Input.SEARCH_ORDER,
                    "§eNhập tên vật phẩm muốn tìm. "
                            + "Nhập §chuy§e để hủy."
            );

            case SEARCH_MATERIAL -> beginInput(
                    player,
                    OrderMenuSession.Input.SEARCH_MATERIAL,
                    "§eNhập tên vật phẩm muốn đặt mua. "
                            + "Có thể dùng tiếng Việt."
            );

            case CREATE_ORDER -> beginCreateOrder(
                    player,
                    session
            );

            case OPEN_MANAGEMENT -> {
                session.setPage(0);
                session.setView(
                        OrderMenuSession.View.MANAGEMENT
                );
            }

            case BACK_TO_BOARD -> {
                session.setView(session.getReturnView());
                session.setPage(0);
            }

            case CLOSE -> {
                player.closeInventory();
                return;
            }

            case ORDER_ENTRY -> {
                holder.getOrderId(slot).ifPresent(
                        orderId -> handleOrderClick(
                                player,
                                session,
                                orderId
                        )
                );
                return;
            }

            case SELECT_MATERIAL -> {
                holder.getMaterialKey(slot).ifPresent(materialKey -> {
                    session.setSelectedMaterialKey(materialKey);
                    session.setRequiredEnchantments(Map.of());
                    beginOrderQuantityInput(player, session);
                });
                return;
            }

            case CONFIRM_CREATE -> {
                confirmCreate(player, session);
                return;
            }

            case CANCEL_CREATE -> {
                session.resetCreation();
                session.setView(OrderMenuSession.View.BOARD);
                session.setPage(0);
            }

            case OPEN_RECEIVE_WAREHOUSE -> {
                openReceiveWarehouse(player, session);
                return;
            }

            case DELIVER_ALL -> {
                deliverFromInventory(player, session, Integer.MAX_VALUE);
                return;
            }

            case DELIVER_AMOUNT -> {
                beginInput(
                        player,
                        OrderMenuSession.Input.DELIVERY_QUANTITY,
                        "§eNhập số lượng muốn giao. "
                                + "Hệ thống sẽ quét túi đồ và chỉ lấy vật phẩm phù hợp."
                );
                return;
            }

            case CLAIM_ALL -> {
                claimAll(player, session);
                return;
            }

            case CLAIM_AMOUNT -> {
                session.setSelectedDeliveryId(null);
                beginInput(
                        player,
                        OrderMenuSession.Input.CLAIM_QUANTITY,
                        "§eNhập tổng số lượng muốn lấy từ kho của đơn này."
                );
                return;
            }

            case CLAIM_DELIVERY -> {
                UUID deliveryId = holder.getDeliveryId(slot).orElse(null);
                if (deliveryId == null) return;
                session.setSelectedDeliveryId(deliveryId);

                if (rightClick) {
                    beginInput(
                            player,
                            OrderMenuSession.Input.CLAIM_QUANTITY,
                            "§eNhập số lượng muốn lấy từ delivery này."
                    );
                } else {
                    claimDelivery(
                            player,
                            session,
                            deliveryId,
                            Integer.MAX_VALUE
                    );
                }

                return;
            }

            case CLOSE_ORDER -> {
                closeSelectedOrder(player, session);
                return;
            }

            case BACK_TO_ORDER_DETAIL -> {
                session.setView(OrderMenuSession.View.ORDER_DETAIL);
            }
        }

        show(player, session);
    }

    /** Always require choosing the material from the Order picker. */
    private void beginCreateOrder(
            Player player,
            OrderMenuSession session
    ) {
        session.resetCreation();
        session.setMaterialQuery("");
        session.setView(OrderMenuSession.View.MATERIAL_PICKER);
    }

    private void beginOrderQuantityInput(
            Player player,
            OrderMenuSession session
    ) {
        boolean opened = inputForms.openQuantity(
                player,
                quantity -> {
                    if (!player.isOnline()
                            || sessions.get(player.getUniqueId()) != session) {
                        return;
                    }
                    session.setQuantity(quantity);
                    beginOrderPriceInput(player, session);
                },
                () -> {
                    if (!player.isOnline()
                            || sessions.get(player.getUniqueId()) != session) {
                        return;
                    }
                    session.setView(OrderMenuSession.View.MATERIAL_PICKER);
                    show(player, session);
                }
        );
        if (!opened) {
            session.setView(OrderMenuSession.View.MATERIAL_PICKER);
            show(player, session);
        }
    }

    private void beginOrderPriceInput(
            Player player,
            OrderMenuSession session
    ) {
        boolean opened = inputForms.openUnitPrice(
                player,
                session.getQuantity(),
                unitPrice -> {
                    if (!player.isOnline()
                            || sessions.get(player.getUniqueId()) != session) {
                        return;
                    }
                    session.setUnitPrice(unitPrice);
                    session.setView(OrderMenuSession.View.CONFIRM_CREATE);
                    show(player, session);
                },
                () -> {
                    if (!player.isOnline()
                            || sessions.get(player.getUniqueId()) != session) {
                        return;
                    }
                    session.setView(OrderMenuSession.View.MATERIAL_PICKER);
                    show(player, session);
                }
        );
        if (!opened) {
            session.setView(OrderMenuSession.View.MATERIAL_PICKER);
            show(player, session);
        }
    }

    private void beginInput(
            Player player,
            OrderMenuSession.Input input,
            String prompt
    ) {
        pendingInputs.put(
                player.getUniqueId(),
                input
        );

        player.closeInventory();
        player.sendMessage(prompt);
    }

    private void processInput(
            Player player,
            OrderMenuSession.Input input,
            String message
    ) {
        if (!player.isOnline()) {
            return;
        }

        OrderMenuSession session = sessions.get(
                player.getUniqueId()
        );

        if (session == null) {
            return;
        }

        if (message.equalsIgnoreCase("huy")
                || message.equalsIgnoreCase("cancel")) {
            if (input == OrderMenuSession.Input.QUANTITY
                    || input == OrderMenuSession.Input.UNIT_PRICE
                    || input == OrderMenuSession.Input.SEARCH_MATERIAL) {
                session.resetCreation();
                session.setView(OrderMenuSession.View.BOARD);
            } else if (input == OrderMenuSession.Input.CLAIM_QUANTITY) {
                session.setView(OrderMenuSession.View.RECEIVE_WAREHOUSE);
            } else if (input == OrderMenuSession.Input.DELIVERY_QUANTITY) {
                session.setView(OrderMenuSession.View.ORDER_DETAIL);
            } else {
                session.setView(OrderMenuSession.View.BOARD);
            }

            player.sendMessage("§cĐã hủy thao tác.");
            show(player, session);
            return;
        }

        try {
            switch (input) {
                case SEARCH_ORDER -> {
                    session.setSearchQuery(
                            normalizeOrderSearch(message)
                    );

                    session.setView(
                            OrderMenuSession.View.BOARD
                    );

                    player.sendMessage(
                            "§aĐã cập nhật tìm kiếm."
                    );

                    show(player, session);
                }

                case SEARCH_MATERIAL -> {
                    session.setMaterialQuery(
                            normalizePickerSearch(message)
                    );

                    session.setView(
                            OrderMenuSession.View.MATERIAL_PICKER
                    );

                    show(player, session);
                }

                case QUANTITY -> {
                    int quantity = Integer.parseInt(
                            message.trim()
                    );

                    if (quantity <= 0) {
                        throw new IllegalArgumentException(
                                "Số lượng phải lớn hơn 0."
                        );
                    }

                    session.setQuantity(quantity);

                    pendingInputs.put(
                            player.getUniqueId(),
                            OrderMenuSession.Input.UNIT_PRICE
                    );

                    player.sendMessage(
                            "§eNhập giá cho mỗi vật phẩm. "
                                    + "Ví dụ: 2k, 1.5m."
                    );
                }

                case UNIT_PRICE -> {
                    Money unitPrice = MoneyParser.parsePositive(message);
                    Math.multiplyExact(
                            (long) session.getQuantity(),
                            unitPrice.getAmount()
                    );
                    session.setUnitPrice(unitPrice);
                    session.setView(OrderMenuSession.View.CONFIRM_CREATE);
                    show(player, session);
                }

                case DELIVERY_QUANTITY -> {
                    int amount = Integer.parseInt(message);
                    if (amount <= 0) {
                        throw new IllegalArgumentException(
                                "Số lượng phải lớn hơn 0."
                        );
                    }
                    deliverFromInventory(player, session, amount);
                }

                case CLAIM_QUANTITY -> {
                    int amount = Integer.parseInt(message);
                    if (amount <= 0) {
                        throw new IllegalArgumentException(
                                "Số lượng phải lớn hơn 0."
                        );
                    }

                    UUID deliveryId = session.getSelectedDeliveryId();

                    if (deliveryId == null) {
                        claimWarehouseAmount(player, session, amount);
                    } else {
                        claimDelivery(player, session, deliveryId, amount);
                    }
                }
            }

        } catch (NumberFormatException exception) {
            pendingInputs.put(
                    player.getUniqueId(),
                    input
            );

            player.sendMessage(
                    "§cSố lượng không hợp lệ. "
                            + "Nhập lại hoặc nhập huy để hủy."
            );

        } catch (IllegalArgumentException | ArithmeticException exception) {
            pendingInputs.put(
                    player.getUniqueId(),
                    input
            );

            player.sendMessage(
                    "§c" + safeMessage(exception)
                            + " Nhập lại hoặc huy để hủy."
            );
        }
    }

    private void confirmCreate(
            Player player,
            OrderMenuSession session
    ) {
        if (session.getSelectedMaterialKey() == null
                || session.getQuantity() <= 0
                || session.getUnitPrice() == null) {

            player.sendMessage(
                    "§cThông tin đơn mua chưa đầy đủ."
            );

            session.setView(
                    OrderMenuSession.View.MATERIAL_PICKER
            );

            show(player, session);
            return;
        }

        try {
            OrderCreateRequest request = new OrderCreateRequest(
                    player.getUniqueId(),
                    session.getSelectedMaterialKey(),
                    session.getQuantity(),
                    session.getUnitPrice(),
                    session.getRequiredEnchantments()
            );

            OrderListing created = service.create(
                    request,
                    System.currentTimeMillis()
            );

            player.sendMessage(
                    "§aĐã tạo đơn mua: §f"
                            + OrderMenuItemFactory.displayMaterial(
                                    created.getMaterialKey()
                            )
            );

            player.sendMessage(
                    "§7Số lượng: §f"
                            + created.getRequestedQuantity()
                            + " §7| Giá/món: §a"
                            + vn.phuc.pscore.economy.MoneyFormatter.format(
                                    created.getUnitPrice()
                            )
            );

            player.sendMessage(
                    "§7Tổng tiền đã được giữ trong escrow."
            );

            session.resetCreation();
            session.setPage(0);
            session.setView(OrderMenuSession.View.BOARD);

            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );

            show(player, session);

        } catch (RuntimeException exception) {
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );

            player.sendMessage(
                    "§cKhông thể tạo đơn: "
                            + safeMessage(exception)
            );
        }
    }

    private void handleOrderClick(
            Player player,
            OrderMenuSession session,
            UUID orderId
    ) {
        OrderListing order = service.find(orderId).orElse(null);

        if (order == null) {
            player.sendMessage("§cKhông tìm thấy đơn này.");
            show(player, session);
            return;
        }

        if (session.getView() == OrderMenuSession.View.MANAGEMENT
                && !order.getOwnerUuid().equals(player.getUniqueId())) {
            player.sendMessage("§cBạn không sở hữu đơn này.");
            show(player, session);
            return;
        }

        session.openOrderDetail(orderId);
        show(player, session);
    }

    private void closeSelectedOrder(
            Player player,
            OrderMenuSession session
    ) {
        UUID orderId = session.getSelectedOrderId();

        if (orderId == null || !service.find(orderId)
                .map(order -> order.getOwnerUuid().equals(player.getUniqueId())
                        && order.isActive())
                .orElse(false)) {
            player.sendMessage("§cBạn không thể đóng đơn này.");
            show(player, session);
            return;
        }

        if (service.close(
                player.getUniqueId(),
                orderId,
                System.currentTimeMillis()
        )) {
            player.sendMessage(
                    "§aĐã đóng đơn. Tiền escrow chưa sử dụng đã được hoàn lại."
            );

            session.setView(session.getReturnView());
            session.setPage(0);

        } else {
            player.sendMessage(
                    "§cKhông thể đóng đơn; đơn có thể vừa được cập nhật."
            );
        }

        show(player, session);
    }

    private void openReceiveWarehouse(
            Player player,
            OrderMenuSession session
    ) {
        UUID orderId = session.getSelectedOrderId();

        OrderListing order = orderId == null
                ? null
                : service.find(orderId).orElse(null);

        if (order == null
                || !order.getOwnerUuid().equals(player.getUniqueId())) {
            player.sendMessage(
                    "§cChỉ chủ đơn mới được mở kho nhận hàng."
            );
            show(player, session);
            return;
        }

        session.setPage(0);
        session.setView(
                OrderMenuSession.View.RECEIVE_WAREHOUSE
        );

        show(player, session);
    }

    private void claimDelivery(
            Player player,
            OrderMenuSession session,
            UUID deliveryId,
            int amount
    ) {
        UUID orderId = session.getSelectedOrderId();
        if (orderId == null) return;

        OrderDeliveryService.ClaimResult result =
                deliveryService.claim(
                        player,
                        orderId,
                        deliveryId,
                        amount
                );

        player.sendMessage(
                (result.success() ? "§a" : "§c") + result.message()
        );

        if (result.success()) {
            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );
        } else {
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }

        show(player, session);
    }

    private void claimAll(
            Player player,
            OrderMenuSession session
    ) {
        claimWarehouseAmount(
                player,
                session,
                Integer.MAX_VALUE
        );
    }

    private void claimWarehouseAmount(
            Player player,
            OrderMenuSession session,
            int amount
    ) {
        UUID orderId = session.getSelectedOrderId();
        if (orderId == null) return;

        OrderDeliveryService.ClaimResult result =
                deliveryService.claimAll(
                        player,
                        orderId,
                        amount
                );

        player.sendMessage(
                (result.success() ? "§a" : "§c") + result.message()
        );

        plugin.getSoundService().play(
                player,
                result.success()
                        ? SoundCue.SUCCESS
                        : SoundCue.FAILURE
        );

        show(player, session);
    }

    /** Scans storage slots and Shulker contents, taking only the requested matching quantity. */
    private void deliverFromInventory(
            Player player,
            OrderMenuSession session,
            int requestedAmount
    ) {
        UUID orderId = session.getSelectedOrderId();

        OrderListing order = orderId == null
                ? null
                : service.find(orderId).orElse(null);

        if (order == null || !order.isActive()) {
            player.sendMessage(
                    "§cĐơn không còn nhận giao vật phẩm."
            );
            show(player, session);
            return;
        }

        if (order.getOwnerUuid().equals(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn không thể giao vào đơn của chính mình."
            );
            show(player, session);
            return;
        }

        if (requestedAmount <= 0) {
            player.sendMessage(
                    "§cSố lượng giao phải lớn hơn 0."
            );
            show(player, session);
            return;
        }

        ItemStack[] original =
                player.getInventory().getStorageContents();

        ItemStack[] updated =
                new ItemStack[original.length];

        int available = 0;
        boolean orderRequiresShulker =
                isShulkerBoxRequirement(order);

        for (int slot = 0; slot < original.length; slot++) {
            ItemStack item = original[slot];

            updated[slot] = item == null
                    ? null
                    : item.clone();

            if (item == null || item.getType().isAir()) {
                continue;
            }

            if (matcher.matches(order.getRequirement(), item)) {
                available = Math.addExact(
                        available,
                        item.getAmount()
                );

            } else if (!orderRequiresShulker && isShulkerBox(item)) {
                available = Math.addExact(
                        available,
                        countMatchingShulkerContents(item, order)
                );
            }
        }

        int target = Math.min(
                order.getRemainingQuantity(),
                Math.min(requestedAmount, available)
        );

        if (target <= 0) {
            player.sendMessage(
                    "§cKhông tìm thấy vật phẩm phù hợp trong túi đồ hoặc Shulker."
            );
            show(player, session);
            return;
        }

        List<ItemStack> acceptedItems = new ArrayList<>();
        int accepted = 0;

        for (int slot = 0; slot < updated.length && accepted < target; slot++) {
            ItemStack item = updated[slot];

            if (item == null || item.getType().isAir()) {
                continue;
            }

            if (matcher.matches(order.getRequirement(), item)) {
                int take = Math.min(
                        item.getAmount(),
                        target - accepted
                );

                ItemStack acceptedStack = item.clone();
                acceptedStack.setAmount(take);
                acceptedItems.add(acceptedStack);

                int remainder = item.getAmount() - take;

                if (remainder <= 0) {
                    updated[slot] = null;
                } else {
                    ItemStack left = item.clone();
                    left.setAmount(remainder);
                    updated[slot] = left;
                }

                accepted += take;
                continue;
            }

            if (!orderRequiresShulker && isShulkerBox(item)) {
                int taken = takeMatchingShulkerContents(
                        item,
                        order,
                        target - accepted,
                        acceptedItems,
                        updated,
                        slot
                );

                accepted = Math.addExact(accepted, taken);
            }
        }

        if (accepted <= 0 || accepted != target) {
            player.sendMessage(
                    "§cKhông thể lập kế hoạch giao hàng với inventory hiện tại."
            );
            show(player, session);
            return;
        }

        OrderDeliveryRecord record = null;
        boolean inventoryChanged = false;

        try {
            record = deliveryService.prepareCustom(
                    orderId,
                    player.getUniqueId(),
                    acceptedItems.get(0),
                    acceptedItems,
                    available,
                    accepted,
                    System.currentTimeMillis()
            );

            if (!deliveryService.markRemovalStarted(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                throw new IllegalStateException(
                        "Không thể khóa giao dịch giao hàng."
                );
            }

            player.getInventory().setStorageContents(updated);
            inventoryChanged = true;
            player.saveData();

            if (!deliveryService.markItemRemoved(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                throw new IllegalStateException(
                        "Không thể xác nhận đã lấy vật phẩm khỏi túi."
                );
            }

            if (!deliveryService.complete(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                player.sendMessage(
                        "§eVật phẩm đã được ghi nhận giao; thanh toán đang chờ hệ thống đối soát tự động."
                );
                show(player, session);
                return;
            }

            plugin.getSoundService().play(
                    player,
                    SoundCue.ORDER_DELIVERY
            );

            notifyOrderOwner(player, order, accepted);

            long payout = Math.multiplyExact(
                    order.getUnitPrice().getAmount(),
                    accepted
            );

            player.sendMessage(
                    "§aĐã giao §f" + accepted
                            + "§a/§f" + order.getRemainingQuantity()
                            + " §avật phẩm phù hợp. Nhận được §e"
                            + vn.phuc.pscore.economy.MoneyFormatter.format(
                                    Money.of(payout)
                            )
                            + "§a."
            );

            if (available > accepted) {
                player.sendMessage(
                        "§7Còn §f" + (available - accepted)
                                + " §7vật phẩm phù hợp vẫn ở túi/Shulker của bạn."
                );
            }

        } catch (RuntimeException exception) {
            OrderDeliveryRecord current = record == null
                    ? null
                    : deliveryService.find(
                            record.getDeliveryId()
                    ).orElse(null);

            if (current != null
                    && current.getStage() == OrderDeliveryStage.ITEM_REMOVED) {
                // The durable removal checkpoint is complete. Never restore here;
                // recovery will retry the order/escrow settlement atomically.
            } else {
                if (inventoryChanged) {
                    player.getInventory().setStorageContents(original);
                    player.saveData();
                }

                if (record != null && current != null) {
                    if (current.getStage()
                            == OrderDeliveryStage.ITEM_REMOVAL_STARTED) {
                        deliveryService.cancelAfterRollback(
                                record.getDeliveryId(),
                                OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                                System.currentTimeMillis()
                        );

                    } else if (current.getStage()
                            == OrderDeliveryStage.PREPARED) {
                        deliveryService.cancel(
                                record.getDeliveryId(),
                                System.currentTimeMillis()
                        );
                    }
                }
            }

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );

            player.sendMessage(
                    "§cKhông thể giao đơn: " + safeMessage(exception)
            );
        }

        show(player, session);
    }

    private int countMatchingShulkerContents(
            ItemStack shulkerItem,
            OrderListing order
    ) {
        if (!(shulkerItem.getItemMeta() instanceof BlockStateMeta meta)) {
            return 0;
        }

        BlockState state = meta.getBlockState();

        if (!(state instanceof ShulkerBox shulker)) {
            return 0;
        }

        int total = 0;

        for (ItemStack content : shulker.getInventory().getContents()) {
            if (content != null
                    && !content.getType().isAir()
                    && matcher.matches(order.getRequirement(), content)) {
                total = Math.addExact(
                        total,
                        content.getAmount()
                );
            }
        }

        return total;
    }

    private int takeMatchingShulkerContents(
            ItemStack source,
            OrderListing order,
            int maximum,
            List<ItemStack> acceptedItems,
            ItemStack[] updatedInventory,
            int inventorySlot
    ) {
        if (maximum <= 0
                || !(source.getItemMeta() instanceof BlockStateMeta meta)) {
            return 0;
        }

        BlockState state = meta.getBlockState();

        if (!(state instanceof ShulkerBox shulker)) {
            return 0;
        }

        ItemStack[] contents =
                shulker.getInventory().getContents();

        int remaining = maximum;
        int taken = 0;

        for (int slot = 0;
             slot < contents.length && remaining > 0;
             slot++) {

            ItemStack content = contents[slot];

            if (content == null
                    || content.getType().isAir()
                    || !matcher.matches(order.getRequirement(), content)) {
                continue;
            }

            int amount = Math.min(
                    content.getAmount(),
                    remaining
            );

            ItemStack accepted = content.clone();
            accepted.setAmount(amount);
            acceptedItems.add(accepted);

            int leftover = content.getAmount() - amount;

            if (leftover <= 0) {
                contents[slot] = null;
            } else {
                ItemStack rest = content.clone();
                rest.setAmount(leftover);
                contents[slot] = rest;
            }

            remaining -= amount;
            taken = Math.addExact(taken, amount);
        }

        if (taken <= 0) {
            return 0;
        }

        shulker.getInventory().setContents(contents);
        meta.setBlockState(shulker);

        ItemStack updatedBox = source.clone();
        updatedBox.setItemMeta(meta);
        updatedInventory[inventorySlot] = updatedBox;

        return taken;
    }

    private boolean isShulkerBox(ItemStack item) {
        return item != null
                && item.getType().name().endsWith("_SHULKER_BOX");
    }

    private boolean isShulkerBoxRequirement(OrderListing order) {
        String key = order.getMaterialKey();

        return key != null
                && key.substring(key.indexOf(':') + 1)
                        .toUpperCase(Locale.ROOT)
                        .endsWith("_SHULKER_BOX");
    }

    private List<OrderListing> getOwnOrders(UUID ownerUuid) {
        return service.findByOwner(ownerUuid);
    }

    private OrderFilter currentFilter(
            OrderMenuSession session
    ) {
        return new OrderFilter(
                session.getCategory(),
                session.getSortOrder(),
                session.getSearchQuery()
        );
    }

    private List<Material> getPickerMaterials(String query) {
        String normalized = query == null
                ? ""
                : query.toLowerCase(Locale.ROOT)
                        .replace(' ', '_');

        List<Material> result = new ArrayList<>();

        for (Material material : Material.values()) {
            if (!material.isItem() || material.isAir()) {
                continue;
            }

            if (normalized.isEmpty()
                    || material.name()
                            .toLowerCase(Locale.ROOT)
                            .contains(normalized)) {
                result.add(material);
            }
        }

        result.sort(
                Comparator.comparing(Material::name)
        );

        return result;
    }

    private String normalizeOrderSearch(String query) {
        if (query == null || query.isBlank()) {
            return "";
        }

        String normalized = normalizePickerSearch(query);

        Material exact = Material.matchMaterial(normalized);

        if (exact != null && exact.isItem()) {
            return exact.getKey().toString();
        }

        String candidate = normalized.replace(
                "minecraft:",
                ""
        );

        boolean hasPartialMatch = false;

        for (Material material : Material.values()) {
            if (!material.isItem()) {
                continue;
            }

            String name = material.name()
                    .toLowerCase(Locale.ROOT);

            if (name.contains(candidate)) {
                hasPartialMatch = true;
                break;
            }
        }

        if (hasPartialMatch || candidate.length() < 3) {
            return candidate;
        }

        String best = null;
        int bestDistance = Integer.MAX_VALUE;

        for (Material material : Material.values()) {
            if (!material.isItem()) {
                continue;
            }

            String name = material.name()
                    .toLowerCase(Locale.ROOT);

            int distance = levenshtein(candidate, name);

            if (distance < bestDistance) {
                bestDistance = distance;
                best = name;
            }
        }

        int threshold = Math.max(
                1,
                candidate.length() / 4
        );

        if (best != null && bestDistance <= threshold) {
            return "minecraft:" + best;
        }

        return candidate;
    }

    private String normalizePickerSearch(String query) {
        String value = query == null
                ? ""
                : query.trim().toLowerCase(Locale.ROOT);

        value = Normalizer.normalize(
                value,
                Normalizer.Form.NFD
        ).replaceAll("\\p{M}+", "");

        value = value.replace('đ', 'd');
        value = value.replaceAll("\\s+", "_");

        return switch (value) {
            case "kim_cuong" -> "diamond";
            case "sat", "thoi_sat" -> "iron_ingot";
            case "vang", "thoi_vang" -> "gold_ingot";
            case "dong", "thoi_dong" -> "copper_ingot";
            case "netherite", "thoi_netherite" ->
                    "netherite_ingot";
            case "ngoc_luc_bao" -> "emerald";
            case "than" -> "coal";
            case "da_do" -> "redstone";
            case "ngoc_luu_ly" -> "lapis_lazuli";
            case "go", "van_go", "go_soi" -> "oak_planks";
            case "go_van_sam" -> "spruce_planks";
            case "da" -> "stone";
            case "da_cuoi" -> "cobblestone";
            case "dat" -> "dirt";
            case "cat" -> "sand";
            case "xo_nuoc" -> "water_bucket";
            default -> value;
        };
    }

    private int levenshtein(
            String left,
            String right
    ) {
        int[] previous = new int[right.length() + 1];

        for (int j = 0; j <= right.length(); j++) {
            previous[j] = j;
        }

        for (int i = 1; i <= left.length(); i++) {
            int[] current = new int[right.length() + 1];
            current[0] = i;

            for (int j = 1; j <= right.length(); j++) {
                int cost = left.charAt(i - 1)
                        == right.charAt(j - 1) ? 0 : 1;

                current[j] = Math.min(
                        Math.min(
                                current[j - 1] + 1,
                                previous[j] + 1
                        ),
                        previous[j - 1] + cost
                );
            }

            previous = current;
        }

        return previous[right.length()];
    }

    private void notifyOrderOwner(
            Player deliverer,
            OrderListing order,
            int deliveredAmount
    ) {
        try {
            Player owner = Bukkit.getPlayer(order.getOwnerUuid());

            if (owner == null
                    || !owner.isOnline()
                    || !plugin.getSoundService()
                            .isOrderNotificationsEnabled(owner)) {
                return;
            }

            long total = Math.multiplyExact(
                    order.getUnitPrice().getAmount(),
                    deliveredAmount
            );

            owner.sendMessage("§6§lORDER ĐƯỢC GIAO");

            owner.sendMessage(
                    "§a" + deliverer.getName()
                            + " §7đã giao §f" + deliveredAmount
                            + "x "
                            + OrderMenuItemFactory.displayMaterial(
                                    order.getMaterialKey()
                            )
                            + " §7cho đơn mua của bạn."
            );

            owner.sendMessage(
                    "§7Số tiền đã thanh toán: §e"
                            + vn.phuc.pscore.economy.MoneyFormatter.format(
                                    Money.of(total)
                            )
            );

            plugin.getSoundService().play(
                    owner,
                    SoundCue.ORDER_DELIVERY
            );

        } catch (RuntimeException exception) {
            // Delivery has already been committed; notification errors must not
            // make the courier think the order delivery itself failed.
            plugin.getLogger().warning(
                    "Could not notify Order owner after delivery: "
                            + exception.getMessage()
            );
        }
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? "lỗi không xác định"
                : message;
    }
}
