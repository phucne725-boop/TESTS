
package vn.phuc.pscore.tool;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SpecialToolFactory {

    private static final long DURATION_MILLIS =
            12L * 60L * 60L * 1000L;

    private static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
                    .withZone(ZoneId.systemDefault());

    private final SpecialToolKeys keys;

    public SpecialToolFactory(SpecialToolKeys keys) {
        this.keys = keys;
    }

    /** Eco purchases retain their original 12-hour lifetime. */
    public ItemStack create(SpecialToolType type) {
        return create(
                type,
                System.currentTimeMillis() + DURATION_MILLIS
        );
    }

    public ItemStack create(
            SpecialToolType type,
            long expiresAt
    ) {
        return createItem(
                type,
                type.getMaterial(),
                type.getDisplayName(),
                expiresAt,
                false,
                false
        );
    }

    /** Survival-crafted tools are permanent and are limited by the daily craft table. */
    public ItemStack createSurvivalCrafted(SpecialToolType type) {
        Material material;
        String displayName;

        switch (type) {
            case SILK_TOUCH_PICKAXE -> {
                material = Material.NETHERITE_PICKAXE;
                displayName = "Cuốc Netherite 3x3 Silk Touch";
            }
            case FORTUNE_PICKAXE -> {
                material = Material.NETHERITE_PICKAXE;
                displayName = "Cuốc Netherite 3x3 Fortune III";
            }
            case TREE_AXE -> {
                material = Material.NETHERITE_AXE;
                displayName = "Rìu Netherite chặt cả cây";
            }
            case CHEST_SELL_AXE -> throw new IllegalArgumentException(
                    "Chest selling axe is not available in Survival crafting."
            );
            default -> throw new IllegalArgumentException(
                    "Unsupported Survival special tool: " + type
            );
        }

        return createItem(
                type,
                material,
                displayName,
                Long.MAX_VALUE,
                true,
                true
        );
    }

    private ItemStack createItem(
            SpecialToolType type,
            Material material,
            String displayName,
            long expiresAt,
            boolean survivalCrafted,
            boolean permanent
    ) {
        if (type == null || material == null) {
            throw new IllegalArgumentException(
                    "Special tool type/material is required."
            );
        }

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            throw new IllegalStateException(
                    "Could not create special tool metadata."
            );
        }

        meta.setDisplayName(
                ChatColor.GOLD.toString()
                        + ChatColor.BOLD
                        + displayName
        );

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Công cụ đặc biệt của PS-SMP");

        if (permanent) {
            lore.add(ChatColor.GREEN + "Thời hạn: Vĩnh viễn");
            lore.add(
                    ChatColor.GRAY
                            + "Tool chế tạo tại NPC Survival – không hết hạn theo thời gian."
            );
        } else {
            lore.add(ChatColor.YELLOW + "Còn lại: 12 giờ");
            lore.add(
                    ChatColor.GRAY
                            + "Thời hạn chạy liên tục, kể cả khi ngoại tuyến hoặc cất trong rương/AH"
            );
            lore.add(
                    ChatColor.GRAY
                            + "Không thể làm mới thời hạn bằng cách đổi tên"
            );
        }

        lore.add(
                ChatColor.DARK_GRAY
                        + "Mã công cụ: "
                        + UUID.randomUUID()
        );

        switch (type) {
            case SILK_TOUCH_PICKAXE -> {
                lore.add(ChatColor.AQUA + "Đào khu vực 3x3");
                lore.add(ChatColor.GREEN + "Silk Touch");

                meta.addEnchant(Enchantment.SILK_TOUCH, 1, true);
                meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            }

            case FORTUNE_PICKAXE -> {
                lore.add(ChatColor.AQUA + "Đào khu vực 3x3");
                lore.add(ChatColor.GREEN + "Fortune III");

                meta.addEnchant(Enchantment.FORTUNE, 3, true);
                meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            }

            case TREE_AXE -> {
                lore.add(
                        ChatColor.GREEN
                                + "Chặt toàn bộ cây và lá trong phạm vi nhận diện"
                );

                meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            }

            case CHEST_SELL_AXE -> {
                lore.add(
                        ChatColor.GREEN
                                + "Bán vật phẩm có thể bán trong rương"
                );

                meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            }
        }

        if (survivalCrafted) {
            meta.addEnchant(Enchantment.MENDING, 1, true);
            lore.add(ChatColor.GREEN + "Mending I");

            if (type == SpecialToolType.TREE_AXE) {
                meta.addEnchant(Enchantment.SILK_TOUCH, 1, true);
                lore.add(ChatColor.GREEN + "Silk Touch I");
            }

            lore.add(
                    ChatColor.DARK_AQUA
                            + "Chế tạo tại NPC Tool Survival"
            );
        }

        if (!permanent) {
            lore.add(
                    ChatColor.RED + "Hết hạn: "
                            + EXPIRY_FORMAT.format(
                                    Instant.ofEpochMilli(expiresAt)
                            )
            );
        }

        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

        meta.getPersistentDataContainer().set(
                keys.toolType(),
                PersistentDataType.STRING,
                type.getId()
        );

        meta.getPersistentDataContainer().set(
                keys.expiresAt(),
                PersistentDataType.LONG,
                expiresAt
        );

        meta.getPersistentDataContainer().set(
                keys.toolId(),
                PersistentDataType.STRING,
                UUID.randomUUID().toString()
        );

        item.setItemMeta(meta);
        return item;
    }
}
