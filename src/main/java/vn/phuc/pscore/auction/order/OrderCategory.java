package vn.phuc.pscore.auction.order;

import java.util.Locale;

public enum OrderCategory {
    ALL,
    BLOCK,
    ORE,
    TOOL,
    OTHER;

    public static OrderCategory classify(String materialKey) {
        if (materialKey == null || materialKey.isBlank()) {
            return OTHER;
        }

        String key = materialKey.trim().toLowerCase(Locale.ROOT);
        String name = key.startsWith("minecraft:")
                ? key.substring("minecraft:".length())
                : key;

        if (name.endsWith("_ore")
                || name.equals("ancient_debris")
                || name.equals("raw_iron")
                || name.equals("raw_copper")
                || name.equals("raw_gold")
                || name.endsWith("_ingot")
                || name.endsWith("_nugget")
                || name.equals("diamond")
                || name.equals("emerald")
                || name.equals("lapis_lazuli")
                || name.equals("redstone")
                || name.equals("coal")
                || name.equals("quartz")
                || name.equals("amethyst_shard")) {
            return ORE;
        }

        if (name.endsWith("_sword")
                || name.endsWith("_pickaxe")
                || name.endsWith("_axe")
                || name.endsWith("_shovel")
                || name.endsWith("_hoe")
                || name.endsWith("_helmet")
                || name.endsWith("_chestplate")
                || name.endsWith("_leggings")
                || name.endsWith("_boots")
                || name.equals("bow")
                || name.equals("crossbow")
                || name.equals("trident")
                || name.equals("shield")
                || name.equals("fishing_rod")
                || name.equals("shears")
                || name.equals("flint_and_steel")) {
            return TOOL;
        }

        if (name.endsWith("_block")
                || name.endsWith("_planks")
                || name.endsWith("_log")
                || name.endsWith("_wood")
                || name.endsWith("_stone")
                || name.endsWith("_bricks")
                || name.endsWith("_wool")
                || name.endsWith("_concrete")
                || name.endsWith("_terracotta")
                || name.endsWith("_glass")
                || name.equals("dirt")
                || name.equals("stone")
                || name.equals("cobblestone")
                || name.equals("sand")
                || name.equals("gravel")) {
            return BLOCK;
        }

        return OTHER;
    }
}
