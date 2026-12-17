package vn.phuc.pscore.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public final class AuctionMenuItemFactory {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private AuctionMenuItemFactory() {
    }

    public static ItemStack button(
            Material material,
            String name,
            List<String> lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        meta.displayName(LEGACY.deserialize(name));

        if (lore != null && !lore.isEmpty()) {
            List<Component> lines = new ArrayList<>();

            for (String line : lore) {
                lines.add(LEGACY.deserialize(line));
            }

            meta.lore(lines);
        }

        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack listing(AuctionListing listing) {
        return listing(listing, false);
    }

    public static ItemStack listing(
            AuctionListing listing,
            boolean quickBuyEnabled
    ) {
        ItemStack item = listing.getItemData().toItemStack();
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        meta.displayName(
                LEGACY.deserialize(
                        "§f" + AuctionMenuText.materialName(
                                listing.getItemData().getMaterialKey()
                        )
                )
        );

        List<Component> lore = new ArrayList<>();

        lore.add(
                LEGACY.deserialize(
                        "§7Số lượng: §f" + listing.getQuantity()
                )
        );

        lore.add(
                LEGACY.deserialize(
                        "§7Giá: §a" + AuctionMenuText.formatMoney(
                                listing.getPrice().getAmount()
                        )
                )
        );

        String sellerName = Bukkit.getOfflinePlayer(
                listing.getSellerUuid()
        ).getName();

        if (sellerName == null || sellerName.isBlank()) {
            String sellerId = listing.getSellerUuid().toString();

            sellerName = sellerId.substring(
                    0,
                    Math.min(8, sellerId.length())
            );
        }

        lore.add(
                LEGACY.deserialize(
                        "§7Người bán: §f" + sellerName
                )
        );

        if (quickBuyEnabled) {
            lore.add(
                    LEGACY.deserialize("§aNhấn để mua ngay")
            );
        } else {
            lore.add(
                    LEGACY.deserialize("§eNhấn 2 lần để mua")
            );
        }

        meta.lore(lore);
        item.setItemMeta(meta);

        return item;
    }

    public static ItemStack ownListing(AuctionListing listing) {
        ItemStack item = listing.getItemData().toItemStack();
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        meta.displayName(
                LEGACY.deserialize(
                        "§f" + AuctionMenuText.materialName(
                                listing.getItemData().getMaterialKey()
                        )
                )
        );

        meta.lore(List.of(
                LEGACY.deserialize(
                        "§7Số lượng: §f" + listing.getQuantity()
                ),
                LEGACY.deserialize(
                        "§7Giá: §a" + AuctionMenuText.formatMoney(
                                listing.getPrice().getAmount()
                        )
                ),
                LEGACY.deserialize("§eNhấn một lần để hủy bán"),
                LEGACY.deserialize("§7Vật phẩm được chuyển vào kho nhận đồ")
        ));

        item.setItemMeta(meta);
        return item;
    }
}
