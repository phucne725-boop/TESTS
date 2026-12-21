
package vn.phuc.pscore.stats;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/** Read-only /stats inventory without a duplicate K/D line. */
public final class StatsMenuController implements Listener {

    public StatsMenuController(Plugin plugin) {
        Objects.requireNonNull(plugin, "plugin");
    }

    public void open(
            Player viewer,
            String targetName,
            Money balance,
            PlayerStatistics statistics,
            long playtimeSeconds,
            long sellRevenue,
            long shopSpending
    ) {
        StatsHolder holder = new StatsHolder(viewer.getUniqueId());
        Inventory inventory = Bukkit.createInventory(
                holder,
                36,
                "§8PS-Smp §7» §6Thống kê"
        );
        holder.bind(inventory);

        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }

        inventory.setItem(4, item(
                Material.WRITABLE_BOOK,
                "§6§lTHỐNG KÊ: §f" + targetName,
                "§7Thông tin tài khoản và quá trình chơi."
        ));
        inventory.setItem(10, item(
                Material.GOLD_INGOT,
                "§6Số dư: §e" + MoneyFormatter.format(balance),
                "§7Số tiền hiện có trong Economy."
        ));
        inventory.setItem(12, item(
                Material.DIAMOND_SWORD,
                "§aKills: §f" + statistics.getKills(),
                "§7Tổng số lần hạ gục được ghi nhận."
        ));
        inventory.setItem(14, item(
                Material.SKELETON_SKULL,
                "§cDeaths: §f" + statistics.getDeaths(),
                "§7Tổng số lần tử vong được ghi nhận."
        ));
        inventory.setItem(16, item(
                Material.EMERALD,
                "§aTiền bán vật phẩm: §f"
                        + MoneyFormatter.format(Money.of(Math.max(0L, sellRevenue))),
                "§7Tổng tiền nhận từ giao dịch /sell."
        ));
        inventory.setItem(20, item(
                Material.CHEST,
                "§eĐã chi tiêu Shop: §f"
                        + MoneyFormatter.format(Money.of(Math.max(0L, shopSpending))),
                "§7Tổng tiền đã dùng để mua hàng qua /shop."
        ));
        inventory.setItem(22, item(
                Material.CLOCK,
                "§bPlaytime: §f" + formatPlaytime(playtimeSeconds),
                "§7Tổng thời gian đã chơi."
        ));
        inventory.setItem(31, item(
                Material.BARRIER,
                "§cĐóng",
                "§7Đóng bảng thống kê."
        ));

        viewer.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof StatsHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId.equals(player.getUniqueId())) {
            return;
        }
        if (event.getRawSlot() == 31) {
            player.closeInventory();
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof StatsHolder) {
            event.setCancelled(true);
        }
    }

    private static String formatPlaytime(long seconds) {
        long value = Math.max(0L, seconds);
        long days = value / 86_400L;
        long hours = (value % 86_400L) / 3_600L;
        long minutes = (value % 3_600L) / 60L;
        return days + " ngày " + hours + " giờ " + minutes + " phút";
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

    private static final class StatsHolder implements InventoryHolder {
        private final UUID viewerId;
        private Inventory inventory;

        private StatsHolder(UUID viewerId) {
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
