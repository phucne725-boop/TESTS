package vn.phuc.pscore.economy.command;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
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
import org.bukkit.inventory.meta.SkullMeta;
import vn.phuc.pscore.economy.BalanceTopEntry;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Read-only /baltop inventory. Console users still receive a text leaderboard. */
public final class BalanceTopCommand extends EconomyCommandBase implements Listener {

    private static final int DISPLAY_LIMIT = 10;
    private static final int[] ENTRY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16, 19, 20, 21
    };

    public BalanceTopCommand(EconomyCommandContext context) {
        super(context);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (args.length != 0) {
            usage(sender, "/baltop");
            return true;
        }

        try {
            List<BalanceTopEntry> entries =
                    context.getEconomy().getTopBalances(DISPLAY_LIMIT);

            if (sender instanceof Player player) {
                open(player, entries);
                return true;
            }

            message(sender, "&6&lBẢNG XẾP HẠNG TÀI SẢN");
            if (entries.isEmpty()) {
                message(sender, "&7Chưa có dữ liệu xếp hạng.");
                return true;
            }
            for (int index = 0; index < entries.size(); index++) {
                BalanceTopEntry entry = entries.get(index);
                message(sender, "&e#" + (index + 1) + " &f" + entry.getPlayerName()
                        + " &7- &a" + EconomyCommandFormatter.money(entry.getBalance()));
            }
        } catch (RuntimeException exception) {
            context.getPlugin().getLogger().warning(
                    "Could not load balance leaderboard: " + exception.getMessage()
            );
            error(sender, "Không thể tải bảng xếp hạng.");
        }
        return true;
    }

    private void open(Player viewer, List<BalanceTopEntry> entries) {
        BaltopHolder holder = new BaltopHolder(viewer.getUniqueId());
        Inventory inventory = Bukkit.createInventory(
                holder,
                45,
                "§8PS-SMP §7» §6Top tài sản"
        );
        holder.bind(inventory);

        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }

        inventory.setItem(4, item(
                Material.GOLD_INGOT,
                "§6§lTOP 10 TÀI SẢN",
                "§7Xếp hạng theo số dư Economy.",
                "§7Dữ liệu được cập nhật khi mở menu."
        ));

        if (entries.isEmpty()) {
            inventory.setItem(22, item(
                    Material.BARRIER,
                    "§cChưa có dữ liệu",
                    "§7Chưa có tài khoản nào trong bảng xếp hạng."
            ));
        } else {
            for (int index = 0; index < entries.size() && index < ENTRY_SLOTS.length; index++) {
                BalanceTopEntry entry = entries.get(index);
                inventory.setItem(ENTRY_SLOTS[index], playerHead(
                        entry.getPlayerId(),
                        "§e#" + (index + 1) + " §f" + entry.getPlayerName(),
                        "§7Số dư: §a" + EconomyCommandFormatter.money(entry.getBalance()),
                        medalHint(index)
                ));
            }
        }

        inventory.setItem(40, item(Material.BARRIER, "§cĐóng", "§7Đóng bảng xếp hạng."));
        viewer.openInventory(inventory);
    }

    private String medalHint(int index) {
        return switch (index) {
            case 0 -> "§6Hạng cao nhất";
            case 1 -> "§fHạng nhì";
            case 2 -> "§cHạng ba";
            default -> "§7Top tài sản PS-SMP";
        };
    }

    private ItemStack playerHead(UUID playerId, String name, String... lore) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta rawMeta = stack.getItemMeta();
        if (rawMeta instanceof SkullMeta meta) {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(playerId);
            meta.setOwningPlayer(offline);
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BaltopHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId.equals(player.getUniqueId())) {
            return;
        }
        if (event.getRawSlot() == 40) {
            player.closeInventory();
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof BaltopHolder) {
            event.setCancelled(true);
        }
    }

    private static final class BaltopHolder implements InventoryHolder {
        private final UUID viewerId;
        private Inventory inventory;

        private BaltopHolder(UUID viewerId) {
            this.viewerId = viewerId;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
