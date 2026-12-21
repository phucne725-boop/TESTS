
package vn.phuc.pscore.quest;

import org.bukkit.Material;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The complete catalog of 20 Survival daily quests and their rewards. */
public enum DailyQuestDefinition {

    ZOMBIE_HUNTER(
            "zombie_hunter",
            "Thợ săn Zombie",
            "Giết 100 Zombie.",
            Objective.KILL_ENTITY,
            "ZOMBIE",
            100,
            reward(Material.NETHERITE_INGOT, 1)
    ),

    NIGHT_SNIPER(
            "night_sniper",
            "Xạ thủ bóng đêm",
            "Giết 80 Skeleton.",
            Objective.KILL_ENTITY,
            "SKELETON",
            80,
            reward(Material.ENCHANTED_GOLDEN_APPLE, 1)
    ),

    CREEPER_HUNTER(
            "creeper_hunter",
            "Kẻ săn Creeper",
            "Giết 50 Creeper.",
            Objective.KILL_ENTITY,
            "CREEPER",
            50,
            reward(Material.TOTEM_OF_UNDYING, 1)
    ),

    ENDERMAN_HUNTER(
            "enderman_hunter",
            "Thợ săn Enderman",
            "Giết 40 Enderman.",
            Objective.KILL_ENTITY,
            "ENDERMAN",
            40,
            reward(Material.SHULKER_BOX, 1)
    ),

    NETHER_CONQUEROR(
            "nether_conqueror",
            "Kẻ chinh phục Nether",
            "Giết 50 Blaze.",
            Objective.KILL_ENTITY,
            "BLAZE",
            50,
            reward(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 1)
    ),

    DIAMOND_MINER(
            "diamond_miner",
            "Thợ đào kim cương",
            "Đào 64 Diamond Ore hoặc Deepslate Diamond Ore.",
            Objective.BREAK_BLOCK,
            "DIAMOND_ORE|DEEPSLATE_DIAMOND_ORE",
            64,
            reward(Material.ENCHANTED_GOLDEN_APPLE, 1)
    ),

    ANCIENT_DEBRIS_HUNTER(
            "ancient_debris_hunter",
            "Kho báu Nether",
            "Đào 32 Ancient Debris.",
            Objective.BREAK_BLOCK,
            "ANCIENT_DEBRIS",
            32,
            reward(Material.HEAVY_CORE, 1)
    ),

    EMERALD_MINER(
            "emerald_miner",
            "Thợ đào Emerald",
            "Đào 48 Emerald Ore hoặc Deepslate Emerald Ore.",
            Objective.BREAK_BLOCK,
            "EMERALD_ORE|DEEPSLATE_EMERALD_ORE",
            48,
            reward(Material.TOTEM_OF_UNDYING, 1)
    ),

    GOLD_RUSH(
            "gold_rush",
            "Cơn sốt vàng",
            "Đào 128 Gold Ore, Deepslate Gold Ore hoặc Nether Gold Ore.",
            Objective.BREAK_BLOCK,
            "GOLD_ORE|DEEPSLATE_GOLD_ORE|NETHER_GOLD_ORE",
            128,
            reward(Material.NETHERITE_INGOT, 1)
    ),

    OBSIDIAN_EXPLORER(
            "obsidian_explorer",
            "Người khai phá",
            "Đào 128 Obsidian.",
            Objective.BREAK_BLOCK,
            "OBSIDIAN",
            128,
            reward(Material.SHULKER_BOX, 1)
    ),

    OCEAN_EXPLORER(
            "ocean_explorer",
            "Nhà thám hiểm đại dương",
            "Giết 3 Elder Guardian.",
            Objective.KILL_ENTITY,
            "ELDER_GUARDIAN",
            3,
            reward(Material.TRIDENT, 1)
    ),

    DARKNESS_CHALLENGER(
            "darkness_challenger",
            "Kẻ thách thức bóng tối",
            "Giết 1 Warden.",
            Objective.KILL_ENTITY,
            "WARDEN",
            1,
            reward(Material.NETHERITE_INGOT, 1),
            reward(Material.TOTEM_OF_UNDYING, 1)
    ),

    DRAGON_SLAYER(
            "dragon_slayer",
            "Sát long nhân",
            "Giết 1 Ender Dragon.",
            Objective.KILL_ENTITY,
            "ENDER_DRAGON",
            1,
            reward(Material.ELYTRA, 1)
    ),

