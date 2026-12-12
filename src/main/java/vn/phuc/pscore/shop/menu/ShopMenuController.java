package vn.phuc.pscore.shop.menu;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.economy.TransactionType;
import vn.phuc.pscore.shop.ShopCategory;
import vn.phuc.pscore.shop.ShopHistoryRepository;
import vn.phuc.pscore.shop.ShopProduct;
import vn.phuc.pscore.shop.ShopProductCatalog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Compact 27-slot Shop GUI with fixed 9-item category pages. */
public final class ShopMenuController implements Listener {

    private static final int INVENTORY_SIZE = 27;
    private static final int PAGE_SIZE = 9;
    private static final int MAX_AMOUNT = 2304;

    private static final int[] CATEGORY_SLOTS = {
            10, 12, 14, 16, 22
    };

    private static final int[] PRODUCT_SLOTS = {
            9, 10, 11, 12, 13, 14, 15, 16, 17
    };

    private final ShopProductCatalog catalog;
    private final EconomyService economy;
    private final ShopHistoryRepository history;

    private final Map<UUID, ShopMenuHolder> sessions =
            new ConcurrentHashMap<>();

    private final Map<UUID, BlockState> pendingSigns =
            new ConcurrentHashMap<>();

    public ShopMenuController(
            ShopProductCatalog catalog,
            EconomyService economy,
            ShopHistoryRepository history
    ) {
        this.catalog = catalog;
        this.economy = economy;
        this.history = history;
    }

    public void open(Player player) {
        economy.getOrCreateAccount(
                player.getUniqueId(),
                player.getName()
        );

        showCategories(player);
    }

    private void showCategories(Player player) {
        ShopMenuHolder holder = new ShopMenuHolder(
                player.getUniqueId(),
                ShopMenuHolder.Screen.CATEGORIES
        );

        Inventory inventory = createInventory(
                holder,
                "§8PS-Smp §7» §aShop"
        );

        fill(inventory);

        ShopCategory[] categories = ShopCategory.values();

        for (int index = 0; index < categories.length; index++) {
            ShopCategory category = categories[index];
            boolean comingSoon = category == ShopCategory.COMING_SOON;

            put(
                    inventory,
                    holder,
                    CATEGORY_SLOTS[index],
                    item(
                            category.getIcon(),
                            comingSoon
                                    ? "§c§l" + category.getDisplayName()
                                    : "§a" + category.getDisplayName(),
                            comingSoon
                                    ? "§7Danh mục sẽ được mở trong bản cập nhật sau."
                                    : "§7Nhấn để xem vật phẩm.",
                            comingSoon
                                    ? "§cChưa khả dụng."
                                    : "§eNhấn để mở danh mục."
                    ),
                    ShopMenuHolder.Action.CATEGORY
            );
        }

        put(
                inventory,
                holder,
                4,
                item(
                        Material.WRITABLE_BOOK,
                        "§b§lPS-SMP SHOP",
                        "§7Mua vật phẩm theo danh mục.",
                        "§7Giá mua được tính theo bảng giá server.",
                        "§8Chọn một danh mục để bắt đầu."
                ),
                null
        );

        put(
                inventory,
                holder,
                26,
                item(
                        Material.BOOK,
                        "§eLịch sử mua",
                        "§7Xem giao dịch gần đây"
                ),
                ShopMenuHolder.Action.HISTORY
        );

        player.openInventory(inventory);
    }

    private void showComingSoon(Player player) {
        ShopMenuHolder holder = new ShopMenuHolder(
                player.getUniqueId(),
                ShopMenuHolder.Screen.COMING_SOON
        );

        Inventory inventory = createInventory(
                holder,
                "§8Shop §7» §cSắp có"
        );

        fill(inventory);

        put(
                inventory,
                holder,
                13,
                item(
                        Material.BARRIER,
                        "§c§lSẮP CÓ",
                        "§7Danh mục này chưa mở bán.",
                        "§7Tính năng sẽ được cập nhật sau.",
                        "§8Cảm ơn bạn đã chờ đợi!"
                ),
                null
        );

        put(
                inventory,
                holder,
                18,
                item(
                        Material.OAK_DOOR,
                        "§eQuay lại",
                        "§7Trở về danh mục Shop."
                ),
                ShopMenuHolder.Action.BACK
        );

        player.openInventory(inventory);
    }

