
package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Existing Eco special-tool purchase menu, now opened by the Eco Tool NPC. */
public final class SpecialToolMenuController implements Listener {

    private final SpecialToolPurchaseService purchases;
    private final RoleDisplayService roles;

    public SpecialToolMenuController(
            SpecialToolPurchaseService purchases,
            RoleDisplayService roles
    ) {
        this.purchases = Objects.requireNonNull(purchases, "purchases");
        this.roles = Objects.requireNonNull(roles, "roles");
    }

    public void open(Player player) {
        if (!roles.hasAnyRole(player)) {
            player.sendMessage(
                    "§cChỉ người chơi có rank còn hiệu lực mới được sử dụng NPC Tool Eco."
            );
            return;
        }

        SpecialToolMenuHolder holder = new SpecialToolMenuHolder();
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                ChatColor.DARK_GREEN + "Công cụ đặc biệt Eco"
        );
        holder.setInventory(inventory);

        inventory.setItem(10, createIcon(
                SpecialToolType.SILK_TOUCH_PICKAXE,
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
                SpecialToolType.FORTUNE_PICKAXE,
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
                SpecialToolType.TREE_AXE,
                "§aRìu chặt cây",
                List.of(
                        "§7Chặt cây tự động",
                        "§6Giá: §e10.000.000$",
                        "§cThời hạn: 12 giờ",
                        "§aNhấn để mua"
                )
        ));
        inventory.setItem(16, createIcon(
                SpecialToolType.CHEST_SELL_AXE,
                "§eRìu bán đồ trong rương",
                List.of(
                        "§7Bán vật phẩm có giá trong rương",
                        "§7Không phá rương",
                        "§6Giá: §e10.000.000$",
                        "§cThời hạn: 12 giờ",
                        "§aNhấn để mua"
                )
        ));

        player.openInventory(inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof SpecialToolMenuHolder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory() != top) {
            return;
        }

        if (!roles.hasAnyRole(player)) {
            player.closeInventory();
            player.sendMessage(
                    "§cRank của bạn không còn hiệu lực; không thể mua công cụ."
            );
            return;
        }

        SpecialToolType type = switch (event.getRawSlot()) {
            case 10 -> SpecialToolType.SILK_TOUCH_PICKAXE;
            case 12 -> SpecialToolType.FORTUNE_PICKAXE;
            case 14 -> SpecialToolType.TREE_AXE;
            case 16 -> SpecialToolType.CHEST_SELL_AXE;
            default -> null;
        };

        if (type != null && purchases.purchase(player, type)) {
            player.closeInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof SpecialToolMenuHolder) {
            event.setCancelled(true);
        }
    }

    private ItemStack createIcon(
            SpecialToolType type,
            String name,
            List<String> description
    ) {
        ItemStack item = new ItemStack(type.getMaterial());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            List<String> lore = new ArrayList<>(description);
            lore.add(" ");
            lore.add("§8Mã: §7" + type.getId());
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
}
