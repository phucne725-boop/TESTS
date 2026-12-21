
package vn.phuc.pscore.npc;

import org.bukkit.Material;
import vn.phuc.pscore.cluster.ClusterId;

import java.util.Arrays;
import java.util.List;

/** The managed NPC types available in the Eco and Survival clusters. */
public enum NpcType {
    ECO_TOOL("eco_tool", ClusterId.ECO, "NPC Tool Eco", Material.DIAMOND_PICKAXE),
    ECO_AH("eco_ah", ClusterId.ECO, "NPC AH Eco", Material.CHEST),
    ECO_ORDER("eco_order", ClusterId.ECO, "NPC Order Eco", Material.WRITABLE_BOOK),
    SURVIVAL_TOOL("survival_tool", ClusterId.SURVIVAL, "NPC Tool Survival", Material.NETHERITE_PICKAXE),
    SURVIVAL_KIT("survival_kit", ClusterId.SURVIVAL, "NPC Kit Survival", Material.IRON_CHESTPLATE),
    SURVIVAL_QUEST("survival_quest", ClusterId.SURVIVAL, "NPC Nhiệm Vụ", Material.KNOWLEDGE_BOOK);

    private final String key;
    private final ClusterId cluster;
    private final String displayName;
    private final Material icon;

    NpcType(String key, ClusterId cluster, String displayName, Material icon) {
        this.key = key;
        this.cluster = cluster;
        this.displayName = displayName;
        this.icon = icon;
    }

    public String key() {
        return key;
    }

    public ClusterId cluster() {
        return cluster;
    }

    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }

    public static NpcType fromKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(type -> type.key.equalsIgnoreCase(key.trim()))
                .findFirst()
                .orElse(null);
    }

    public static List<NpcType> forCluster(ClusterId cluster) {
        return Arrays.stream(values())
                .filter(type -> type.cluster == cluster)
                .toList();
    }
}
