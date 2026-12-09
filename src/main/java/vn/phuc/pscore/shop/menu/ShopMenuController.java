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

/** Main Shop GUI. Buy prices are supplied by ShopProductCatalog (Sell price + 10%). */
public final class ShopMenuController implements Listener {

    private static final int PAGE_SIZE = 45;
    private static final int MAX_AMOUNT = 2_304;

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

        int[] slots = {10, 12, 14, 16, 30};
        ShopCategory[] categories = ShopCategory.values();

        for (int index = 0; index < categories.length; index++) {
            ShopCategory category = categories[index];

            put(
                    inventory,
                    holder,
                    slots[index],
                    item(
                            category.getIcon(),
                            "§a" + category.getDisplayName(),
                            "§7Nhấn để xem vật phẩm"
                    ),
                    ShopMenuHolder.Action.CATEGORY
            );
        }

        put(
                inventory,
                holder,
                45,
                item(
                        Material.BOOK,
                        "§eLịch sử mua",
                        "§7Xem 10 giao dịch gần nhất"
                ),
                ShopMenuHolder.Action.HISTORY
        );

        put(
                inventory,
                holder,
                53,
                item(
                        Material.OAK_DOOR,
                        "§cĐóng",
                        ""
                ),
                ShopMenuHolder.Action.CLOSE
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
                "§8Shop §7» §f"
                        + category.getDisplayName()
                        + " §8("
                        + (page + 1)
                        + ")"
        );

        fill(inventory);

        int start = page * PAGE_SIZE;
        int end = Math.min(products.size(), start + PAGE_SIZE);

        for (int index = start; index < end; index++) {
            ShopProduct product = products.get(index);
            int slot = index - start;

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
                            "§7Giá Sell: §f"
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
                45,
                item(
                        Material.ARROW,
                        "§eQuay lại",
                        "§7Danh mục"
                ),
                ShopMenuHolder.Action.BACK
        );

        put(
                inventory,
                holder,
                48,
                item(
                        Material.ARROW,
                        "§eTrang trước",
                        ""
                ),
                ShopMenuHolder.Action.PREVIOUS
        );

        put(
                inventory,
                holder,
                50,
                item(
                        Material.ARROW,
                        "§eTrang sau",
                        ""
                ),
                ShopMenuHolder.Action.NEXT
        );

        put(
                inventory,
                holder,
                53,
                item(
                        Material.OAK_DOOR,
                        "§cĐóng",
                        ""
                ),
                ShopMenuHolder.Action.CLOSE
        );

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
                    "§cVật phẩm này không còn được bán trong Shop."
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

        // Quantity controls: +1, +10, +64 and Sign only.
        put(
                inventory,
                holder,
                20,
                item(Material.EMERALD, "§a+1", ""),
                ShopMenuHolder.Action.PLUS_1
        );

        put(
                inventory,
                holder,
                22,
                item(Material.EMERALD, "§a+10", ""),
                ShopMenuHolder.Action.PLUS_10
        );

        put(
                inventory,
                holder,
                24,
                item(Material.EMERALD, "§a+64", ""),
                ShopMenuHolder.Action.PLUS_64
        );

        put(
                inventory,
                holder,
                31,
                item(
                        Material.OAK_SIGN,
                        "§eNhập số lượng",
                        "§7Mở bảng để nhập số lượng"
                ),
                ShopMenuHolder.Action.SIGN
        );

        put(
                inventory,
                holder,
                45,
                item(Material.ARROW, "§eQuay lại", ""),
                ShopMenuHolder.Action.BACK
        );

        put(
                inventory,
                holder,
                49,
                item(
                        Material.LIME_STAINED_GLASS_PANE,
                        "§aTiếp tục",
                        "§7Xem xác nhận mua"
                ),
                ShopMenuHolder.Action.CONFIRM
        );

        put(
                inventory,
                holder,
                53,
                item(Material.OAK_DOOR, "§cĐóng", ""),
                ShopMenuHolder.Action.CLOSE
        );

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
                "§8Xác nhận giao dịch"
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
                        "§7Tổng: §6"
                                + MoneyFormatter.format(cost),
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
                29,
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
                33,
                item(
                        Material.RED_STAINED_GLASS_PANE,
                        "§cHỦY",
                        ""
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
                if (holder.screen()
                        == ShopMenuHolder.Screen.PRODUCTS) {
                    showCategories(player);

                } else if (holder.screen()
                        == ShopMenuHolder.Screen.DETAIL) {
                    ShopMenuHolder next = new ShopMenuHolder(
                            player.getUniqueId(),
                            ShopMenuHolder.Screen.PRODUCTS
                    );

                    next.category(holder.category());
                    next.page(holder.page());

                    showProducts(player, next);

                } else {
                    showDetail(player, holder);
                }
            }

