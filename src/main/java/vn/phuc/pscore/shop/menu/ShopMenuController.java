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

public final class ShopMenuController implements Listener {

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

        Inventory inventory = inventory(
                holder,
                "§8PS-Smp §7» §aCửa hàng"
        );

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
                49,
                item(
                        Material.BARRIER,
                        "§cSắp có",
                        "§7Danh mục đang phát triển"
                ),
                null
        );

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
                item(Material.BARRIER, "§cĐóng", ""),
                ShopMenuHolder.Action.CLOSE
        );

        openInventory(player, inventory);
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
                (products.size() - 1) / 45
        );

        ShopMenuHolder holder = new ShopMenuHolder(
                player.getUniqueId(),
                ShopMenuHolder.Screen.PRODUCTS
        );

        holder.category(category.name());
        holder.page(Math.min(previous.page(), maxPage));

        Inventory inventory = inventory(
                holder,
                "§8Shop §7» §f"
                        + category.getDisplayName()
                        + " §8("
                        + (holder.page() + 1)
                        + ")"
        );

        int start = holder.page() * 45;
        int end = Math.min(products.size(), start + 45);

        for (int index = start; index < end; index++) {
            ShopProduct product = products.get(index);
            int slot = index - start;

            ItemStack icon = item(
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
            );

            put(
                    inventory,
                    holder,
                    slot,
                    icon,
                    ShopMenuHolder.Action.PRODUCT
            );
        }

        put(
                inventory,
                holder,
                45,
                item(Material.ARROW, "§eQuay lại", "§7Danh mục"),
                ShopMenuHolder.Action.BACK
        );

        put(
                inventory,
                holder,
                48,
                item(Material.ARROW, "§eTrang trước", ""),
                ShopMenuHolder.Action.PREVIOUS
        );

        put(
                inventory,
                holder,
                50,
                item(Material.ARROW, "§eTrang sau", ""),
                ShopMenuHolder.Action.NEXT
        );

        put(
                inventory,
                holder,
                53,
                item(Material.BARRIER, "§cĐóng", ""),
                ShopMenuHolder.Action.CLOSE
        );

        openInventory(player, inventory);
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
            showCategories(player);
            return;
        }

        ShopMenuHolder holder = new ShopMenuHolder(
                player.getUniqueId(),
                ShopMenuHolder.Screen.DETAIL
        );

        holder.category(previous.category());
        holder.material(previous.material());
        holder.page(previous.page());
        holder.amount(previous.amount());

        Inventory inventory = inventory(
                holder,
                "§8Shop §7» §fChọn số lượng"
        );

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

        put(inventory, holder, 18,
                item(Material.REDSTONE, "§c-64", ""),
                ShopMenuHolder.Action.MINUS_64);

        put(inventory, holder, 19,
                item(Material.REDSTONE, "§c-10", ""),
                ShopMenuHolder.Action.MINUS_10);

        put(inventory, holder, 20,
                item(Material.REDSTONE, "§c-1", ""),
                ShopMenuHolder.Action.MINUS_1);

        put(inventory, holder, 22,
                item(
                        Material.OAK_SIGN,
                        "§eNhập số lượng",
                        "§7Mở bảng để nhập số lượng"
                ),
                ShopMenuHolder.Action.SIGN);

        put(inventory, holder, 24,
                item(Material.EMERALD, "§a+1", ""),
                ShopMenuHolder.Action.PLUS_1);

        put(inventory, holder, 25,
                item(Material.EMERALD, "§a+10", ""),
                ShopMenuHolder.Action.PLUS_10);

        put(inventory, holder, 26,
                item(Material.EMERALD, "§a+64", ""),
                ShopMenuHolder.Action.PLUS_64);

        put(inventory, holder, 31,
                item(
                        Material.HOPPER,
                        "§bMua tối đa",
                        "§7Theo số dư và chỗ trống túi"
                ),
                ShopMenuHolder.Action.MAX);

        put(inventory, holder, 45,
                item(Material.ARROW, "§eQuay lại", ""),
                ShopMenuHolder.Action.BACK);

        put(inventory, holder, 49,
                item(
                        Material.LIME_STAINED_GLASS_PANE,
                        "§aTiếp tục",
                        "§7Xem xác nhận mua"
                ),
                ShopMenuHolder.Action.CONFIRM);

        put(inventory, holder, 53,
                item(Material.BARRIER, "§cĐóng", ""),
                ShopMenuHolder.Action.CLOSE);

        openInventory(player, inventory);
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
            return;
        }

        ShopMenuHolder holder = new ShopMenuHolder(
                player.getUniqueId(),
                ShopMenuHolder.Screen.CONFIRM
        );

        holder.category(previous.category());
        holder.material(previous.material());
        holder.page(previous.page());
        holder.amount(previous.amount());

        Inventory inventory = inventory(
                holder,
                "§8Xác nhận giao dịch"
        );

        Money cost = total(product, holder.amount());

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

        openInventory(player, inventory);
    }

    private void handle(
            Player player,
            ShopMenuHolder holder,
            ShopMenuHolder.Action action
    ) {
        switch (action) {
            case CATEGORY, PRODUCT -> {
                // Handled by the inventory click listener.
            }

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
                holder.page(holder.page() - 1);
                showProducts(player, holder);
            }

            case NEXT -> {
                holder.page(holder.page() + 1);
                showProducts(player, holder);
            }

            case MINUS_64,
                 MINUS_10,
                 MINUS_1,
                 PLUS_1,
                 PLUS_10,
                 PLUS_64 -> {

                int difference = switch (action) {
                    case MINUS_64 -> -64;
                    case MINUS_10 -> -10;
                    case MINUS_1 -> -1;
                    case PLUS_1 -> 1;
                    case PLUS_10 -> 10;
                    default -> 64;
                };

                holder.amount(holder.amount() + difference);
                showDetail(player, holder);
            }

            case SIGN -> openQuantitySign(player);

            case MAX -> {
                ShopProduct product = find(
                        holder.material(),
                        ShopCategory.valueOf(holder.category())
                );

                if (product == null) {
                    return;
                }

                long balance = economy.getBalance(
                        player.getUniqueId()
                ).getAmount();

                int affordable = (int) Math.min(
                        2304,
                        balance / product.getBuyPrice().getAmount()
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

            case CONFIRM -> {
                if (holder.screen()
                        == ShopMenuHolder.Screen.DETAIL) {
                    showConfirm(player, holder);
                } else {
                    purchase(player, holder);
                }
            }

            case CANCEL -> showDetail(player, holder);

            case HISTORY -> {
                player.closeInventory();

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
            }

            case CLOSE -> player.closeInventory();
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
            return;
        }

        int amount = holder.amount();
        long unitPrice = product.getBuyPrice().getAmount();

        Money cost = Money.of(
                Math.multiplyExact(unitPrice, amount)
        );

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

            try {
                history.record(
                        player.getUniqueId(),
                        player.getName(),
                        product.getMaterial(),
                        amount,
                        unitPrice
                );
            } catch (RuntimeException historyError) {
                getLoggerWarning(
                        "Could not save shop history: "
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
            if (charged) {
                try {
                    economy.deposit(
                            player.getUniqueId(),
                            player.getName(),
                            cost,
                            TransactionType.SYSTEM_REWARD,
                            "Refund failed shop purchase"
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

    @EventHandler
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory()
                .getHolder() instanceof ShopMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        if (event.getClickedInventory()
                != event.getView().getTopInventory()) {
            return;
        }

        ShopMenuHolder.Action action =
                holder.action(event.getRawSlot());

        if (action == ShopMenuHolder.Action.CATEGORY) {
            int index = switch (event.getRawSlot()) {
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

        if (action != null) {
            handle(player, holder, action);
        }
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory()
                .getHolder() instanceof ShopMenuHolder) {
            event.setCancelled(true);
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

        pendingSigns.put(
                player.getUniqueId(),
                original
        );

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

        Bukkit.getScheduler().runTaskLater(
                PSCore.getInstance(),
                () -> restoreSign(player.getUniqueId()),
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

        String raw = event.getLine(0).trim();

        restoreSign(owner);

        try {
            int amount = Integer.parseInt(raw);

            if (amount < 1 || amount > 2304) {
                throw new NumberFormatException();
            }

            ShopMenuHolder holder = sessions.get(owner);

            if (holder == null) {
                return;
            }

            holder.amount(amount);
            showDetail(event.getPlayer(), holder);

        } catch (NumberFormatException exception) {
            event.getPlayer().sendMessage(
                    "§cSố lượng không hợp lệ (1–2304). Hãy thử lại."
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
        for (UUID playerId : new ArrayList<>(pendingSigns.keySet())) {
            restoreSign(playerId);
        }

        sessions.clear();
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
        restoreSign(event.getPlayer().getUniqueId());
    }

    private void getLoggerWarning(String message) {
        PSCore.getInstance().getLogger().warning(message);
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

    private Money total(ShopProduct product, int amount) {
        return Money.of(
                Math.multiplyExact(
                        product.getBuyPrice().getAmount(),
                        amount
                )
        );
    }

    private int maxFit(Player player, Material material) {
        int free = 0;

        for (ItemStack item
                : player.getInventory().getStorageContents()) {

            if (item == null || item.getType().isAir()) {
                free += material.getMaxStackSize();

            } else if (item.isSimilar(new ItemStack(material))) {
                free += Math.max(
                        0,
                        material.getMaxStackSize() - item.getAmount()
                );
            }
        }

        return Math.min(2304, free);
    }

    private Inventory inventory(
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

    private void openInventory(
            Player player,
            Inventory inventory
    ) {
        player.openInventory(inventory);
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

    private ItemStack item(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(name);
        meta.setLore(Arrays.asList(lore));

        item.setItemMeta(meta);

        return item;
    }
  }
