package vn.phuc.pscore.sell.menu;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.sell.SellPriceCatalog;
import vn.phuc.pscore.sell.SellQuote;

import java.util.List;
import java.util.Objects;

public final class SellMenuRenderer {

    private final SellPriceCatalog catalog;

    public SellMenuRenderer(SellPriceCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog);
    }

    public Inventory renderDeposit(
            Player player,
            SellMenuSession session
    ) {
        SellMenuHolder holder = new SellMenuHolder(
                player.getUniqueId(),
                SellMenuType.DEPOSIT
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                SellMenuSettings.INVENTORY_SIZE,
                SellMenuText.title(SellMenuType.DEPOSIT)
        );

        holder.bind(inventory);

        for (int slot = SellMenuSettings.DEPOSIT_SLOT_COUNT;
             slot < SellMenuSettings.INVENTORY_SIZE;
             slot++) {

            inventory.setItem(
                    slot,
                    SellMenuItemFactory.button(
                            Material.GRAY_STAINED_GLASS_PANE,
                            "§r ",
                            List.of()
                    )
            );
        }

        inventory.setItem(
                SellMenuSettings.RETURN_SLOT,
                SellMenuItemFactory.button(
                        Material.CHEST,
                        "§eLấy vật phẩm ra",
                        List.of(
                                "§7Đưa toàn bộ vật phẩm về túi đồ"
                        )
                )
        );

        holder.setAction(
                SellMenuSettings.RETURN_SLOT,
                SellMenuAction.RETURN_ITEMS
        );

        inventory.setItem(
                SellMenuSettings.PREVIEW_SLOT,
                SellMenuItemFactory.button(
                        Material.GOLD_INGOT,
                        "§aXem báo giá",
                        List.of(
                                "§7Kiểm tra các vật phẩm đã bỏ vào"
                        )
                )
        );

        holder.setAction(
                SellMenuSettings.PREVIEW_SLOT,
                SellMenuAction.PREVIEW
        );

        inventory.setItem(
                SellMenuSettings.CLOSE_SLOT,
                SellMenuItemFactory.button(
                        Material.BARRIER,
                        "§cĐóng",
                        List.of(
                                "§7Vật phẩm sẽ được trả về túi"
                        )
                )
        );

        holder.setAction(
                SellMenuSettings.CLOSE_SLOT,
                SellMenuAction.CLOSE
        );

        return inventory;
    }

    public Inventory renderConfirm(
            Player player,
            SellMenuSession session,
            SellQuote quote
    ) {
        SellMenuHolder holder = new SellMenuHolder(
                player.getUniqueId(),
                SellMenuType.CONFIRM
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                SellMenuSettings.INVENTORY_SIZE,
                SellMenuText.title(SellMenuType.CONFIRM)
        );

        holder.bind(inventory);

        ItemStack filler = SellMenuItemFactory.button(
                Material.GRAY_STAINED_GLASS_PANE,
                "§r ",
                List.of()
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }

        inventory.setItem(
                13,
                SellMenuItemFactory.quote(quote)
        );

        inventory.setItem(
                SellMenuSettings.CONFIRM_SLOT,
                SellMenuItemFactory.button(
                        Material.LIME_CONCRETE,
                        "§aXÁC NHẬN BÁN",
                        List.of(
                                "§7Nhận: §a"
                                        + SellMenuText.money(
                                                quote.getTotalPrice()
                                        )
                        )
                )
        );

        holder.setAction(
                SellMenuSettings.CONFIRM_SLOT,
                SellMenuAction.CONFIRM
        );

        inventory.setItem(
                SellMenuSettings.CANCEL_SLOT,
                SellMenuItemFactory.button(
                        Material.RED_CONCRETE,
                        "§cQUAY LẠI",
                        List.of(
                                "§7Tiếp tục chỉnh vật phẩm"
                        )
                )
        );

        holder.setAction(
                SellMenuSettings.CANCEL_SLOT,
                SellMenuAction.CANCEL
        );

        return inventory;
    }

    public SellPriceCatalog getCatalog() {
        return catalog;
    }
}
