package vn.phuc.pscore.tool;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class TreeFellingService {

    private final TreeDetectionService detection;
    private final SpecialToolDurabilityService durability;

    public TreeFellingService(
            TreeDetectionService detection,
            SpecialToolDurabilityService durability
    ) {
        this.detection = detection;
        this.durability = durability;
    }

    public int fell(
            Player player,
            Block start,
            ItemStack tool
    ) {
        TreeDetectionService.TreeBlocks tree =
                detection.detect(start);

        if (tree.isEmpty()) {
            return 0;
        }

        int broken = 0;

        for (Block log : tree.logs()) {
            if (log.equals(start) || log.getType().isAir()) {
                continue;
            }

            if (breakBlock(player, log, tool)) {
                broken++;

                durability.damage(tool, player, 1);

                if (mainHandIsEmpty(player)) {
                    return broken;
                }
            }
        }

        for (Block leaf : tree.leaves()) {
            if (leaf.getType().isAir()) {
                continue;
            }

            if (breakBlock(player, leaf, tool)) {
                broken++;
            }
        }

        return broken;
    }

    private boolean breakBlock(
            Player player,
            Block block,
            ItemStack tool
    ) {
        BlockBreakEvent event =
                new BlockBreakEvent(block, player);

        event.setDropItems(false);

        player.getServer()
                .getPluginManager()
                .callEvent(event);

        if (event.isCancelled()) {
            return false;
        }

        List<ItemStack> drops = new ArrayList<>(
                block.getDrops(tool, player)
        );

        block.setType(Material.AIR, false);

        for (ItemStack drop : drops) {
            if (drop != null && !drop.getType().isAir()) {
                block.getWorld().dropItemNaturally(
                        block.getLocation(),
                        drop
                );
            }
        }

        return true;
    }

    private boolean mainHandIsEmpty(Player player) {
        ItemStack current =
                player.getInventory().getItemInMainHand();

        return current == null || current.getType().isAir();
    }
}
