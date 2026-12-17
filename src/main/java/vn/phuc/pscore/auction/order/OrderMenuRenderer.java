package vn.phuc.pscore.auction.order;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryRecord;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryService;

import java.util.UUID;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class OrderMenuRenderer {

    public static final int INVENTORY_SIZE = 54;
    public static final int PAGE_SIZE = 28;

    public static final int PREVIOUS_SLOT = 45;
    public static final int CATEGORY_SLOT = 46;
    public static final int SORT_SLOT = 47;
    public static final int SEARCH_SLOT = 48;
    public static final int CREATE_SLOT = 49;
    public static final int MANAGEMENT_SLOT = 50;
    public static final int MANAGEMENT_BACK_SLOT = 51;
    public static final int CLOSE_SLOT = 52;
    public static final int NEXT_SLOT = 53;

    public static final int PICKER_SEARCH_SLOT = 49;
    public static final int PICKER_BACK_SLOT = 52;

    public static final int CONFIRM_SLOT = 30;
    public static final int CANCEL_SLOT = 32;

    private static final List<Integer> CONTENT_SLOTS;

    static {
        List<Integer> slots = new ArrayList<>();

        for (int row = 1; row <= 4; row++) {
            for (int column = 1; column <= 7; column++) {
                slots.add(row * 9 + column);
            }
        }

        CONTENT_SLOTS = Collections.unmodifiableList(slots);
    }

    public static List<Integer> getContentSlots() {
        return CONTENT_SLOTS;
    }

    private final OrderService service;
    private final OrderDeliveryService deliveryService;

    public OrderMenuRenderer(OrderService service) {
        this(service, null);
    }

    public OrderMenuRenderer(
            OrderService service,
            OrderDeliveryService deliveryService
    ) {
        this.service = service;
        this.deliveryService = deliveryService;
    }

    public Inventory render(
            Player player,
            OrderMenuSession session
    ) {
        return render(player, session, List.of());
    }

    public Inventory render(
            Player player,
            OrderMenuSession session,
            List<OrderListing> managementOrders
    ) {
        OrderMenuHolder holder = new OrderMenuHolder(
                player.getUniqueId(),
                session.getView()
        );

        String title = switch (session.getView()) {
            case BOARD -> "§8Đơn mua vật phẩm";
            case MANAGEMENT -> "§8Quản lý đơn mua";
            case MATERIAL_PICKER -> "§8Chọn vật phẩm đặt mua";
            case CONFIRM_CREATE -> "§8Xác nhận tạo đơn";
            case ORDER_DETAIL -> "§8Chi tiết đơn mua";
            case RECEIVE_WAREHOUSE -> "§8Kho nhận hàng";
        };

        Inventory inventory = Bukkit.createInventory(
                holder,
                INVENTORY_SIZE,
                title
        );

        holder.bindInventory(inventory);

        switch (session.getView()) {
            case BOARD ->
                    renderBoard(inventory, holder, session);

            case MANAGEMENT ->
                    renderManagement(
                            inventory,
                            holder,
                            session,
                            managementOrders
                    );

            case MATERIAL_PICKER ->
                    renderMaterialPicker(
                            inventory,
                            holder,
                            session
                    );

            case CONFIRM_CREATE ->
                    renderConfirmation(
                            inventory,
                            holder,
                            session
                    );

            case ORDER_DETAIL ->
                    renderOrderDetail(
                            inventory,
                            holder,
                            session,
                            player
                    );

            case RECEIVE_WAREHOUSE ->
                    renderReceiveWarehouse(
                            inventory,
                            holder,
                            session,
                            player
                    );
        }

        return inventory;
    }

    private void renderBoard(
            Inventory inventory,
            OrderMenuHolder holder,
            OrderMenuSession session
    ) {
        OrderFilter filter = new OrderFilter(
                session.getCategory(),
                session.getSortOrder(),
                session.getSearchQuery()
        );

        OrderPage page = service.getPage(
                filter,
                session.getPage()
        );

        List<Integer> slots = getContentSlots();

        for (int index = 0;
             index < page.getOrders().size();
             index++) {

            int slot = slots.get(index);
            OrderListing order = page.getOrders().get(index);

            inventory.setItem(
                    slot,
                    OrderMenuItemFactory.orderItem(order)
            );

            holder.setOrder(slot, order.getOrderId());
        }

        inventory.setItem(
                4,
                OrderMenuItemFactory.button(
                        Material.GOLD_INGOT,
                        "§6Bảng đơn mua",
                        List.of(
                                "§7Số đơn: §f" + page.getTotalOrders(),
                                "§7Trang: §f" + (page.getPage() + 1),
                                "§7Tìm kiếm: §f"
                                        + emptyAsDash(session.getSearchQuery())
                        )
                )
        );

        renderBoardControls(inventory, holder, session);
    }

    private void renderManagement(
            Inventory inventory,
            OrderMenuHolder holder,
            OrderMenuSession session,
            List<OrderListing> orders
    ) {
        int totalPages = Math.max(
                1,
                (orders.size() + PAGE_SIZE - 1) / PAGE_SIZE
        );

        int pageIndex = Math.min(
                session.getPage(),
                totalPages - 1
        );

        int from = Math.min(
                orders.size(),
                pageIndex * PAGE_SIZE
        );

        int to = Math.min(
                orders.size(),
                from + PAGE_SIZE
        );

        List<Integer> slots = getContentSlots();

        for (int index = from; index < to; index++) {
            OrderListing order = orders.get(index);
            int slot = slots.get(index - from);

            inventory.setItem(
                    slot,
                    OrderMenuItemFactory.orderItem(order)
            );

            holder.setOrder(slot, order.getOrderId());
        }

        inventory.setItem(
                4,
                OrderMenuItemFactory.button(
                        Material.CHEST,
                        "§6Đơn mua của tôi",
                        List.of(
                                "§7Đơn đang hoạt động: §f" + orders.size(),
                                "§7Trang: §f"
                                        + (pageIndex + 1)
                                        + "/" + totalPages,
                                "§eNhấn vào đơn để quản lý và nhận hàng",
                                "§7Có thể đóng đơn trong màn hình chi tiết"
                        )
                )
        );

        setButton(
                inventory,
                holder,
                PREVIOUS_SLOT,
                OrderMenuHolder.Action.PREVIOUS_PAGE,
                Material.ARROW,
                "§eTrang trước",
                List.of()
        );

        setButton(
                inventory,
                holder,
                NEXT_SLOT,
                OrderMenuHolder.Action.NEXT_PAGE,
                Material.ARROW,
                "§eTrang tiếp",
                List.of()
        );

        inventory.setItem(
                MANAGEMENT_BACK_SLOT,
                OrderMenuItemFactory.button(
                        Material.ARROW,
                        "§eQuay lại bảng đơn",
                        List.of()
                )
        );

        holder.setAction(
                MANAGEMENT_BACK_SLOT,
                OrderMenuHolder.Action.BACK_TO_BOARD
        );

        inventory.setItem(
                CLOSE_SLOT,
                OrderMenuItemFactory.button(
                        Material.BARRIER,
                        "§cĐóng",
                        List.of()
                )
        );

        holder.setAction(
                CLOSE_SLOT,
                OrderMenuHolder.Action.CLOSE
        );
    }

    private void renderBoardControls(
            Inventory inventory,
            OrderMenuHolder holder,
            OrderMenuSession session
    ) {
        setButton(
                inventory,
                holder,
                PREVIOUS_SLOT,
                OrderMenuHolder.Action.PREVIOUS_PAGE,
                Material.ARROW,
                "§eTrang trước",
                List.of()
        );

        setButton(
                inventory,
                holder,
                CATEGORY_SLOT,
                OrderMenuHolder.Action.CHANGE_CATEGORY,
                Material.COMPARATOR,
                "§bLoại vật phẩm",
                List.of(
                        "§7Hiện tại: §f"
                                + categoryName(session.getCategory()),
                        "§eNhấn để chuyển loại"
                )
        );

        setButton(
                inventory,
                holder,
                SORT_SLOT,
                OrderMenuHolder.Action.CHANGE_SORT,
                Material.HOPPER,
                "§bSắp xếp",
                List.of(
                        "§7Hiện tại: §f"
                                + sortName(session.getSortOrder()),
                        "§eNhấn để đổi cách sắp xếp"
                )
        );

        setButton(
                inventory,
                holder,
                SEARCH_SLOT,
                OrderMenuHolder.Action.SEARCH,
                Material.OAK_SIGN,
                "§eTìm kiếm",
                List.of(
                        "§7Từ khóa: §f"
                                + emptyAsDash(session.getSearchQuery()),
                        "§eNhấn để nhập tên vật phẩm"
                )
        );

        setButton(
                inventory,
                holder,
                CREATE_SLOT,
                OrderMenuHolder.Action.CREATE_ORDER,
                Material.EMERALD,
                "§aTạo đơn mua",
                List.of(
                        "§7Chọn vật phẩm, số lượng",
                        "§7và giá cho mỗi món"
                )
        );

        setButton(
                inventory,
                holder,
                MANAGEMENT_SLOT,
                OrderMenuHolder.Action.OPEN_MANAGEMENT,
                Material.CHEST,
                "§6Quản lý đơn",
                List.of("§7Xem và đóng đơn của bạn")
        );

        setButton(
                inventory,
                holder,
                CLOSE_SLOT,
                OrderMenuHolder.Action.CLOSE,
                Material.BARRIER,
                "§cĐóng",
                List.of()
        );

        setButton(
                inventory,
                holder,
                NEXT_SLOT,
                OrderMenuHolder.Action.NEXT_PAGE,
                Material.ARROW,
                "§eTrang tiếp",
                List.of()
        );
    }

    private void renderMaterialPicker(
            Inventory inventory,
            OrderMenuHolder holder,
            OrderMenuSession session
    ) {
        List<Material> materials = getPickerMaterials(
                session.getMaterialQuery()
        );

        int from = Math.min(
                materials.size(),
                session.getPickerPage() * PAGE_SIZE
        );

        int to = Math.min(
                materials.size(),
                from + PAGE_SIZE
        );

        List<Integer> slots = getContentSlots();

        for (int index = from; index < to; index++) {
            Material material = materials.get(index);
            int slot = slots.get(index - from);

            inventory.setItem(
                    slot,
                    OrderMenuItemFactory.materialItem(material)
            );

            holder.setMaterial(
                    slot,
                    "minecraft:"
                            + material.name().toLowerCase(Locale.ROOT)
            );
        }

        inventory.setItem(
                4,
                OrderMenuItemFactory.button(
                        Material.EMERALD,
                        "§aChọn vật phẩm",
                        List.of(
                                "§7Kết quả: §f" + materials.size(),
                                "§7Tìm: §f"
                                        + emptyAsDash(
                                                session.getMaterialQuery()
                                        )
                        )
                )
        );

        setButton(
                inventory,
                holder,
                PREVIOUS_SLOT,
                OrderMenuHolder.Action.PREVIOUS_PAGE,
                Material.ARROW,
                "§eTrang trước",
                List.of()
        );

        setButton(
                inventory,
                holder,
                PICKER_SEARCH_SLOT,
                OrderMenuHolder.Action.SEARCH_MATERIAL,
                Material.OAK_SIGN,
                "§eTìm vật phẩm",
                List.of(
                        "§7Có thể nhập tiếng Việt hoặc tiếng Anh"
                )
        );

        setButton(
                inventory,
                holder,
                PICKER_BACK_SLOT,
                OrderMenuHolder.Action.CANCEL_CREATE,
                Material.BARRIER,
                "§cHủy",
                List.of("§7Quay lại bảng đơn")
        );

        setButton(
                inventory,
                holder,
                NEXT_SLOT,
                OrderMenuHolder.Action.NEXT_PAGE,
                Material.ARROW,
                "§eTrang tiếp",
                List.of()
        );
    }

    private void renderConfirmation(
            Inventory inventory,
            OrderMenuHolder holder,
            OrderMenuSession session
    ) {
        inventory.setItem(
                13,
                OrderMenuItemFactory.resolveItem(
                        session.getSelectedMaterialKey()
                )
        );

        long total = Math.multiplyExact(
                (long) session.getQuantity(),
                session.getUnitPrice().getAmount()
        );

        inventory.setItem(
                15,
                OrderMenuItemFactory.button(
                        Material.PAPER,
                        "§eThông tin đơn mua",
                        List.of(
                                "§7Vật phẩm: §f"
                                        + OrderMenuItemFactory.displayMaterial(
                                                session.getSelectedMaterialKey()
                                        ),
                                "§7Số lượng: §f" + session.getQuantity(),
                                "§7Giá/món: §a"
                                        + MoneyFormatter.format(
                                                session.getUnitPrice()
                                        ),
                                "§7Tổng tiền: §6"
                                        + MoneyFormatter.format(Money.of(total))
                        )
                )
        );

        setButton(
                inventory,
                holder,
                CONFIRM_SLOT,
                OrderMenuHolder.Action.CONFIRM_CREATE,
                Material.GREEN_STAINED_GLASS_PANE,
                "§aXác nhận tạo đơn",
                List.of("§7Tiền sẽ được giữ trong escrow")
        );

        setButton(
                inventory,
                holder,
                CANCEL_SLOT,
                OrderMenuHolder.Action.CANCEL_CREATE,
                Material.BARRIER,
                "§cHủy",
                List.of()
        );
    }

    private void renderOrderDetail(
            Inventory inventory,
            OrderMenuHolder holder,
            OrderMenuSession session,
            Player player
    ) {
        UUID orderId = session.getSelectedOrderId();
        OrderListing order = orderId == null
                ? null
                : service.find(orderId).orElse(null);

        if (order == null) {
            inventory.setItem(
                    22,
                    OrderMenuItemFactory.button(
                            Material.BARRIER,
                            "§cKhông tìm thấy đơn",
                            List.of("§7Đơn có thể đã bị xóa.")
                    )
            );

            setButton(
                    inventory,
                    holder,
                    49,
                    OrderMenuHolder.Action.BACK_TO_BOARD,
                    Material.ARROW,
                    "§eQuay lại",
                    List.of()
            );

            return;
        }

        inventory.setItem(
                13,
                OrderMenuItemFactory.orderItem(order)
        );

        boolean owner = order.getOwnerUuid().equals(
                player.getUniqueId()
        );

        inventory.setItem(
                4,
                OrderMenuItemFactory.button(
                        Material.PAPER,
                        owner ? "§6Quản lý đơn của bạn" : "§6Chi tiết đơn mua",
                        List.of(
                                "§7Người đặt: §f" + offlineName(order.getOwnerUuid()),
                                "§7Vật phẩm: §f"
                                        + OrderMenuItemFactory.displayMaterial(
                                                order.getMaterialKey()
                                        ),
                                "§7Đã giao: §f" + order.getDeliveredQuantity(),
                                "§7Còn thiếu: §f" + order.getRemainingQuantity(),
                                "§7Giá/món: §a"
                                        + MoneyFormatter.format(order.getUnitPrice()),
                                "§7Trạng thái: §f" + order.getStatus().name()
                        )
                )
        );

        if (owner) {
            setButton(
                    inventory,
                    holder,
                    29,
                    OrderMenuHolder.Action.OPEN_RECEIVE_WAREHOUSE,
                    Material.CHEST,
                    "§aKho nhận hàng",
                    List.of(
                            "§7Nhận những vật phẩm đã giao vào đơn này.",
                            "§7Túi đầy thì phần còn lại vẫn ở trong đơn."
                    )
            );

            if (order.isActive()) {
                setButton(
                        inventory,
                        holder,
                        31,
                        OrderMenuHolder.Action.CLOSE_ORDER,
                        Material.BARRIER,
                        "§cĐóng đơn",
                        List.of(
                                "§7Hoàn lại phần tiền escrow chưa sử dụng.",
                                "§eNhấn để xác nhận đóng đơn."
                        )
                );
            }
        } else if (order.isActive()) {
            setButton(
                    inventory,
                    holder,
                    29,
                    OrderMenuHolder.Action.DELIVER_ALL,
                    Material.HOPPER,
                    "§aGiao tất cả vật phẩm phù hợp",
                    List.of(
                            "§7Quét túi đồ và tự lấy đúng vật phẩm của đơn.",
                            "§7Không lấy quá số lượng còn thiếu.",
                            "§eNhấn để giao tối đa."
                    )
            );

            setButton(
                    inventory,
                    holder,
                    31,
                    OrderMenuHolder.Action.DELIVER_AMOUNT,
                    Material.WRITABLE_BOOK,
                    "§eNhập số lượng muốn giao",
                    List.of(
                            "§7Tự lấy vật phẩm phù hợp trong túi đồ.",
                            "§7Vật phẩm dư vẫn nằm trong túi."
                    )
            );
        } else {
            inventory.setItem(
                    30,
                    OrderMenuItemFactory.button(
                            Material.BARRIER,
                            "§cĐơn không còn nhận giao",
                            List.of()
                    )
            );
        }

        setButton(
                inventory,
                holder,
                49,
                OrderMenuHolder.Action.BACK_TO_BOARD,
                Material.ARROW,
                session.getReturnView() == OrderMenuSession.View.MANAGEMENT
                        ? "§eQuay lại quản lý đơn"
                        : "§eQuay lại bảng đơn",
                List.of()
        );

        setButton(
                inventory,
                holder,
                53,
                OrderMenuHolder.Action.CLOSE,
                Material.BARRIER,
                "§cĐóng",
                List.of()
        );
    }

    private void renderReceiveWarehouse(
            Inventory inventory,
            OrderMenuHolder holder,
            OrderMenuSession session,
            Player player
    ) {
        UUID orderId = session.getSelectedOrderId();
        OrderListing order = orderId == null
                ? null
                : service.find(orderId).orElse(null);

        if (order == null
                || !order.getOwnerUuid().equals(player.getUniqueId())) {
            inventory.setItem(
                    22,
                    OrderMenuItemFactory.button(
                            Material.BARRIER,
                            "§cKhông có quyền truy cập kho",
                            List.of()
                    )
            );

            setButton(
                    inventory,
                    holder,
                    51,
                    OrderMenuHolder.Action.BACK_TO_ORDER_DETAIL,
                    Material.ARROW,
                    "§eQuay lại",
                    List.of()
            );

            return;
        }

        List<OrderDeliveryRecord> records = deliveryService == null
                ? List.of()
                : deliveryService.findClaimableByOwner(
                        player.getUniqueId(),
                        orderId
                );

        int totalUnclaimed = records.stream()
                .mapToInt(OrderDeliveryRecord::getUnclaimedAmount)
                .sum();

        inventory.setItem(
                4,
                OrderMenuItemFactory.button(
                        Material.CHEST,
                        "§6Kho nhận hàng của đơn",
                        List.of(
                                "§7Vật phẩm: §f"
                                        + OrderMenuItemFactory.displayMaterial(
                                                order.getMaterialKey()
                                        ),
                                "§7Delivery chờ nhận: §f" + records.size(),
                                "§7Tổng còn trong kho: §f" + totalUnclaimed,
                                "§eChuột trái: lấy tối đa có thể",
                                "§eChuột phải: nhập số lượng muốn lấy"
                        )
                )
        );

        int totalPages = Math.max(
                1,
                (records.size() + PAGE_SIZE - 1) / PAGE_SIZE
        );

        int pageIndex = Math.min(
                session.getPage(),
                totalPages - 1
        );

        int from = Math.min(
                records.size(),
                pageIndex * PAGE_SIZE
        );

        int to = Math.min(
                records.size(),
                from + PAGE_SIZE
        );

        List<Integer> slots = getContentSlots();

        for (int index = from; index < to; index++) {
            OrderDeliveryRecord record = records.get(index);
            int slot = slots.get(index - from);

            List<ItemStack> preview = deliveryService.getClaimPreview(record);

            ItemStack icon = preview.isEmpty()
                    ? new ItemStack(Material.BARRIER)
                    : preview.get(0).clone();

            var meta = icon.getItemMeta();

            if (meta != null) {
                meta.lore(List.of(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                                .deserialize(
                                        "§7Người giao: §f"
                                                + offlineName(record.getSupplierUuid())
                                ),
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                                .deserialize(
                                        "§7Đã nhận: §f"
                                                + record.getClaimedAmount()
                                                + "§7/§f"
                                                + record.getAcceptedAmount()
                                ),
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                                .deserialize(
                                        "§7Còn trong kho: §a"
                                                + record.getUnclaimedAmount()
                                ),
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                                .deserialize("§eNhấn để lấy hàng")
                ));

                icon.setItemMeta(meta);
            }

            inventory.setItem(slot, icon);
            holder.setDelivery(slot, record.getDeliveryId());
        }

        if (records.isEmpty()) {
            inventory.setItem(
                    22,
                    OrderMenuItemFactory.button(
                            Material.BARREL,
                            "§7Kho đang trống",
                            List.of(
                                    "§7Khi có người giao hàng, vật phẩm sẽ hiện ở đây."
                            )
                    )
            );
        }

        setButton(
                inventory,
                holder,
                48,
                OrderMenuHolder.Action.CLAIM_ALL,
                Material.CHEST_MINECART,
                "§aLấy tất cả",
                List.of(
                        "§7Lấy tối đa số vật phẩm túi đồ còn chứa được.",
                        "§7Phần chưa lấy vẫn nằm trong kho đơn."
                )
        );

        setButton(
                inventory,
                holder,
                50,
                OrderMenuHolder.Action.CLAIM_AMOUNT,
                Material.WRITABLE_BOOK,
                "§eLấy theo số lượng",
                List.of(
                        "§7Nhập số lượng muốn lấy khỏi kho đơn.",
                        "§7Phần còn lại vẫn được giữ nguyên."
                )
        );

        setButton(
                inventory,
                holder,
                45,
                OrderMenuHolder.Action.PREVIOUS_PAGE,
                Material.ARROW,
                "§eTrang trước",
                List.of()
        );

        inventory.setItem(
                46,
                OrderMenuItemFactory.button(
                        Material.PAPER,
                        "§fTrang " + (pageIndex + 1) + "/" + totalPages,
                        List.of(
                                "§7Tổng lượt giao đang chờ: §f" + records.size()
                        )
                )
        );

        setButton(
                inventory,
                holder,
                51,
                OrderMenuHolder.Action.BACK_TO_ORDER_DETAIL,
                Material.ARROW,
                "§eQuay lại đơn",
                List.of()
        );

        setButton(
                inventory,
                holder,
                52,
                OrderMenuHolder.Action.CLOSE,
                Material.BARRIER,
                "§cĐóng",
                List.of()
        );

        setButton(
                inventory,
                holder,
                53,
                OrderMenuHolder.Action.NEXT_PAGE,
                Material.ARROW,
                "§eTrang tiếp",
                List.of()
        );
    }

    private String offlineName(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name == null || name.isBlank()
                ? uuid.toString().substring(0, 8)
                : name;
    }

    private List<Material> getPickerMaterials(String query) {
        String normalized = query == null
                ? ""
                : query.trim().toLowerCase(Locale.ROOT)
                        .replace(' ', '_');

        List<Material> materials = new ArrayList<>();

        for (Material material : Material.values()) {
            if (!material.isItem() || material.isAir()) {
                continue;
            }

            String name = material.name().toLowerCase(Locale.ROOT);

            if (normalized.isEmpty() || name.contains(normalized)) {
                materials.add(material);
            }
        }

        materials.sort(Comparator.comparing(Material::name));
        return materials;
    }

    private void setButton(
            Inventory inventory,
            OrderMenuHolder holder,
            int slot,
            OrderMenuHolder.Action action,
            Material material,
            String name,
            List<String> lore
    ) {
        inventory.setItem(
                slot,
                OrderMenuItemFactory.button(material, name, lore)
        );

        holder.setAction(slot, action);
    }

    private String categoryName(OrderCategory category) {
        return switch (category) {
            case ALL -> "Tất cả";
            case BLOCK -> "Block";
            case ORE -> "Quặng";
            case TOOL -> "Công cụ";
            case OTHER -> "Khác";
        };
    }

    private String sortName(OrderSortOrder sort) {
        return switch (sort) {
            case HIGHEST_UNIT_PRICE -> "Giá mỗi món cao nhất";
            case MOST_REMAINING -> "Số lượng còn nhiều nhất";
            case NEWEST -> "Mới tạo";
            case MOST_DELIVERED -> "Được giao nhiều nhất";
        };
    }

    private String emptyAsDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
                                           }
