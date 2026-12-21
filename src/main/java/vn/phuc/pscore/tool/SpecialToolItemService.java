
package vn.phuc.pscore.tool;

import org.bukkit.ChatColor;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public final class SpecialToolItemService {

    private final SpecialToolKeys keys;

    public SpecialToolItemService(SpecialToolKeys keys) {
        this.keys = keys;
    }

    public SpecialToolType getType(ItemStack item) {
        if (item == null
                || item.getType().isAir()
                || !item.hasItemMeta()) {
            return null;
        }

        PersistentDataContainer data =
                item.getItemMeta().getPersistentDataContainer();

        return SpecialToolType.fromId(
                data.get(
                        keys.toolType(),
                        PersistentDataType.STRING
                )
        );
    }

    public boolean isSpecialTool(ItemStack item) {
        return getType(item) != null;
    }

    public long getExpiry(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return 0L;
        }

        return item.getItemMeta()
                .getPersistentDataContainer()
                .getOrDefault(
                        keys.expiresAt(),
                        PersistentDataType.LONG,
                        0L
                );
    }

    public boolean isPermanent(ItemStack item) {
        return isSpecialTool(item)
                && getExpiry(item) == Long.MAX_VALUE;
    }

    public boolean isExpired(ItemStack item) {
        long expiry = getExpiry(item);

        return isSpecialTool(item)
                && expiry != Long.MAX_VALUE
                && (
                        expiry <= 0L
                                || System.currentTimeMillis() >= expiry
                );
    }

    public boolean removeExpired(ItemStack item) {
        if (!isExpired(item)) {
            return false;
        }

        item.setAmount(0);
        return true;
    }

    /** Refreshes timed Eco lore; permanent Survival tools always display Vĩnh viễn. */
    public boolean updateRemainingLore(ItemStack item) {
        if (!isSpecialTool(item) || isExpired(item)) {
            return false;
        }

        String remainingText;

        if (isPermanent(item)) {
            remainingText =
                    ChatColor.GREEN + "Thời hạn: Vĩnh viễn";
        } else {
            long remainingSeconds = Math.max(
                    0L,
                    (
                            getExpiry(item)
                                    - System.currentTimeMillis()
                                    + 999L
                    ) / 1000L
            );

            remainingText = ChatColor.YELLOW
                    + "Còn lại: "
                    + formatRemaining(remainingSeconds);
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }

        List<String> lore = meta.hasLore()
                ? new ArrayList<>(meta.getLore())
                : new ArrayList<>();

        int found = -1;

        for (int index = 0; index < lore.size(); index++) {
            String plain = ChatColor.stripColor(lore.get(index));

            if (plain.startsWith("Còn lại:")
                    || plain.startsWith("Thời hạn:")) {
                found = index;
                break;
            }
        }

        if (found >= 0 && remainingText.equals(lore.get(found))) {
            return false;
        }

        if (found >= 0) {
            lore.set(found, remainingText);
        } else {
            lore.add(
                    Math.min(1, lore.size()),
                    remainingText
            );
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return true;
    }

    private String formatRemaining(long seconds) {
        long days = seconds / 86_400L;
        long hours = (seconds % 86_400L) / 3_600L;
        long minutes = (seconds % 3_600L) / 60L;
        long remainder = seconds % 60L;

        if (days > 0L) {
            return days + " ngày " + hours + " giờ";
        }

        if (hours > 0L) {
            return hours + " giờ " + minutes + " phút";
        }

        if (minutes > 0L) {
            return minutes + " phút " + remainder + " giây";
        }

        return remainder + " giây";
    }

    public boolean hasValidToolId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }

        String id = item.getItemMeta()
                .getPersistentDataContainer()
                .get(
                        keys.toolId(),
                        PersistentDataType.STRING
                );

        return id != null && !id.isBlank();
    }
}
