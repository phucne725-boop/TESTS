package vn.phuc.pscore.auction;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public final class AuctionMenuItemFactory {

    private AuctionMenuItemFactory() {
    }

    public static ItemStack button(
            Material material,
            String name,
            List<String> lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        meta.displayName(Component.text(name));

        if (lore != null && !lore.isEmpty()) {
            List<Component> lines = new ArrayList<>();

            for (String line : lore) {
                lines.add(Component.text(line));
            }

            meta.lore(lines);
        }

        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack listing(AuctionListing listing) {
        ItemStack item = listing.getItemData().toItemStack();
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.displayName(Component.text(
                    "§f" + AuctionMenuText.materialName(
                            listing.getItemData().getMaterialKey()
                    )
            ));

            List<Component> lore = new ArrayList<>();

            lore.add(Component.text(
                    "§7Số lượng: §f" + listing.getQuantity()
            ));

            lore.add(Component.text(
                    "§7Giá: §a" + AuctionMenuText.formatMoney(
                            listing.getPrice().getAmount()
                    )
            ));

            lore.add(Component.text(
                    "§eNhấn để xem tin đăng"
            ));

            meta.lore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }
}
