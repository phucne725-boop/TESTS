package vn.phuc.pscore.history;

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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public final class HistoryMenuController
        implements CommandExecutor, Listener {

    private static final int PAGE_SIZE = 44;

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
                    .withLocale(Locale.forLanguageTag("vi-VN"))
                    .withZone(ZoneId.systemDefault());

    private final PSCore plugin;
    private final HistoryService historyService;

    public HistoryMenuController(
            PSCore plugin,
            HistoryService historyService
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.historyService = Objects.requireNonNull(historyService);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cLệnh này chỉ dành cho người chơi.");
            return true;
        }

        if (args.length > 1) {
            player.sendMessage(
                    "§eSử dụng: /history [ah|order|die|kill|sell|shop]"
            );
            return true;
        }

        HistoryCategory category = null;

        if (args.length == 1) {
            Optional<HistoryCategory> parsed =
                    HistoryCategory.fromInput(args[0]);

            if (parsed.isEmpty()) {
                player.sendMessage(
                        "§cLoại lịch sử không hợp lệ."
                );
                player.sendMessage(
                        "§7Các loại: ah, order, die, kill, sell, shop."
                );
                return true;
            }

            category = parsed.get();
        }

        open(player, category, 0);
        return true;
    }

    public void open(
            Player player,
            HistoryCategory category,
            int requestedPage
    ) {
        Objects.requireNonNull(player);

        if (!player.isOnline()) {
            return;
        }

        try {
            long total = historyService.count(
                    player.getUniqueId(),
                    category
            );

            long lastPageLong = total == 0L
                    ? 0L
                    : (total - 1L) / PAGE_SIZE;

            int lastPage = (int) Math.min(
                    Integer.MAX_VALUE,
                    lastPageLong
            );

            int page = Math.max(
                    0,
                    Math.min(requestedPage, lastPage)
            );

            int offset = Math.multiplyExact(page, PAGE_SIZE);

            List<HistoryEntry> entries =
                    historyService.findRecent(
                            player.getUniqueId(),
                            category,
                            PAGE_SIZE,
                            offset
                    );

            HistoryMenuHolder holder = new HistoryMenuHolder(
                    player.getUniqueId(),
                    category,
                    page
            );

            String categoryName = category == null
                    ? "Tất cả"
                    : category.displayName();

            Inventory inventory = Bukkit.createInventory(
                    holder,
                    54,
                    "§8Lịch sử: §e" + categoryName
                            + " §7(" + (page + 1) + ")"
            );

            holder.bind(inventory);

            renderEntries(inventory, entries);
            renderControls(inventory, holder);

            player.openInventory(inventory);

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not open history for "
                            + player.getName()
                            + ": " + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể tải lịch sử. Vui lòng thử lại."
            );
        }
    }

    private void renderEntries(
            Inventory inventory,
            List<HistoryEntry> entries
    ) {
        if (entries.isEmpty()) {
            inventory.setItem(
                    22,
                    createItem(
                            Material.BOOK,
                            "§7Chưa có lịch sử",
                            "§8Các hoạt động sẽ xuất hiện tại đây."
                    )
            );
            return;
        }

        for (int i = 0; i < entries.size(); i++) {
            inventory.setItem(
                    i,
                    createHistoryItem(entries.get(i))
            );
        }
    }

    private ItemStack createHistoryItem(HistoryEntry entry) {
        Material material = switch (entry.category()) {
            case AH -> Material.CHEST;
            case ORDER -> Material.HOPPER;
            case DIE -> Material.SKELETON_SKULL;
            case KILL -> Material.IRON_SWORD;
            case SELL -> Material.EMERALD;
            case SHOP -> Material.GOLD_INGOT;
        };

        List<String> lore = new ArrayList<>();
        lore.add("§7Loại: §f" + entry.category().displayName());
        lore.add("§7Chi tiết: §f" + entry.details());
        lore.add("§7Thời gian: §f" + DATE_FORMAT.format(
                Instant.ofEpochMilli(entry.occurredAtMillis())
        ));

        if (entry.amount() != 0L) {
            lore.add("§7Số lượng/Giá trị: §e" + entry.amount());
        }

        return createItem(
                material,
                "§e" + entry.title(),
                lore.toArray(String[]::new)
        );
    }

    private void renderControls(
            Inventory inventory,
            HistoryMenuHolder holder
    ) {
        putControl(
                inventory,
                holder,
                44,
                HistoryMenuHolder.Action.CLOSE,
                Material.BARRIER,
                "§cĐóng"
        );

        putControl(
                inventory,
                holder,
                45,
                HistoryMenuHolder.Action.PREVIOUS,
                Material.ARROW,
                "§eTrang trước"
        );

        putControl(
                inventory,
                holder,
                46,
                HistoryMenuHolder.Action.ALL,
                Material.BOOK,
                selectedName("Tất cả", holder.category() == null)
        );

        putControl(
                inventory,
                holder,
                47,
                HistoryMenuHolder.Action.AH,
                Material.CHEST,
                selectedName(
                        "Auction House",
                        holder.category() == HistoryCategory.AH
                )
        );

        putControl(
                inventory,
                holder,
                48,
                HistoryMenuHolder.Action.ORDER,
                Material.HOPPER,
                selectedName(
                        "Order",
                        holder.category() == HistoryCategory.ORDER
                )
        );

        putControl(
                inventory,
                holder,
                49,
                HistoryMenuHolder.Action.DIE,
                Material.SKELETON_SKULL,
                selectedName(
                        "Die",
                        holder.category() == HistoryCategory.DIE
                )
        );

        putControl(
                inventory,
                holder,
                50,
                HistoryMenuHolder.Action.KILL,
                Material.IRON_SWORD,
                selectedName(
                        "Kill",
                        holder.category() == HistoryCategory.KILL
                )
        );

        putControl(
                inventory,
                holder,
                51,
                HistoryMenuHolder.Action.SELL,
                Material.EMERALD,
                selectedName(
                        "Sell",
                        holder.category() == HistoryCategory.SELL
                )
        );

        putControl(
                inventory,
                holder,
                52,
                HistoryMenuHolder.Action.SHOP,
                Material.GOLD_INGOT,
                selectedName(
                        "Shop",
                        holder.category() == HistoryCategory.SHOP
                )
        );

        putControl(
                inventory,
                holder,
                53,
                HistoryMenuHolder.Action.NEXT,
                Material.ARROW,
                "§eTrang sau"
        );
    }

    private String selectedName(String name, boolean selected) {
        return selected
                ? "§a▶ " + name
                : "§e" + name;
    }

    private void putControl(
            Inventory inventory,
            HistoryMenuHolder holder,
            int slot,
            HistoryMenuHolder.Action action,
            Material material,
            String name
    ) {
        holder.action(slot, action);
        inventory.setItem(
                slot,
                createItem(material, name)
        );
    }

    private ItemStack createItem(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);

            if (lore.length > 0) {
                meta.setLore(List.of(lore));
            }

            item.setItemMeta(meta);
        }

        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory()
                .getHolder() instanceof HistoryMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) {
            return;
        }

        HistoryMenuHolder.Action action = holder.action(slot);

        if (action == null) {
            return;
        }

        switch (action) {
            case CLOSE -> player.closeInventory();

            case PREVIOUS -> open(
                    player,
                    holder.category(),
                    Math.max(0, holder.page() - 1)
            );

            case NEXT -> open(
                    player,
                    holder.category(),
                    holder.page() + 1
            );

            case ALL -> open(player, null, 0);

            case AH -> open(player, HistoryCategory.AH, 0);

            case ORDER -> open(player, HistoryCategory.ORDER, 0);

            case DIE -> open(player, HistoryCategory.DIE, 0);

            case KILL -> open(player, HistoryCategory.KILL, 0);

            case SELL -> open(player, HistoryCategory.SELL, 0);

            case SHOP -> open(player, HistoryCategory.SHOP, 0);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory()
                .getHolder() instanceof HistoryMenuHolder) {
            event.setCancelled(true);
        }
    }
    }
