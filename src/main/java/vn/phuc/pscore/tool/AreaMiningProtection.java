package vn.phuc.pscore.tool;

import org.bukkit.Material;
import org.bukkit.block.Block;

import java.util.Set;

public final class AreaMiningProtection {

    private static final Set<Material> FORBIDDEN = Set.of(
            Material.BEDROCK,
            Material.END_PORTAL,
            Material.END_GATEWAY,
            Material.END_PORTAL_FRAME,
            Material.BARRIER,
            Material.STRUCTURE_BLOCK,
            Material.STRUCTURE_VOID,
            Material.JIGSAW,
            Material.REINFORCED_DEEPSLATE,
            Material.COMMAND_BLOCK,
            Material.CHAIN_COMMAND_BLOCK,
            Material.REPEATING_COMMAND_BLOCK
    );

    public boolean canMine(Block block) {
        if (block == null || block.getType().isAir()) {
            return false;
        }

        Material material = block.getType();

        if (FORBIDDEN.contains(material)) {
            return false;
        }

        return material.isBlock()
                && material.isSolid()
                && !block.isLiquid();
    }
}