    private void showProducts(
            Player player,
            ShopMenuHolder previous
    ) {
        ShopCategory category = ShopCategory.valueOf(
                previous.category()
        );

        if (category == ShopCategory.COMING_SOON) {
            showComingSoon(player);
            return;
        }

        List<ShopProduct> products = catalog.get(category);

        int maxPage = Math.max(
                0,
                (products.size() - 1) / PAGE_SIZE
        );

        int page = Math.min(previous.page(), maxPage);

        ShopMenuHolder holder = new ShopMenuHolder(
                player.getUniqueId(),
                ShopMenuHolder.Screen.PRODUCTS
        );

        holder.category(category.name());
        holder.page(page);

        Inventory inventory = createInventory(
                holder,
                "§8Shop §7» §f" + category.getDisplayName()
        );

        fill(inventory);

        int start = page * PAGE_SIZE;
        int end = Math.min(products.size(), start + PAGE_SIZE);

        if (products.isEmpty()) {
            put(
                    inventory,
                    holder,
                    13,
                    item(
                            Material.BARRIER,
                            "§cChưa có vật phẩm",
                            "§7Danh mục này chưa có món nào được cấu hình.",
                            "§7Hãy quay lại sau."
                    ),
                    null
            );
        }

        for (int index = start; index < end; index++) {
            ShopProduct product = products.get(index);
            int slot = PRODUCT_SLOTS[index - start];

            put(
                    inventory,
                    holder,
                    slot,
                    item(
                            product.getMaterial(),
                            "§f" + product.getDisplayName(),
                            "§7Giá mua: §e"
                                    + MoneyFormatter.format(
                                            product.getBuyPrice()
                                    ),
                            "§7Giá bán lại: §f"
                                    + MoneyFormatter.format(
                                            product.getSellPrice()
                                    ),
                            "§aNhấn để chọn"
                    ),
                    ShopMenuHolder.Action.PRODUCT
            );
        }

        put(
                inventory,
                holder,
                18,
                item(
                        Material.OAK_DOOR,
                        "§eQuay lại",
                        "§7Danh mục Shop"
                ),
                ShopMenuHolder.Action.BACK
        );

        if (page > 0) {
            put(
                    inventory,
                    holder,
                    20,
                    item(
                            Material.SPECTRAL_ARROW,
                            "§eTrang trước",
                            ""
                    ),
                    ShopMenuHolder.Action.PREVIOUS
            );
        }

        if (page < maxPage) {
            put(
                    inventory,
                    holder,
                    24,
                    item(
                            Material.SPECTRAL_ARROW,
                            "§eTrang sau",
                            ""
                    ),
                    ShopMenuHolder.Action.NEXT
            );
        }

        if (!products.isEmpty()) {
            put(
                    inventory,
                    holder,
                    22,
                    item(
                            Material.PAPER,
                            "§fTrang " + (page + 1) + "/" + (maxPage + 1),
                            "§7Có " + products.size() + " vật phẩm trong danh mục."
                    ),
                    null
            );
        }

        player.openInventory(inventory);
    }

