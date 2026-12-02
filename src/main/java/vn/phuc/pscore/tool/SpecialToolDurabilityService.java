package vn.phuc.pscore.tool;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

public final class SpecialToolDurabilityService {

    public void damage(
            ItemStack tool,
            Player player,
            int amount
    ) {
        if (tool == null || tool.getType().isAir() || amount <= 0) {
            return;
        }

        ItemMeta meta = tool.getItemMeta();

        if (!(meta instanceof Damageable damageable)) {
            return;
        }

        int maxDurability = tool.getType().getMaxDurability();

        if (maxDurability <= 0) {
            return;
        }

        int nextDamage = damageable.getDamage() + amount;

        if (nextDamage >= maxDurability) {
            player.getInventory().setItemInMainHand(null);
            player.sendMessage("§cCông cụ đặc biệt đã bị hỏng.");
            return;
        }

        damageable.setDamage(nextDamage);
        tool.setItemMeta(meta);
    }
}
