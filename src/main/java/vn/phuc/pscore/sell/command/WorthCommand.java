
package vn.phuc.pscore.sell.command;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.sell.SellMaterialResolver;
import vn.phuc.pscore.sell.SellPriceCatalog;
import vn.phuc.pscore.sell.SellPriceEntry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Read-only, paginated sell-price menu and /worth quick lookup command. */
public final class WorthCommand implements CommandExecutor, Listener {

    private static final int INVENTORY_SIZE = 54;
    private static final int CONTENT_SIZE = 45;
    private static final int PREVIOUS_SLOT = 45;
    private static final int INFORMATION_SLOT = 49;
    private static final int NEXT_SLOT = 53;
    private static final int MAX_QUANTITY = 64_000;

    private final SellPriceCatalog catalog;

    public WorthCommand(SellPriceCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        Bukkit.getPluginManager().registerEvents(
                this,
                JavaPlugin.getProvidingPlugin(WorthCommand.class)
        );
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cConsole không thể mở menu /worth.");
                sender.sendMessage("§eSử dụng: /worth <vật phẩm> [số lượng]");
                return true;
            }
            openMenu(player, 0);
            return true;
        }

        int quantity = 1;
        int materialArgumentCount = args.length;
        if (args.length > 1) {
            try {
                quantity = Integer.parseInt(args[args.length - 1]);
                materialArgumentCount--;
            } catch (NumberFormatException ignored) {
                // The final argument is part of the material name.
            }
        }

        if (quantity < 1 || quantity > MAX_QUANTITY) {
            sender.sendMessage(
                    "§cSố lượng phải từ 1 đến " + MAX_QUANTITY + "."
            );
            return true;
        }
        if (materialArgumentCount < 1) {
            sender.sendMessage("§eSử dụng: /worth <vật phẩm> [số lượng]");
            return true;
        }

        String input = String.join(
                " ",
                Arrays.copyOf(args, materialArgumentCount)
        );
        Optional<Material> resolved = SellMaterialResolver.resolve(input);
        if (resolved.isEmpty()) {
            sender.sendMessage("§cKhông tìm thấy vật phẩm: §f" + input);
            return true;
        }

        Material material = resolved.get();
        Optional<Money> unitPrice = catalog.getSellPrice(material);
        if (unitPrice.isEmpty()) {
            sender.sendMessage("§cVật phẩm này hiện không thể bán.");
            return true;
        }

        long total;
        try {
            total = Math.multiplyExact(unitPrice.get().getAmount(), quantity);
        } catch (ArithmeticException exception) {
            sender.sendMessage("§cTổng giá trị vượt giới hạn giao dịch.");
            return true;
        }

        sender.sendMessage(
                "§8[§aPS-SMP§8] §f" + SellMaterialResolver.displayName(material)
                        + " §7| Số lượng: §f" + quantity
                        + " §7| Đơn giá: §a" + MoneyFormatter.format(unitPrice.get())
                        + " §7| Tổng: §a" + MoneyFormatter.format(Money.of(total))
        );
        return true;
    }

    private void openMenu(Player player, int requestedPage) {
        List<SellPriceEntry> entries;
        try {
            entries = new ArrayList<>(catalog.getAll().stream()
                    .filter(SellPriceEntry::isSellable)
                    .sorted(Comparator.comparing(
                            entry -> entry.getMaterial().name()
                    ))
                    .toList());
        } catch (RuntimeException exception) {
            player.sendMessage("§cKhông thể tải bảng giá bán lúc này.");
            return;
        }

        int pageCount = Math.max(
                1,
                (entries.size() + CONTENT_SIZE - 1) / CONTENT_SIZE
        );
        int page = Math.max(0, Math.min(requestedPage, pageCount - 1));

        WorthHolder holder = new WorthHolder(player.getUniqueId(), page);
        Inventory inventory = Bukkit.createInventory(
                holder,
                INVENTORY_SIZE,
                "§8PS-SMP §7» §6Bảng giá bán"
        );
        holder.bind(inventory);

        int start = page * CONTENT_SIZE;
        int end = Math.min(start + CONTENT_SIZE, entries.size());
        for (int index = start; index < end; index++) {
            inventory.setItem(
                    index - start,
                    createPriceItem(entries.get(index))
            );
        }

        if (entries.isEmpty()) {
            inventory.setItem(22, createItem(
                    Material.BARRIER,
                    "§cChưa có giá bán",
                    "§7Hiện chưa có vật phẩm nào được bật giá bán."
            ));
        }

        fillBottomRow(inventory);
        inventory.setItem(PREVIOUS_SLOT, createItem(
                page > 0 ? Material.ARROW : Material.GRAY_STAINED_GLASS_PANE,
                page > 0 ? "§eTrang trước" : "§7Không có trang trước",
                "§7Trang " + (page + 1) + "/" + pageCount
        ));
        inventory.setItem(INFORMATION_SLOT, createItem(
                Material.BOOK,
                "§6§lBẢNG GIÁ BÁN",
                "§7Vật phẩm có thể bán: §f" + entries.size(),
                "§7Trang: §f" + (page + 1) + "/" + pageCount,
                "",
                "§eDùng /worth <vật phẩm> [số lượng] để tra nhanh."
        ));
        inventory.setItem(NEXT_SLOT, createItem(
                page + 1 < pageCount
                        ? Material.ARROW
                        : Material.GRAY_STAINED_GLASS_PANE,
                page + 1 < pageCount ? "§eTrang tiếp" : "§7Đã là trang cuối",
                "§7Trang " + (page + 1) + "/" + pageCount
        ));

        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof WorthHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId().equals(player.getUniqueId())
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        if (event.getRawSlot() == PREVIOUS_SLOT && holder.page() > 0) {
            openMenu(player, holder.page() - 1);
        } else if (event.getRawSlot() == NEXT_SLOT) {
            openMenu(player, holder.page() + 1);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof WorthHolder) {
            event.setCancelled(true);
        }
    }

    private ItemStack createPriceItem(SellPriceEntry entry) {
        ItemStack stack = new ItemStack(entry.getMaterial());
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(
                    "§f" + SellMaterialResolver.displayName(entry.getMaterial())
            );
            meta.setLore(List.of(
                    "§7Giá bán mỗi vật phẩm:",
                    "§a" + MoneyFormatter.format(entry.getUnitPrice()),
                    "",
                    "§8Dùng /worth <vật phẩm> [số lượng] để tính tổng."
            ));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack createItem(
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

    private void fillBottomRow(Inventory inventory) {
        ItemStack filler = createItem(
                Material.BLACK_STAINED_GLASS_PANE,
                " "
        );
        for (int slot = CONTENT_SIZE; slot < INVENTORY_SIZE; slot++) {
            inventory.setItem(slot, filler.clone());
        }
    }

    private static final class WorthHolder implements InventoryHolder {
        private final UUID viewerId;
        private final int page;
        private Inventory inventory;

        private WorthHolder(UUID viewerId, int page) {
            this.viewerId = viewerId;
            this.page = page;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private UUID viewerId() {
            return viewerId;
        }

        private int page() {
            return page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
