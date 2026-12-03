package vn.phuc.pscore.tool;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class AreaMiningService {

    private final AreaMiningProtection protection;
    private final SpecialToolDurabilityService durability;

    public AreaMiningService(
            AreaMiningProtection protection,
            SpecialToolDurabilityService durability
    ) {
        this.protection = protection;
        this.durability = durability;
    }

    public List<Block> getArea(
            Block center,
            BlockFace face
    ) {
        List<Block> blocks = new ArrayList<>();

        for (int first = -1; first <= 1; first++) {
            for (int second = -1; second <= 1; second++) {
                if (first == 0 && second == 0) {
                    continue;
                }

                Block target;

                if (face == BlockFace.UP || face == BlockFace.DOWN) {
                    target = center.getRelative(
                            first,
                            0,
                            second
                    );
                } else if (
                        face == BlockFace.NORTH
                                || face == BlockFace.SOUTH
                ) {
                    target = center.getRelative(
                            first,
                            second,
                            0
                    );
                } else {
                    target = center.getRelative(
                            0,
                            first,
                            second
                    );
                }

                blocks.add(target);
            }
        }

        return blocks;
    }

    public int mineArea(
            Player player,
            Block center,
            BlockFace face,
            ItemStack tool
    ) {
        int broken = 0;

        for (Block block : getArea(center, face)) {
            if (!protection.canMine(block)) {
                continue;
            }

            BlockBreakEvent event =
                    new BlockBreakEvent(block, player);

            event.setDropItems(false);

            player.getServer()
                    .getPluginManager()
                    .callEvent(event);

            if (event.isCancelled()) {
                continue;
            }

            List<ItemStack> drops = new ArrayList<>(
                    block.getDrops(tool, player)
            );

            int experience = event.getExpToDrop();

            block.setType(Material.AIR, false);

            for (ItemStack drop : drops) {
                if (drop != null && !drop.getType().isAir()) {
                    block.getWorld().dropItemNaturally(
                            block.getLocation(),
                            drop
                    );
                }
            }

            if (experience > 0) {
                block.getWorld().spawn(
                        block.getLocation().add(0.5, 0.5, 0.5),
                        ExperienceOrb.class,
                        orb -> orb.setExperience(experience)
                );
            }

            durability.damage(tool, player, 1);
            broken++;

            // Kiểm tra item thực tế trong tay vì biến tool
            // có thể vẫn giữ tham chiếu tới ItemStack cũ.
            ItemStack current =
                    player.getInventory().getItemInMainHand();

            if (current == null || current.getType().isAir()) {
                break;
            }
        }

        return broken;
    }
            }
