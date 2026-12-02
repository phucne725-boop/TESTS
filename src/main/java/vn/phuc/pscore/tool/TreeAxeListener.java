package vn.phuc.pscore.tool;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class TreeAxeListener implements Listener {

    private final SpecialToolItemService items;
    private final TreeFellingService felling;
    private final Set<UUID> processing = new HashSet<>();

    public TreeAxeListener(
            SpecialToolItemService items,
            TreeFellingService felling
    ) {
        this.items = items;
        this.felling = felling;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        if (processing.contains(playerId)) {
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();

        if (items.getType(tool) != SpecialToolType.TREE_AXE) {
            return;
        }

        if (items.isExpired(tool)) {
            event.setCancelled(true);
            player.getInventory().setItemInMainHand(null);
            player.sendMessage("§cRìu chặt cây đã hết hạn.");
            return;
        }

        processing.add(playerId);

        try {
            felling.fell(player, event.getBlock(), tool);
        } finally {
            processing.remove(playerId);
        }
    }
}
