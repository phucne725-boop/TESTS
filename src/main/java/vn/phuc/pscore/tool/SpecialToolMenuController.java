package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public final class SpecialToolMenuController implements Listener {

    private final SpecialToolPurchaseService purchases;

    public SpecialToolMenuController(
            SpecialToolPurchaseService purchases
    ) {
        this.purchases = purchases;
    }

    public void open(Player player) {
        SpecialToolMenuHolder holder = new SpecialToolMenuHolder();

        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                ChatColor.DARK_GREEN + "Công cụ đặc biệt"
        );

        holder.setInventory(inventory);

        inventory.setItem(10, createIcon(
                Material.DIAMOND_PICKAXE,
                "§bCuốc 3x3 Silk Touch",
                List.of(
                        "§7Đào khu vực 3x3",
                        "§7Giữ nguyên block khi đào",
                        "§6Giá: §e10.000.000$",
                        "§cThời hạn: 12 giờ",
                        "§aNhấn để mua"
                )
        ));

        inventory.setItem(12, createIcon(
                Material.DIAMOND_PICKAXE,
                "§6Cuốc 3x3 Fortune III",
                List.of(
                        "§7Đào khu vực 3x3",
                        "§7Fortune III",
                        "§6Giá: §e10.000.000$",
                        "§cThời hạn: 12 giờ",
                        "§aNhấn để mua"
                )
        ));

        inventory.setItem(14, createIcon(
                Material.DIAMOND_AXE,
                "§aRìu chặt cây",
                List.of(
                        "§7Chặt cây tự động",
                        "§6Giá: §e10.000.000$",
                        "§cThời hạn: 12 giờ",
                        "§aNhấn để mua"
                )
        ));

        inventory.setItem(16, createIcon(
                Material.GOLDEN_AXE,
                "§eRìu bán đồ trong rương",
                List.of(
                        "§7Bán vật phẩm có giá trong rương",
                        "§7Không bán công cụ đặc biệt",
                        "§6Giá: §e10.000.000$",
                        "§cThời hạn: 12 giờ",
                        "§aNhấn để mua"
                )
        ));

        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SpecialToolMenuHolder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        int slot = event.getRawSlot();

        SpecialToolType type = switch (slot) {
            case 10 -> SpecialToolType.SILK_TOUCH_PICKAXE;
            case 12 -> SpecialToolType.FORTUNE_PICKAXE;
            case 14 -> SpecialToolType.TREE_AXE;
            case 16 -> SpecialToolType.CHEST_SELL_AXE;
            default -> null;
        };

        if (type != null) {
            purchases.purchase(player, type);
            player.closeInventory();
        }
    }

    private ItemStack createIcon(
            Material material,
            String name,
            List<String> lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }
      }
