package vn.phuc.pscore.auction.order;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.economy.MoneyFormatter;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class OrderMenuItemFactory {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern(
                    "dd/MM HH:mm",
                    Locale.ROOT
            );

    private OrderMenuItemFactory() {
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

        meta.displayName(
                LEGACY.deserialize(name)
        );

        if (lore != null && !lore.isEmpty()) {
            List<Component> lines = new ArrayList<>();

            for (String line : lore) {
                lines.add(
                        LEGACY.deserialize(line)
                );
            }

            meta.lore(lines);
        }

        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack orderItem(OrderListing order) {
        Material material = resolveMaterial(
                order.getMaterialKey()
        );

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        OfflinePlayer owner = Bukkit.getOfflinePlayer(
                order.getOwnerUuid()
        );

        String ownerName = owner.getName() == null
                ? "Người chơi"
                : owner.getName();

        String itemName = displayMaterial(
                order.getMaterialKey()
        );

        String created = TIME_FORMAT.format(
                Instant.ofEpochMilli(order.getCreatedAt())
                        .atZone(ZoneId.systemDefault())
        );

        meta.displayName(
                LEGACY.deserialize(
                        "§e" + itemName
                )
        );

        List<Component> lore = new ArrayList<>();

        lore.add(
                LEGACY.deserialize(
                        "§7Người đặt: §f" + ownerName
                )
        );

        lore.add(
                LEGACY.deserialize(
                        "§7Cần mua: §f"
                                + order.getRemainingQuantity()
                                + "§7/§f"
                                + order.getRequestedQuantity()
                )
        );

        lore.add(
                LEGACY.deserialize(
                        "§7Giá mỗi món: §a"
                                + MoneyFormatter.format(
                                        order.getUnitPrice()
                                )
                )
        );

        lore.add(
                LEGACY.deserialize(
                        "§7Đã giao: §f"
                                + order.getDeliveredQuantity()
                )
        );

        lore.add(
                LEGACY.deserialize(
                        "§7Tạo lúc: §f" + created
                )
        );

        Map<String, Integer> requiredEnchantments =
                order.getRequiredEnchantments();

        if (!requiredEnchantments.isEmpty()) {
            lore.add(
                    LEGACY.deserialize(
                            "§dYêu cầu enchantment:"
                    )
            );

            requiredEnchantments.forEach(
                    (key, level) -> lore.add(
                            LEGACY.deserialize(
                                    "§7• §f"
                                            + enchantmentName(key)
                                            + " §7cấp §f"
                                            + level
                            )
                    )
            );
        }

        lore.add(
                LEGACY.deserialize(
                        "§eNhấn để xem thông tin đơn"
                )
        );

        meta.lore(lore);
        item.setItemMeta(meta);

        return item;
    }

    public static ItemStack materialItem(Material material) {
        String name = displayMaterial(
                "minecraft:"
                        + material.name().toLowerCase(Locale.ROOT)
        );

        return button(
                material,
                "§f" + name,
                List.of(
                        "§eNhấn để chọn vật phẩm này"
                )
        );
    }

    public static ItemStack resolveItem(String materialKey) {
        return new ItemStack(
                resolveMaterial(materialKey)
        );
    }

    public static String displayMaterial(String materialKey) {
        String value = materialKey == null
                ? "unknown"
                : materialKey;

        String raw = value.startsWith("minecraft:")
                ? value.substring("minecraft:".length())
                : value;

        return switch (raw) {
            case "diamond" -> "Kim cương";
            case "iron_ingot" -> "Thỏi sắt";
            case "gold_ingot" -> "Thỏi vàng";
            case "copper_ingot" -> "Thỏi đồng";
            case "netherite_ingot" -> "Thỏi Netherite";
            case "emerald" -> "Ngọc lục bảo";
            case "coal" -> "Than";
            case "redstone" -> "Đá đỏ";
            case "lapis_lazuli" -> "Ngọc lưu ly";
            case "oak_planks" -> "Ván gỗ sồi";
            case "spruce_planks" -> "Ván gỗ vân sam";
            case "stone" -> "Đá";
            case "cobblestone" -> "Đá cuội";
            case "dirt" -> "Đất";
            case "sand" -> "Cát";
            case "wind_charge" -> "Wind Charge";
            case "water_bucket" -> "Xô nước";
            default -> titleCase(
                    raw.replace('_', ' ')
            );
        };
    }

    private static String enchantmentName(String key) {
        if (key == null || key.isBlank()) {
            return "Unknown";
        }

        int separator = key.indexOf(':');

        String raw = separator >= 0
                ? key.substring(separator + 1)
                : key;

        return titleCase(
                raw.replace('_', ' ')
        );
    }

    private static Material resolveMaterial(String key) {
        if (key == null || key.isBlank()) {
            return Material.BARRIER;
        }

        String raw = key.startsWith("minecraft:")
                ? key.substring("minecraft:".length())
                : key;

        Material material = Material.matchMaterial(raw);

        return material == null || !material.isItem()
                ? Material.BARRIER
                : material;
    }

    private static String titleCase(String value) {
        StringBuilder output = new StringBuilder();

        for (String word : value.split("\\s+")) {
            if (word.isBlank()) {
                continue;
            }

            if (!output.isEmpty()) {
                output.append(' ');
            }

            output.append(
                    Character.toUpperCase(word.charAt(0))
            );

            if (word.length() > 1) {
                output.append(
                        word.substring(1)
                );
            }
        }

        return output.toString();
    }
        }
