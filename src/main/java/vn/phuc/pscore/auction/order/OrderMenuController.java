package vn.phuc.pscore.auction.order;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyParser;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class OrderMenuController implements Listener {

    private final PSCore plugin;
    private final OrderService service;
    private final OrderMenuRenderer renderer;

    private final Map<UUID, OrderMenuSession> sessions =
            new ConcurrentHashMap<>();

    private final Map<UUID, OrderMenuSession.Input> pendingInputs =
            new ConcurrentHashMap<>();

    private final Map<UUID, UUID> pendingClose =
            new ConcurrentHashMap<>();

    public OrderMenuController(
            PSCore plugin,
            OrderService service
    ) {
        this.plugin = plugin;
        this.service = service;
        this.renderer = new OrderMenuRenderer(service);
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
            inventory = renderer.render(
                    player,
                    session,
                    getOwnActiveOrders(player.getUniqueId())
            );
        } else {
            inventory = renderer.render(player, session);
        }

        player.openInventory(inventory);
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

        OrderMenuSession session =
                sessions.get(player.getUniqueId());

        if (session == null) {
            return;
        }

        int slot = event.getRawSlot();

        Optional<OrderMenuHolder.Action> optionalAction =
                holder.getAction(slot);

        if (optionalAction.isEmpty()) {
            return;
        }

        handleAction(
                player,
                session,
                holder,
                slot,
                optionalAction.get()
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

                    int total = getOwnActiveOrders(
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

            case CREATE_ORDER -> {
                session.resetCreation();
                session.setMaterialQuery("");
                session.setView(
                        OrderMenuSession.View.MATERIAL_PICKER
                );
            }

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

    private void beginInput(
            Player player,
            OrderMenuSession.Input input,
            String prompt
    ) {
        pendingInputs.put(player.getUniqueId(), input);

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

        OrderMenuSession session =
                sessions.get(player.getUniqueId());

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

                    // Kiểm tra tràn số trước khi mở xác nhận.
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
                    session.getUnitPrice()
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

            show(player, session);

        } catch (RuntimeException exception) {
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

        if (order == null || !order.isActive()) {
            player.sendMessage(
                    "§cĐơn này không còn hoạt động."
            );

            show(player, session);
            return;
        }

        if (session.getView()
                == OrderMenuSession.View.MANAGEMENT) {

            if (!order.getOwnerUuid().equals(player.getUniqueId())) {
                player.sendMessage(
                        "§cBạn không sở hữu đơn này."
                );
                return;
            }

            UUID previous = pendingClose.put(
                    player.getUniqueId(),
                    orderId
            );

            if (!orderId.equals(previous)) {
                Bukkit.getScheduler().runTaskLater(
                        plugin,
                        () -> pendingClose.remove(
                                player.getUniqueId(),
                                orderId
                        ),
                        100L
                );

                player.sendMessage(
                        "§eNhấn lại đúng đơn trong 5 giây "
                                + "để đóng và hoàn tiền chưa sử dụng."
                );

                return;
            }

            pendingClose.remove(
                    player.getUniqueId(),
                    orderId
            );

            if (service.close(
                    player.getUniqueId(),
                    orderId,
                    System.currentTimeMillis()
            )) {
                player.sendMessage(
                        "§aĐã đóng đơn. Tiền còn lại trong "
                                + "escrow đã được hoàn."
                );
            } else {
                player.sendMessage(
                        "§cKhông thể đóng đơn; "
                                + "có thể đơn đã được cập nhật."
                );
            }

            int remaining = getOwnActiveOrders(
                    player.getUniqueId()
            ).size();

            int pages = Math.max(
                    1,
                    (remaining + OrderMenuRenderer.PAGE_SIZE - 1)
                            / OrderMenuRenderer.PAGE_SIZE
            );

            session.setPage(
                    Math.min(session.getPage(), pages - 1)
            );

            show(player, session);
            return;
        }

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

        player.sendMessage(
                "§7Bàn giao vật phẩm sẽ được bật sau khi "
                        + "hoàn thiện escrow giao hàng ở Batch 12."
        );
    }

    private List<OrderListing> getOwnActiveOrders(UUID ownerUuid) {
        OrderFilter filter = new OrderFilter(
                OrderCategory.ALL,
                OrderSortOrder.NEWEST,
                ""
        );

        OrderPage first = service.getPage(filter, 0);

        int pages = Math.max(
                1,
                (first.getTotalOrders()
                        + OrderMenuRenderer.PAGE_SIZE - 1)
                        / OrderMenuRenderer.PAGE_SIZE
        );

        List<OrderListing> own = new ArrayList<>();

        for (int pageIndex = 0; pageIndex < pages; pageIndex++) {
            OrderPage page = pageIndex == 0
                    ? first
                    : service.getPage(filter, pageIndex);

            for (OrderListing order : page.getOrders()) {
                if (order.getOwnerUuid().equals(ownerUuid)) {
                    own.add(order);
                }
            }
        }

        own.sort(
                Comparator.comparingLong(
                        OrderListing::getCreatedAt
                ).reversed()
        );

        return List.copyOf(own);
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

    private List<org.bukkit.Material> getPickerMaterials(
            String query
    ) {
        String normalized = query == null
                ? ""
                : query.toLowerCase(Locale.ROOT)
                        .replace(' ', '_');

        List<org.bukkit.Material> result = new ArrayList<>();

        for (org.bukkit.Material material
                : org.bukkit.Material.values()) {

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
                Comparator.comparing(
                        org.bukkit.Material::name
                )
        );

        return result;
    }

    private String normalizeOrderSearch(String query) {
        if (query == null || query.isBlank()) {
            return "";
        }

        String normalized = normalizePickerSearch(query);

        org.bukkit.Material exact =
                org.bukkit.Material.matchMaterial(normalized);

        if (exact != null && exact.isItem()) {
            return "minecraft:"
                    + exact.name().toLowerCase(Locale.ROOT);
        }

        String candidate = normalized.replace(
                "minecraft:",
                ""
        );

        // Giữ nguyên tìm kiếm một phần để tìm được nhiều kết quả.
        boolean hasPartialMatch = false;

        for (org.bukkit.Material material
                : org.bukkit.Material.values()) {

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

        for (org.bukkit.Material material
                : org.bukkit.Material.values()) {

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

    private int levenshtein(String left, String right) {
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

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? "lỗi không xác định"
                : message;
    }
        }
