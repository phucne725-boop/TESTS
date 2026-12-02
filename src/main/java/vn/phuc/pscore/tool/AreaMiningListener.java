package vn.phuc.pscore.tool;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class AreaMiningListener implements Listener {

    private final SpecialToolItemService items;
    private final AreaMiningService mining;
    private final Set<UUID> processing = new HashSet<>();

    public AreaMiningListener(
            SpecialToolItemService items,
            AreaMiningService mining
    ) {
        this.items = items;
        this.mining = mining;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        if (processing.contains(playerId)) {
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();
        SpecialToolType type = items.getType(tool);

        if (type != SpecialToolType.SILK_TOUCH_PICKAXE
                && type != SpecialToolType.FORTUNE_PICKAXE) {
            return;
        }

        if (items.isExpired(tool)) {
            event.setCancelled(true);
            player.getInventory().setItemInMainHand(null);
            player.sendMessage("§cCuốc đặc biệt đã hết hạn.");
            return;
        }

        processing.add(playerId);

        try {
            mining.mineArea(
                    player,
                    event.getBlock(),
                    player.getTargetBlockFace(5) == null
                            ? org.bukkit.block.BlockFace.UP
                            : player.getTargetBlockFace(5),
                    tool
            );
        } finally {
            processing.remove(playerId);
        }
    }
}