            case PREVIOUS -> {
                ShopMenuHolder next = new ShopMenuHolder(
                        player.getUniqueId(),
                        ShopMenuHolder.Screen.PRODUCTS
                );

                next.category(holder.category());
                next.page(Math.max(0, holder.page() - 1));

                showProducts(player, next);
            }

            case NEXT -> {
                ShopMenuHolder next = new ShopMenuHolder(
                        player.getUniqueId(),
                        ShopMenuHolder.Screen.PRODUCTS
                );

                next.category(holder.category());
                next.page(holder.page() + 1);

                showProducts(player, next);
            }

            case PLUS_1, PLUS_10, PLUS_64 -> {
                int increment = switch (action) {
                    case PLUS_1 -> 1;
                    case PLUS_10 -> 10;
                    default -> 64;
                };

                holder.amount(holder.amount() + increment);
                showDetail(player, holder);
            }

            case SIGN -> openQuantitySign(player);

            case MAX -> setMaximumAmount(player, holder);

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

            case CLOSE -> player.closeInventory();

            // Legacy actions are not assigned to any visible Shop button.
            case MINUS_64, MINUS_10, MINUS_1, CATEGORY, PRODUCT -> {
            }
        }
    }

    private void setMaximumAmount(
            Player player,
            ShopMenuHolder holder
    ) {
        ShopProduct product = find(
                holder.material(),
                ShopCategory.valueOf(holder.category())
        );

        if (product == null) {
            return;
        }

        long unitPrice = product.getBuyPrice().getAmount();
        long balance = economy.getBalance(
                player.getUniqueId()
        ).getAmount();

        int affordable = (int) Math.min(
                MAX_AMOUNT,
                balance / unitPrice
        );

        int fit = maxFit(
                player,
                product.getMaterial()
        );

        if (affordable < 1 || fit < 1) {
            player.sendMessage(
                    "§cBạn không đủ tiền hoặc túi đồ đã đầy."
            );
            return;
        }

        holder.amount(Math.min(affordable, fit));
        showDetail(player, holder);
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
            player.sendMessage("§cVật phẩm không còn được bán.");
            showCategories(player);
            return;
        }

        int amount = holder.amount();
        long unitPrice = product.getBuyPrice().getAmount();

        Money cost;

        try {
            cost = Money.of(
                    Math.multiplyExact(unitPrice, amount)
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

            if (!leftovers.isEmpty()) {
                leftovers.values().forEach(stack ->
                        player.getWorld().dropItemNaturally(
                                player.getLocation(),
                                stack
                        )
                );
            }

            delivered = true;

            try {
                history.record(
                        player.getUniqueId(),
                        player.getName(),
                        product.getMaterial(),
                        amount,
                        unitPrice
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
            int index = switch (slot) {
                case 10 -> 0;
                case 12 -> 1;
                case 14 -> 2;
                case 16 -> 3;
                case 30 -> 4;
                default -> -1;
            };

            if (index < 0 || index >= ShopCategory.values().length) {
                return;
            }

            ShopMenuHolder next = new ShopMenuHolder(
                    player.getUniqueId(),
                    ShopMenuHolder.Screen.PRODUCTS
            );

            next.category(
                    ShopCategory.values()[index].name()
            );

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
            next.amount(1);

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
            // Keep the selection while the player is entering a quantity on a sign.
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
                    "§cKhông tìm được vị trí trống để mở bảng nhập số lượng."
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
                    || holder.screen() != ShopMenuHolder.Screen.DETAIL) {
                event.getPlayer().sendMessage(
                        "§cPhiên mua hàng đã hết hạn. Hãy mở /shop lại."
                );
                return;
            }

            holder.amount(amount);
            showDetail(event.getPlayer(), holder);

        } catch (NumberFormatException exception) {
            event.getPlayer().sendMessage(
                    "§cSố lượng không hợp lệ (1–2304). "
                            + "Hãy mở lại /shop và thử lại."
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
                54,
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
            ItemStack item,
            ShopMenuHolder.Action action
    ) {
        inventory.setItem(slot, item);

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
