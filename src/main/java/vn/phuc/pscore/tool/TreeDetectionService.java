package vn.phuc.pscore.tool;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public final class TreeDetectionService {

    private static final int MAX_LOGS = 256;
    private static final int MAX_LEAVES = 4096;
    private static final int LEAF_RADIUS = 4;

    private static final BlockFace[] DIRECTIONS = {
            BlockFace.UP,
            BlockFace.DOWN,
            BlockFace.NORTH,
            BlockFace.SOUTH,
            BlockFace.EAST,
            BlockFace.WEST
    };

    public TreeBlocks detect(Block start) {
        if (!isLog(start.getType())) {
            return TreeBlocks.empty();
        }

        Set<Block> logs = new LinkedHashSet<>();
        Queue<Block> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();

        queue.add(start);
        visited.add(key(start));

        while (!queue.isEmpty() && logs.size() < MAX_LOGS) {
            Block current = queue.poll();

            if (!isLog(current.getType())) {
                continue;
            }

            logs.add(current);

            for (BlockFace direction : DIRECTIONS) {
                Block next = current.getRelative(direction);
                String key = key(next);

                if (visited.add(key) && isLog(next.getType())) {
                    queue.add(next);
                }
            }
        }

        if (logs.isEmpty()) {
            return TreeBlocks.empty();
        }

        Set<Block> leaves = new LinkedHashSet<>();

        for (Block log : logs) {
            collectLeaves(log, leaves);

            if (leaves.size() >= MAX_LEAVES) {
                break;
            }
        }

        leaves.removeAll(logs);

        return new TreeBlocks(
                new ArrayList<>(logs),
                new ArrayList<>(leaves)
        );
    }

    private void collectLeaves(Block log, Set<Block> leaves) {
        for (int x = -LEAF_RADIUS; x <= LEAF_RADIUS; x++) {
            for (int y = -LEAF_RADIUS; y <= LEAF_RADIUS; y++) {
                for (int z = -LEAF_RADIUS; z <= LEAF_RADIUS; z++) {
                    if (leaves.size() >= MAX_LEAVES) {
                        return;
                    }

                    Block candidate = log.getRelative(x, y, z);

                    if (Tag.LEAVES.isTagged(candidate.getType())) {
                        leaves.add(candidate);
                    }
                }
            }
        }
    }

    private boolean isLog(Material material) {
        return Tag.LOGS.isTagged(material);
    }

    private String key(Block block) {
        return block.getWorld().getUID()
                + ":" + block.getX()
                + ":" + block.getY()
                + ":" + block.getZ();
    }

    public record TreeBlocks(
            List<Block> logs,
            List<Block> leaves
    ) {
        public static TreeBlocks empty() {
            return new TreeBlocks(List.of(), List.of());
        }

        public boolean isEmpty() {
            return logs.isEmpty();
        }
    }
          }
