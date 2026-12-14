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
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryRequest;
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
    private final OrderDeliveryMatcher matcher =
            new OrderDeliveryMatcher();

    private final Map<UUID, OrderMenuSession> sessions =
            new ConcurrentHashMap<>();

    private final Map<UUID, OrderMenuSession.Input> pendingInputs =
            new ConcurrentHashMap<>();

    private final Map<UUID, UUID> pendingClose =
            new ConcurrentHashMap<>();

    public OrderMenuController(
            PSCore plugin,
            OrderService service,
            OrderDeliveryService deliveryService
    ) {
        this.plugin = plugin;
        this.service = service;
        this.deliveryService = deliveryService;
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
        pendingClose.clear();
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
        return new OrderMenuRenderer(service);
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
                action.get()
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
        pendingClose.remove(playerId);
    }

    private void handleAction(
            Player player,
            OrderMenuSession session,
            OrderMenuHolder holder,
            int slot,
            OrderMenuHolder.Action action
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
                pendingClose.remove(player.getUniqueId());
            }

            case BACK_TO_BOARD -> {
                session.setView(OrderMenuSession.View.BOARD);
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

                    beginInput(
                            player,
                            OrderMenuSession.Input.QUANTITY,
                            "§eNhập số lượng cần mua "
                                    + "(số nguyên dương)."
                    );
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
        }

        show(player, session);
    }

    /**
     * Nếu người chơi đang cầm vật phẩm, dùng chính vật phẩm đó
     * làm mẫu cho đơn, bao gồm enchantment.
     * Nếu tay trống thì mở bộ chọn vật phẩm như trước.
     */
    private void beginCreateOrder(
            Player player,
            OrderMenuSession session
    ) {
        session.resetCreation();
        session.setMaterialQuery("");

        ItemStack held = player.getInventory().getItemInMainHand();

        if (held != null
                && !held.getType().isAir()
                && held.getType().isItem()) {

            session.setSelectedMaterialKey(
                    held.getType().getKey().toString()
            );

            session.setRequiredEnchantments(
                    readEnchantments(held)
            );

            player.sendMessage(
                    "§aĐã chọn vật phẩm đang cầm làm mẫu đơn mua."
            );

            if (!session.getRequiredEnchantments().isEmpty()) {
                player.sendMessage(
                        "§dĐơn sẽ yêu cầu đúng các enchantment "
                                + "đang có trên vật phẩm mẫu."
                );
            }

            beginInput(
                    player,
                    OrderMenuSession.Input.QUANTITY,
                    "§eNhập số lượng cần mua."
            );

            return;
        }

        session.setView(
                OrderMenuSession.View.MATERIAL_PICKER
        );
    }

    private Map<String, Integer> readEnchantments(
            ItemStack item
    ) {
        Map<String, Integer> result =
                new LinkedHashMap<>();

        ItemMeta meta = item.getItemMeta();

        if (meta instanceof EnchantmentStorageMeta storageMeta) {
            for (Map.Entry<Enchantment, Integer> entry
                    : storageMeta.getStoredEnchants().entrySet()) {
                result.put(
                        entry.getKey().getKey().toString(),
                        entry.getValue()
                );
            }

            return Map.copyOf(result);
        }

        for (Map.Entry<Enchantment, Integer> entry
                : item.getEnchantments().entrySet()) {
            result.put(
                    entry.getKey().getKey().toString(),
                    entry.getValue()
            );
        }

        return Map.copyOf(result);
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

            session.resetCreation();
            session.setView(OrderMenuSession.View.BOARD);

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
                    Money unitPrice =
                            MoneyParser.parsePositive(message);

                    Math.multiplyExact(
                            (long) session.getQuantity(),
                            unitPrice.getAmount()
                    );

                    session.setUnitPrice(unitPrice);

                    session.setView(
                            OrderMenuSession.View.CONFIRM_CREATE
                    );

                    show(player, session);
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
            player.sendMessage(
                    "§cKhông tìm thấy đơn này."
            );
            show(player, session);
            return;
        }

        if (session.getView()
                == OrderMenuSession.View.MANAGEMENT) {
            handleManagementClick(
                    player,
                    session,
                    order
            );
            return;
        }

        if (!order.isActive()) {
            player.sendMessage(
                    "§cĐơn này không còn hoạt động."
            );
            show(player, session);
            return;
        }

        if (order.getOwnerUuid().equals(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn không thể giao vật phẩm cho đơn của chính mình."
            );
            return;
        }

        ItemStack held = player.getInventory().getItemInMainHand();

        if (held == null || held.getType().isAir()) {
            sendOrderDetails(player, order);
            return;
        }

        /*
         * Nếu đang cầm Shulker và đơn không yêu cầu chính chiếc Shulker,
         * lấy vật phẩm phù hợp ở bên trong và trả lại Shulker rỗng.
         */
        if (isShulkerBox(held)
                && !isShulkerBoxRequirement(order)) {

            if (deliverShulkerContents(player, order, held, session)) {
                return;
            }
        }

        deliverHeldStack(player, order, held, session);
    }

    private void handleManagementClick(
            Player player,
            OrderMenuSession session,
            OrderListing order
    ) {
        if (!order.getOwnerUuid().equals(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn không sở hữu đơn này."
            );
            return;
        }

        if (!order.isActive()) {
            player.sendMessage(
                    "§7Đơn này hiện ở trạng thái: "
                            + order.getStatus().name()
            );
            return;
        }

        UUID playerId = player.getUniqueId();

        UUID previous = pendingClose.put(
                playerId,
                order.getOrderId()
        );

        if (!order.getOrderId().equals(previous)) {
            Bukkit.getScheduler().runTaskLater(
                    plugin,
                    () -> pendingClose.remove(
                            playerId,
                            order.getOrderId()
                    ),
                    100L
            );

            player.sendMessage(
                    "§eNhấn lại đúng đơn trong 5 giây "
                            + "để đóng và hoàn tiền escrow chưa sử dụng."
            );

            return;
        }

        pendingClose.remove(
                playerId,
                order.getOrderId()
        );

        if (service.close(
                playerId,
                order.getOrderId(),
                System.currentTimeMillis()
        )) {
            player.sendMessage(
                    "§aĐã đóng đơn. Phần tiền escrow chưa sử dụng "
                            + "đã được hoàn về tài khoản."
            );
        } else {
            player.sendMessage(
                    "§cKhông thể đóng đơn; "
                            + "có thể đơn đã được cập nhật."
            );
        }

        int count = getOwnOrders(playerId).size();
        int pages = Math.max(
                1,
                (count + OrderMenuRenderer.PAGE_SIZE - 1)
                        / OrderMenuRenderer.PAGE_SIZE
        );

        session.setPage(
                Math.min(session.getPage(), pages - 1)
        );

        show(player, session);
    }

    private void sendOrderDetails(
            Player player,
            OrderListing order
    ) {
        player.sendMessage("§6===== Thông tin đơn mua =====");

        player.sendMessage(
                "§7Người đặt: §f"
                        + playerName(order.getOwnerUuid())
        );

        player.sendMessage(
                "§7Vật phẩm: §f"
                        + OrderMenuItemFactory.displayMaterial(
                                order.getMaterialKey()
                        )
        );

        player.sendMessage(
                "§7Còn cần: §f"
                        + order.getRemainingQuantity()
        );

        player.sendMessage(
                "§7Giá mỗi món: §a"
                        + vn.phuc.pscore.economy.MoneyFormatter.format(
                                order.getUnitPrice()
                        )
        );

        player.sendMessage(
                "§7Thời hạn: §f2 ngày kể từ khi tạo đơn."
        );

        if (!order.getRequiredEnchantments().isEmpty()) {
            player.sendMessage("§dYêu cầu enchantment:");

            order.getRequiredEnchantments().forEach(
                    (key, level) -> player.sendMessage(
                            "§7• §f" + key + " §7cấp §f" + level
                    )
            );
        }

        player.sendMessage(
                "§eCầm vật phẩm đúng yêu cầu ở tay chính "
                        + "rồi nhấn vào đơn để giao."
        );

        player.sendMessage(
                "§7Với Shulker: vật phẩm phù hợp bên trong "
                        + "được giao, Shulker được trả rỗng."
        );
    }

    private void deliverHeldStack(
            Player player,
            OrderListing order,
            ItemStack held,
            OrderMenuSession session
    ) {
        ItemStack original = held.clone();
        OrderDeliveryRecord record = null;

        boolean removalStarted = false;
        boolean itemRemoved = false;

        try {
            OrderDeliveryRequest request =
                    new OrderDeliveryRequest(
                            order.getOrderId(),
                            player.getUniqueId(),
                            order.getRequirement(),
                            original,
                            order.getRemainingQuantity(),
                            System.currentTimeMillis()
                    );

            record = deliveryService.prepare(request);

            if (!deliveryService.markRemovalStarted(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                throw new IllegalStateException(
                        "Không thể khóa giao dịch giao hàng."
                );
            }

            removalStarted = true;

            int remaining = original.getAmount()
                    - record.getAcceptedAmount();

            if (remaining <= 0) {
                player.getInventory().setItemInMainHand(
                        new ItemStack(Material.AIR)
                );
            } else {
                ItemStack updated = original.clone();
                updated.setAmount(remaining);

                player.getInventory().setItemInMainHand(updated);
            }

            if (!deliveryService.markItemRemoved(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                player.getInventory().setItemInMainHand(
                        original
                );

                deliveryService.requireReview(
                        record.getDeliveryId(),
                        OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                        "Could not persist the item removal checkpoint.",
                        System.currentTimeMillis()
                );

                throw new IllegalStateException(
                        "Không thể xác nhận trạng thái lấy vật phẩm."
                );
            }

            itemRemoved = true;

            if (!deliveryService.complete(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                player.getInventory().setItemInMainHand(
                        original
                );

                deliveryService.requireReview(
                        record.getDeliveryId(),
                        OrderDeliveryStage.ITEM_REMOVED,
                        "Settlement did not complete.",
                        System.currentTimeMillis()
                );

                throw new IllegalStateException(
                        "Giao dịch cần được đối soát, chưa thanh toán."
                );
            }

            plugin.getSoundService().play(
                    player,
                    SoundCue.ORDER_DELIVERY
            );

            notifyOrderOwner(player, order, record.getAcceptedAmount());

            player.sendMessage(
                    "§aĐã giao thành công §f"
                            + record.getAcceptedAmount()
                            + " §avật phẩm."
            );

            player.sendMessage(
                    "§aĐã nhận §e"
                            + vn.phuc.pscore.economy.MoneyFormatter.format(
                                    Money.of(
                                            Math.multiplyExact(
                                                    order.getUnitPrice()
                                                            .getAmount(),
                                                    record.getAcceptedAmount()
                                            )
                                    )
                            )
                            + "§a."
            );

            show(player, session);

        } catch (RuntimeException exception) {
            if (record != null) {
                OrderDeliveryRecord current =
                        deliveryService.find(
                                record.getDeliveryId()
                        ).orElse(null);

                boolean settled = current != null
                        && current.getStage()
                        == OrderDeliveryStage.SETTLED;

                if (!settled) {
                    player.getInventory().setItemInMainHand(
                            original
                    );

                    if (itemRemoved) {
                        deliveryService.requireReview(
                                record.getDeliveryId(),
                                OrderDeliveryStage.ITEM_REMOVED,
                                exception.getMessage(),
                                System.currentTimeMillis()
                        );
                    } else if (removalStarted) {
                        deliveryService.requireReview(
                                record.getDeliveryId(),
                                OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                                exception.getMessage(),
                                System.currentTimeMillis()
                        );
                    } else {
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
                    "§cKhông thể giao đơn: "
                            + safeMessage(exception)
            );

            show(player, session);
        }
    }

    private boolean deliverShulkerContents(
            Player player,
            OrderListing order,
            ItemStack held,
            OrderMenuSession session
    ) {
        if (!(held.getItemMeta() instanceof BlockStateMeta blockMeta)) {
            return false;
        }

        BlockState state = blockMeta.getBlockState();

        if (!(state instanceof ShulkerBox shulker)) {
            return false;
        }

        ItemStack original = held.clone();

        List<ItemStack> returnedContents = new ArrayList<>();

        int offeredAmount = 0;
        int acceptedAmount = 0;
        int remainingRequired = order.getRemainingQuantity();

        for (ItemStack content : shulker.getInventory().getContents()) {
            if (content == null || content.getType().isAir()) {
                continue;
            }

            if (!matcher.matches(
                    order.getRequirement(),
                    content
            )) {
                returnedContents.add(content.clone());
                continue;
            }

            int amount = content.getAmount();
            offeredAmount = Math.addExact(
                    offeredAmount,
                    amount
            );

            int accepted = Math.min(
                    amount,
                    remainingRequired
            );

            acceptedAmount = Math.addExact(
                    acceptedAmount,
                    accepted
            );

            remainingRequired -= accepted;

            int surplus = amount - accepted;

            if (surplus > 0) {
                ItemStack leftover = content.clone();
                leftover.setAmount(surplus);
                returnedContents.add(leftover);
            }
        }

        if (acceptedAmount <= 0) {
            return false;
        }

        OrderDeliveryRecord record = null;
        boolean removalStarted = false;
        boolean itemRemoved = false;

        try {
            record = deliveryService.prepareCustom(
                    order.getOrderId(),
                    player.getUniqueId(),
                    original,
                    offeredAmount,
                    acceptedAmount,
                    System.currentTimeMillis()
            );

            if (!deliveryService.markRemovalStarted(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                throw new IllegalStateException(
                        "Không thể khóa giao dịch giao Shulker."
                );
            }

            removalStarted = true;

            int boxAmount = original.getAmount();

            if (boxAmount <= 1) {
                player.getInventory().setItemInMainHand(
                        new ItemStack(Material.AIR)
                );
            } else {
                ItemStack remainingBoxes = original.clone();
                remainingBoxes.setAmount(boxAmount - 1);

                player.getInventory().setItemInMainHand(
                        remainingBoxes
                );
            }

            if (!deliveryService.markItemRemoved(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                player.getInventory().setItemInMainHand(original);

                deliveryService.requireReview(
                        record.getDeliveryId(),
                        OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                        "Could not save Shulker removal checkpoint.",
                        System.currentTimeMillis()
                );

                throw new IllegalStateException(
                        "Không thể xác nhận đã lấy Shulker."
                );
            }

            itemRemoved = true;

            if (!deliveryService.complete(
                    record.getDeliveryId(),
                    System.currentTimeMillis()
            )) {
                player.getInventory().setItemInMainHand(original);

                deliveryService.requireReview(
                        record.getDeliveryId(),
                        OrderDeliveryStage.ITEM_REMOVED,
                        "Shulker delivery settlement failed.",
                        System.currentTimeMillis()
                );

                throw new IllegalStateException(
                        "Giao dịch Shulker cần được đối soát."
                );
            }

            ItemStack emptyBox = createEmptyShulker(original);
            giveOrDrop(player, emptyBox);

            for (ItemStack leftover : returnedContents) {
                giveOrDrop(player, leftover);
            }

            plugin.getSoundService().play(
                    player,
                    SoundCue.ORDER_DELIVERY
            );

            notifyOrderOwner(player, order, acceptedAmount);

            player.sendMessage(
                    "§aĐã giao §f"
                            + acceptedAmount
                            + " §avật phẩm trong Shulker."
            );

            player.sendMessage(
                    "§aShulker đã được trả lại dưới dạng rỗng."
            );

            player.sendMessage(
                    "§7Vật phẩm không được dùng để giao đơn "
                            + "đã được trả lại vào túi."
            );

            show(player, session);
            return true;

        } catch (RuntimeException exception) {
            if (record != null) {
                OrderDeliveryRecord current =
                        deliveryService.find(
                                record.getDeliveryId()
                        ).orElse(null);

                boolean settled = current != null
                        && current.getStage()
                        == OrderDeliveryStage.SETTLED;

                if (!settled) {
                    player.getInventory().setItemInMainHand(
                            original
                    );

                    if (itemRemoved) {
                        deliveryService.requireReview(
                                record.getDeliveryId(),
                                OrderDeliveryStage.ITEM_REMOVED,
                                exception.getMessage(),
                                System.currentTimeMillis()
                        );
                    } else if (removalStarted) {
                        deliveryService.requireReview(
                                record.getDeliveryId(),
                                OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                                exception.getMessage(),
                                System.currentTimeMillis()
                        );
                    } else {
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
                    "§cKhông thể giao Shulker: "
                            + safeMessage(exception)
            );

            show(player, session);
            return true;
        }
    }

    private ItemStack createEmptyShulker(ItemStack original) {
        ItemStack empty = original.clone();

        if (!(empty.getItemMeta() instanceof BlockStateMeta meta)) {
            return empty;
        }

        BlockState state = meta.getBlockState();

        if (!(state instanceof ShulkerBox shulker)) {
            return empty;
        }

        shulker.getInventory().clear();
        meta.setBlockState(shulker);
        empty.setItemMeta(meta);

        return empty;
    }

    private void giveOrDrop(
            Player player,
            ItemStack item
    ) {
        if (item == null || item.getType().isAir()) {
            return;
        }

        Map<Integer, ItemStack> leftovers =
                player.getInventory().addItem(item.clone());

        leftovers.values().forEach(leftover ->
                player.getWorld().dropItemNaturally(
                        player.getLocation(),
                        leftover
                )
        );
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

    private String playerName(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();

        return name == null || name.isBlank()
                ? uuid.toString()
                : name;
    }

    private void notifyOrderOwner(
            Player deliverer,
            OrderListing order,
            int deliveredAmount
    ) {
        try {
            Player owner = Bukkit.getPlayer(order.getOwnerUuid());
            if (owner == null || !owner.isOnline()
                    || !plugin.getSoundService().isOrderNotificationsEnabled(owner)) {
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
                            + "x " + OrderMenuItemFactory.displayMaterial(
                                    order.getMaterialKey()
                            ) + " §7cho đơn mua của bạn."
            );
            owner.sendMessage(
                    "§7Số tiền đã thanh toán: §e"
                            + vn.phuc.pscore.economy.MoneyFormatter.format(
                                    Money.of(total)
                            )
            );
            plugin.getSoundService().play(owner, SoundCue.ORDER_DELIVERY);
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
