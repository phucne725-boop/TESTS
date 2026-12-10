package vn.phuc.pscore.sell.menu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.sell.SellQuote;

import java.util.ArrayList;
import java.util.List;

public final class SellMenuItemFactory {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private SellMenuItemFactory() {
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
            meta.lore(
                    lore.stream()
                            .map(LEGACY::deserialize)
                            .toList()
            );
        }

        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack quote(SellQuote quote) {
        List<Component> lore = new ArrayList<>();

        quote.getLines().forEach(line ->
                lore.add(
                        LEGACY.deserialize(
                                "§7"
                                        + SellMenuText.materialName(
                                                line.getMaterial()
                                        )
                                        + " x"
                                        + line.getAmount()
                                        + " §8| §a"
                                        + SellMenuText.money(
                                                line.getTotalPrice()
                                        )
                        )
                )
        );

        lore.add(
                LEGACY.deserialize(
                        "§7Tổng nhận: §a"
                                + SellMenuText.money(
                                        quote.getTotalPrice()
                                )
                )
        );

        ItemStack item = new ItemStack(Material.GOLD_INGOT);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.displayName(
                    LEGACY.deserialize("§aBáo giá bán")
            );

            meta.lore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }
}