    private void showDetail(
            Player player,
            ShopMenuHolder previous
    ) {
        ShopProduct product = find(
                previous.material(),
                ShopCategory.valueOf(previous.category())
        );

        if (product == null) {
            player.sendMessage(
                    "§cVật phẩm này hiện không có trong Shop."
            );
            showCategories(player);
            return;
        }

        ShopMenuHolder holder = new ShopMenuHolder(
                player.getUniqueId(),
                ShopMenuHolder.Screen.DETAIL
        );

        copySelection(previous, holder);

        Inventory inventory = createInventory(
                holder,
                "§8Shop §7» §fChọn số lượng"
        );

        fill(inventory);

        put(
                inventory,
                holder,
                13,
                item(
                        product.getMaterial(),
                        "§f" + product.getDisplayName(),
                        "§7Đơn giá: §e"
                                + MoneyFormatter.format(
                                        product.getBuyPrice()
                                ),
                        "§7Số lượng: §f" + holder.amount(),
                        "§7Tạm tính: §6"
                                + MoneyFormatter.format(
                                        total(product, holder.amount())
                                )
                ),
                null
        );

        put(inventory, holder, 10,
                item(Material.RED_CONCRETE, "§c-64", ""),
                ShopMenuHolder.Action.MINUS_64);

        put(inventory, holder, 11,
                item(Material.RED_CONCRETE, "§c-10", ""),
                ShopMenuHolder.Action.MINUS_10);

        put(inventory, holder, 12,
                item(Material.RED_CONCRETE, "§c-1", ""),
                ShopMenuHolder.Action.MINUS_1);

        put(inventory, holder, 14,
                item(Material.LIME_CONCRETE, "§a+1", ""),
                ShopMenuHolder.Action.PLUS_1);

        put(inventory, holder, 15,
                item(Material.LIME_CONCRETE, "§a+10", ""),
                ShopMenuHolder.Action.PLUS_10);

        put(inventory, holder, 16,
                item(Material.LIME_CONCRETE, "§a+64", ""),
                ShopMenuHolder.Action.PLUS_64);

        put(inventory, holder, 18,
                item(Material.OAK_DOOR, "§eQuay lại", ""),
                ShopMenuHolder.Action.BACK);

        put(inventory, holder, 22,
                item(
                        Material.OAK_SIGN,
                        "§eNhập số lượng",
                        "§7Nhập từ 1 đến 2304"
                ),
                ShopMenuHolder.Action.SIGN);

        put(inventory, holder, 26,
                item(
                        Material.LIME_STAINED_GLASS_PANE,
                        "§aTiếp tục",
                        "§7Xem xác nhận mua"
                ),
                ShopMenuHolder.Action.CONFIRM);

        player.openInventory(inventory);
    }

    private void showConfirm(
            Player player,
            ShopMenuHolder previous
    ) {
        ShopProduct product = find(
                previous.material(),
                ShopCategory.valueOf(previous.category())
        );

        if (product == null) {
            showCategories(player);
            return;
        }

        ShopMenuHolder holder = new ShopMenuHolder(
                player.getUniqueId(),
                ShopMenuHolder.Screen.CONFIRM
        );

        copySelection(previous, holder);

        Money cost = total(product, holder.amount());

        Inventory inventory = createInventory(
                holder,
                "§8Xác nhận mua hàng"
        );

        fill(inventory);

        put(
                inventory,
                holder,
                13,
                item(
                        product.getMaterial(),
                        "§f" + product.getDisplayName(),
                        "§7Số lượng: §f" + holder.amount(),
                        "§7Đơn giá: §e"
                                + MoneyFormatter.format(
                                        product.getBuyPrice()
                                ),
                        "§7Tổng: §6" + MoneyFormatter.format(cost),
                        "§7Số dư: §f"
                                + MoneyFormatter.format(
                                        economy.getBalance(
                                                player.getUniqueId()
                                        )
                                )
                ),
                null
        );

        put(
                inventory,
                holder,
                11,
                item(
                        Material.LIME_STAINED_GLASS_PANE,
                        "§aXÁC NHẬN MUA",
                        "§7Thanh toán và nhận vật phẩm"
                ),
                ShopMenuHolder.Action.CONFIRM
        );

        put(
                inventory,
                holder,
                15,
                item(
                        Material.RED_STAINED_GLASS_PANE,
                        "§cHỦY",
                        "§7Quay lại chọn số lượng"
                ),
                ShopMenuHolder.Action.CANCEL
        );

        player.openInventory(inventory);
    }

