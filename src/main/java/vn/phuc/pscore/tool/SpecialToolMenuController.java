package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class SpecialToolMenuController implements Listener {

    private final SpecialToolPurchaseService purchases;

    public SpecialToolMenuController(
            SpecialToolPurchaseService purchases
    ) {
        this.purchases = Objects.requireNonNull(purchases);
    }

    public void open(Player player) {
        SpecialToolMenuHolder holder =
                new SpecialToolMenuHolder();

        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                ChatColor.DARK_GREEN + "Công cụ đặc biệt"
        );

        holder.setInventory(inventory);

        inventory.setItem(
                10,
                createIcon(
                        SpecialToolType.SILK_TOUCH_PICKAXE,
                        "§bCuốc 3x3 Silk Touch",
                        List.of(
                                "§7Đào khu vực 3x3",
                                "§7Giữ nguyên block khi đào",
                                "§6Giá: §e10.000.000$",
                                "§cThời hạn: 12 giờ",
                                "§aNhấn để mua"
                        )
                )
        );

        inventory.setItem(
                12,
                createIcon(
                        SpecialToolType.FORTUNE_PICKAXE,
                        "§6Cuốc 3x3 Fortune III",
                        List.of(
                                "§7Đào khu vực 3x3",
                                "§7Fortune III",
                                "§6Giá: §e10.000.000$",
                                "§cThời hạn: 12 giờ",
                                "§aNhấn để mua"
                        )
                )
        );

        inventory.setItem(
                14,
                createIcon(
                        SpecialToolType.TREE_AXE,
                        "§aRìu chặt cây",
                        List.of(
                                "§7Chặt cây tự động",
                                "§6Giá: §e10.000.000$",
                                "§cThời hạn: 12 giờ",
                                "§aNhấn để mua"
                        )
                )
        );

        inventory.setItem(
                16,
                createIcon(
                        SpecialToolType.CHEST_SELL_AXE,
                        "§eRìu bán đồ trong rương",
                        List.of(
                                "§7Bán vật phẩm có giá trong rương",
                                "§7Không bán công cụ đặc biệt",
                                "§6Giá: §e10.000.000$",
                                "§cThời hạn: 12 giờ",
                                "§aNhấn để mua"
                        )
                )
        );

        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top =
                event.getView().getTopInventory();

        if (!(top.getHolder() instanceof SpecialToolMenuHolder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (event.getClickedInventory() != top) {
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

        if (type == null) {
            return;
        }

        if (purchases.purchase(player, type)) {
            player.closeInventory();
        }
    }

    private ItemStack createIcon(
            SpecialToolType type,
            String name,
            List<String> description
    ) {
        ItemStack item =
                new ItemStack(type.getMaterial());

        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);

            List<String> lore = new java.util.ArrayList<>(
                    description
            );

            lore.add(" ");
            lore.add(
                    "§8Mã: §7" + type.getId()
            );

            meta.setLore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }
    }