    WITHER_SLAYER(
            "wither_slayer",
            "Kẻ diệt Wither",
            "Giết 1 Wither.",
            Objective.KILL_ENTITY,
            "WITHER",
            1,
            reward(Material.HEAVY_CORE, 1)
    ),

    ANCIENT_TRIAL(
            "ancient_trial",
            "Thử thách cổ đại",
            "Mở 5 Ominous Vault khác nhau bằng Ominous Trial Key.",
            Objective.UNIQUE_VAULT,
            "OMINOUS_VAULT",
            5,
            reward(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 1)
    ),

    GOLDEN_FOOD(
            "golden_food",
            "Người tích trữ lương thực",
            "Nhặt 64 Golden Apple từ thế giới.",
            Objective.PICKUP_ITEM,
            "GOLDEN_APPLE",
            64,
            reward(Material.NETHERITE_INGOT, 1)
    ),

    TOTEM_COLLECTOR(
            "totem_collector",
            "Người sưu tầm Totem",
            "Nhặt 5 Totem of Undying từ thế giới.",
            Objective.PICKUP_ITEM,
            "TOTEM_OF_UNDYING",
            5,
            reward(Material.HEAVY_CORE, 1)
    ),

    SHULKER_HUNTER(
            "shulker_hunter",
            "Thợ săn Shulker",
            "Nhặt 32 Shulker Shell từ thế giới.",
            Objective.PICKUP_ITEM,
            "SHULKER_SHELL",
            32,
            reward(Material.ELYTRA, 1)
    ),

    ENCHANTING_MASTER(
            "enchanting_master",
            "Bậc thầy phù phép",
            "Nhặt 4 sách phù phép có loại enchant khác nhau.",
            Objective.UNIQUE_ENCHANTED_BOOK,
            "ENCHANTED_BOOK",
            4,
            reward(Material.ENCHANTED_GOLDEN_APPLE, 1),
            reward(Material.NETHERITE_INGOT, 1)
    ),

    LEGENDARY_ENGINEER(
            "legendary_engineer",
            "Công trình huyền thoại",
            "Tự tay chế tạo 1 Beacon.",
            Objective.CRAFT_ITEM,
            "BEACON",
            1,
            reward(Material.HEAVY_CORE, 1),
            reward(Material.NETHERITE_INGOT, 1)
    );

    private final String key;
    private final String displayName;
    private final String description;
    private final Objective objective;
    private final String target;
    private final int goal;
    private final List<Reward> rewards;

    DailyQuestDefinition(
            String key,
            String displayName,
            String description,
            Objective objective,
            String target,
            int goal,
            Reward... rewards
    ) {
        this.key = key;
        this.displayName = displayName;
        this.description = description;
        this.objective = objective;
        this.target = target;
        this.goal = goal;
        this.rewards = List.of(rewards);
    }

    private static Reward reward(Material material, int amount) {
        return new Reward(material, amount);
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public Objective objective() {
        return objective;
    }

    public String target() {
        return target;
    }

    public int goal() {
        return goal;
    }

    public List<Reward> rewards() {
        return rewards;
    }

    public boolean matchesTarget(String actual) {
        if (actual == null) {
            return false;
        }

        for (String expected : target.split("\\|")) {
            if (expected.equalsIgnoreCase(actual)) {
                return true;
            }
        }
        return false;
    }

    public static Optional<DailyQuestDefinition> fromKey(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }

        String normalized = key.trim().toLowerCase(Locale.ROOT);
        for (DailyQuestDefinition quest : values()) {
            if (quest.key.equals(normalized)) {
                return Optional.of(quest);
            }
        }
        return Optional.empty();
    }

    public enum Objective {
        KILL_ENTITY,
        BREAK_BLOCK,
        PICKUP_ITEM,
        UNIQUE_VAULT,
        UNIQUE_ENCHANTED_BOOK,
        CRAFT_ITEM
    }

    public record Reward(Material material, int amount) {
        public Reward {
            if (material == null || material.isAir()
                    || amount < 1 || amount > 64) {
                throw new IllegalArgumentException(
                        "Invalid daily quest reward."
                );
            }
        }
    }
}