    private void handle(
            Player player,
            ShopMenuHolder holder,
            ShopMenuHolder.Action action
    ) {
        switch (action) {
            case BACK -> {
                if (holder.screen() == ShopMenuHolder.Screen.PRODUCTS
                        || holder.screen() == ShopMenuHolder.Screen.COMING_SOON) {
                    showCategories(player);
                } else {
                    ShopMenuHolder next = new ShopMenuHolder(
                            player.getUniqueId(),
                            ShopMenuHolder.Screen.PRODUCTS
                    );

                    copySelection(holder, next);
                    showProducts(player, next);
                }
            }

            case PREVIOUS, NEXT -> {
                ShopMenuHolder next = new ShopMenuHolder(
                        player.getUniqueId(),
                        ShopMenuHolder.Screen.PRODUCTS
                );

                copySelection(holder, next);

                next.page(
                        holder.page()
                                + (action == ShopMenuHolder.Action.NEXT
                                ? 1 : -1)
                );

                showProducts(player, next);
            }

            case MINUS_64, MINUS_10, MINUS_1,
                 PLUS_1, PLUS_10, PLUS_64 -> {

                int delta = switch (action) {
                    case MINUS_64 -> -64;
                    case MINUS_10 -> -10;
                    case MINUS_1 -> -1;
                    case PLUS_1 -> 1;
                    case PLUS_10 -> 10;
                    default -> 64;
                };

                holder.amount(holder.amount() + delta);
                showDetail(player, holder);
            }

            case SIGN -> openQuantitySign(player);

            case CONFIRM -> {
                if (holder.screen()
                        == ShopMenuHolder.Screen.DETAIL) {
                    showConfirm(player, holder);
                } else {
                    purchase(player, holder);
                }
            }

            case CANCEL -> showDetail(player, holder);

            case HISTORY -> showHistory(player);

            case CATEGORY, PRODUCT -> {
                // Handled directly by the click event.
            }
        }
    }

    private void purchase(
            Player player,
            ShopMenuHolder holder
    ) {
        ShopProduct product = find(
                holder.material(),
                ShopCategory.valueOf(holder.category())
        );

        if (product == null) {
            player.sendMessage(
                    "§cVật phẩm không còn được bán."
            );
            showCategories(player);
            return;
        }

        int amount = holder.amount();
        Money cost;

        try {
            cost = Money.of(
                    Math.multiplyExact(
                            product.getBuyPrice().getAmount(),
                            amount
                    )
            );
        } catch (ArithmeticException exception) {
            player.sendMessage(
                    "§cTổng giá trị đơn hàng vượt giới hạn."
            );
            return;
        }

        if (!economy.getBalance(
                player.getUniqueId()
        ).isAtLeast(cost)) {
            player.sendMessage("§cBạn không đủ tiền.");
            showDetail(player, holder);
            return;
        }

        if (maxFit(player, product.getMaterial()) < amount) {
            player.sendMessage("§cTúi đồ không đủ chỗ trống.");
            showDetail(player, holder);
            return;
        }

        boolean charged = false;
        boolean delivered = false;

        try {
            economy.withdraw(
                    player.getUniqueId(),
                    player.getName(),
                    cost,
                    TransactionType.SHOP_PURCHASE,
                    "Shop purchase: "
                            + amount
                            + "x "
                            + product.getMaterial().name()
            );

            charged = true;

            Map<Integer, ItemStack> leftovers =
                    player.getInventory().addItem(
                            new ItemStack(
                                    product.getMaterial(),
                                    amount
                            )
                    );

            leftovers.values().forEach(stack ->
                    player.getWorld().dropItemNaturally(
                            player.getLocation(),
                            stack
                    )
            );

            delivered = true;

            try {
                history.record(
                        player.getUniqueId(),
                        player.getName(),
                        product.getMaterial(),
                        amount,
                        product.getBuyPrice().getAmount()
                );
            } catch (RuntimeException historyError) {
                PSCore.getInstance().getLogger().warning(
                        "Could not save Shop history: "
                                + historyError.getMessage()
                );
            }

            player.closeInventory();

            player.sendMessage(
                    "§aĐã mua "
                            + amount
                            + "x "
                            + product.getDisplayName()
                            + " với giá §e"
                            + MoneyFormatter.format(cost)
            );

        } catch (RuntimeException exception) {
            if (charged && !delivered) {
                try {
                    economy.deposit(
                            player.getUniqueId(),
                            player.getName(),
                            cost,
                            TransactionType.SYSTEM_REWARD,
                            "Refund failed Shop purchase"
                    );
                } catch (RuntimeException refundError) {
                    exception.addSuppressed(refundError);
                }
            }

            player.sendMessage(
                    "§cGiao dịch lỗi: " + exception.getMessage()
            );
        }
    }

