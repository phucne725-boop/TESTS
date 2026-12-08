package vn.phuc.pscore.tool;

import org.bukkit.ChatColor;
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

    private static final long DURATION_MILLIS = 12L * 60L * 60L * 1000L;
    private static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
                    .withZone(ZoneId.systemDefault());

    private final SpecialToolKeys keys;

    public SpecialToolFactory(SpecialToolKeys keys) {
        this.keys = keys;
    }

    public ItemStack create(SpecialToolType type) {
        return create(type, System.currentTimeMillis() + DURATION_MILLIS);
    }

    public ItemStack create(SpecialToolType type, long expiresAt) {
        ItemStack item = new ItemStack(type.getMaterial());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            throw new IllegalStateException("Could not create special tool metadata.");
        }

        meta.setDisplayName(
                ChatColor.GOLD.toString() + ChatColor.BOLD + type.getDisplayName()
        );

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Công cụ đặc biệt của PS-SMP");
        lore.add(ChatColor.YELLOW + "Còn lại: 12 giờ");
        lore.add(ChatColor.GRAY + "Thời hạn chạy liên tục, kể cả khi ngoại tuyến hoặc cất trong rương/AH");
        lore.add(ChatColor.GRAY + "Không thể làm mới thời hạn bằng cách đổi tên");
        lore.add(ChatColor.DARK_GRAY + "Mã công cụ: " + UUID.randomUUID());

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
                lore.add(ChatColor.GREEN + "Chặt cây tự động");
                meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            }
            case CHEST_SELL_AXE -> {
                lore.add(ChatColor.GREEN + "Bán vật phẩm có thể bán trong rương");
                meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            }
        }

        lore.add(ChatColor.RED + "Hết hạn: " + EXPIRY_FORMAT.format(Instant.ofEpochMilli(expiresAt)));
        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

        meta.getPersistentDataContainer().set(
                keys.toolType(), PersistentDataType.STRING, type.getId());
        meta.getPersistentDataContainer().set(
                keys.expiresAt(), PersistentDataType.LONG, expiresAt);
        meta.getPersistentDataContainer().set(
                keys.toolId(), PersistentDataType.STRING, UUID.randomUUID().toString());

        item.setItemMeta(meta);
        return item;
    }
}