    private void showHistory(Player player) {
        player.closeInventory();

        try {
            List<String> rows = history.recent(
                    player.getUniqueId(),
                    10
            );

            player.sendMessage("§6§lLỊCH SỬ SHOP");

            if (rows.isEmpty()) {
                player.sendMessage("§7Chưa có giao dịch.");
            } else {
                rows.forEach(row ->
                        player.sendMessage("§f• §7" + row)
                );
            }
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tải lịch sử Shop lúc này."
            );

            PSCore.getInstance().getLogger().warning(
                    "Could not load Shop history: "
                            + exception.getMessage()
            );
        }
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof ShopMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.playerId().equals(player.getUniqueId())
                || event.getClickedInventory()
                != event.getView().getTopInventory()) {
            return;
        }

        int slot = event.getRawSlot();
        ShopMenuHolder.Action action = holder.action(slot);

        if (action == null) {
            return;
        }

        if (action == ShopMenuHolder.Action.CATEGORY) {
            ItemStack clicked = event.getCurrentItem();

            if (clicked == null) {
                return;
            }

            ShopCategory category = categoryFromIcon(
                    clicked.getType()
            );

            if (category == null) {
                return;
            }

            if (category == ShopCategory.COMING_SOON) {
                showComingSoon(player);
                return;
            }

            ShopMenuHolder next = new ShopMenuHolder(
                    player.getUniqueId(),
                    ShopMenuHolder.Screen.PRODUCTS
            );

            next.category(category.name());
            showProducts(player, next);
            return;
        }

        if (action == ShopMenuHolder.Action.PRODUCT) {
            ItemStack clicked = event.getCurrentItem();

            if (clicked == null || clicked.getType().isAir()) {
                return;
            }

            ShopMenuHolder next = new ShopMenuHolder(
                    player.getUniqueId(),
                    ShopMenuHolder.Screen.DETAIL
            );

            next.category(holder.category());
            next.material(clicked.getType().name());
            next.page(holder.page());

            showDetail(player, next);
            return;
        }

        handle(player, holder, action);
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof ShopMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void close(InventoryCloseEvent event) {
        if (event.getInventory().getHolder()
                instanceof ShopMenuHolder holder) {

            if (!pendingSigns.containsKey(holder.playerId())) {
                sessions.remove(holder.playerId(), holder);
            }
        }
    }

    private void openQuantitySign(Player player) {
        Block block = null;

        for (int height = 2; height <= 5; height++) {
            Block candidate = player.getLocation()
                    .getBlock()
                    .getRelative(BlockFace.UP, height);

            if (candidate.getType().isAir()) {
                block = candidate;
                break;
            }
        }

        if (block == null) {
            player.sendMessage(
                    "§cKhông tìm được vị trí trống để nhập số lượng."
            );
            return;
        }

        BlockState original = block.getState();
        pendingSigns.put(player.getUniqueId(), original);
        block.setType(Material.OAK_SIGN, false);

        if (!(block.getState() instanceof Sign sign)) {
            restoreSign(player.getUniqueId());
            player.sendMessage(
                    "§cKhông thể mở bảng nhập số lượng."
            );
            return;
        }

        sign.setLine(0, "Nhap so luong");
        sign.setLine(1, "1 - 2304");
        sign.update(true, false);

        player.closeInventory();
        player.openSign(sign, Side.FRONT);

        UUID playerId = player.getUniqueId();

        Bukkit.getScheduler().runTaskLater(
                PSCore.getInstance(),
                () -> restoreSign(playerId),
                200L
        );
    }

    @EventHandler
    public void signChange(SignChangeEvent event) {
        UUID owner = null;

        for (Map.Entry<UUID, BlockState> entry
                : pendingSigns.entrySet()) {

            if (entry.getValue().getLocation()
                    .equals(event.getBlock().getLocation())) {
                owner = entry.getKey();
                break;
            }
        }

        if (owner == null) {
            return;
        }

        event.setCancelled(true);

        if (!owner.equals(event.getPlayer().getUniqueId())) {
            return;
        }

        String raw = event.getLine(0) == null
                ? ""
                : event.getLine(0).trim();

        restoreSign(owner);

        try {
            int amount = Integer.parseInt(raw);

            if (amount < 1 || amount > MAX_AMOUNT) {
                throw new NumberFormatException();
            }

            ShopMenuHolder holder = sessions.get(owner);

            if (holder == null
                    || holder.screen()
                    != ShopMenuHolder.Screen.DETAIL) {
                event.getPlayer().sendMessage(
                        "§cPhiên mua đã hết hạn. Hãy mở /shop lại."
                );
                return;
            }

            holder.amount(amount);
            showDetail(event.getPlayer(), holder);

        } catch (NumberFormatException exception) {
            event.getPlayer().sendMessage(
                    "§cSố lượng phải từ 1 đến 2304."
            );
        }
    }

    private void restoreSign(UUID playerId) {
        BlockState original = pendingSigns.remove(playerId);

        if (original != null) {
            original.update(true, false);
        }
    }

    public void shutdown() {
        for (UUID playerId
                : new ArrayList<>(pendingSigns.keySet())) {
            restoreSign(playerId);
        }

        sessions.clear();
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();

        sessions.remove(playerId);
        restoreSign(playerId);
    }

    private ShopCategory categoryFromIcon(Material icon) {
        for (ShopCategory category : ShopCategory.values()) {
            if (category.getIcon() == icon) {
                return category;
            }
        }

        return null;
    }

    private ShopProduct find(
            String key,
            ShopCategory category
    ) {
        if (key == null) {
            return null;
        }

        return catalog.get(category)
                .stream()
                .filter(product -> product.getId().equals(key))
                .findFirst()
                .orElse(null);
    }

    private Money total(
            ShopProduct product,
            int amount
    ) {
        return Money.of(
                Math.multiplyExact(
                        product.getBuyPrice().getAmount(),
                        amount
                )
        );
    }

    private int maxFit(
            Player player,
            Material material
    ) {
        int free = 0;
        ItemStack template = new ItemStack(material);

        for (ItemStack item
                : player.getInventory().getStorageContents()) {

            if (item == null || item.getType().isAir()) {
                free += material.getMaxStackSize();

            } else if (item.isSimilar(template)) {
                free += Math.max(
                        0,
                        material.getMaxStackSize() - item.getAmount()
                );
            }
        }

        return Math.min(MAX_AMOUNT, free);
    }

    private Inventory createInventory(
            ShopMenuHolder holder,
            String title
    ) {
        Inventory inventory = Bukkit.createInventory(
                holder,
                INVENTORY_SIZE,
                title
        );

        holder.bind(inventory);
        sessions.put(holder.playerId(), holder);

        return inventory;
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                ""
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }
    }

    private void put(
            Inventory inventory,
            ShopMenuHolder holder,
            int slot,
            ItemStack stack,
            ShopMenuHolder.Action action
    ) {
        inventory.setItem(slot, stack);

        if (action != null) {
            holder.action(slot, action);
        }
    }

    private void copySelection(
            ShopMenuHolder source,
            ShopMenuHolder target
    ) {
        target.category(source.category());
        target.material(source.material());
        target.page(source.page());
        target.amount(source.amount());
    }

    private ItemStack item(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            stack.setItemMeta(meta);
        }

        return stack;
    }
            }
