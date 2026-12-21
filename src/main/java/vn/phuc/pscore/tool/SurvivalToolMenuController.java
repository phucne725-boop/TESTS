
package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Survival-only crafting GUI for the special tools and Totem exchange. */
public final class SurvivalToolMenuController implements Listener {

    private static final int MENU_SIZE = 27;
    private static final int ARROW_SLOT = 13;
    private static final int[] INPUT_SLOTS = {
            6, 7, 8, 15, 16, 17, 24, 25, 26
    };
    private static final Set<Integer> TOOL_INPUT_SET = Set.of(
            6, 7, 8, 15, 16, 17, 24, 25, 26
    );
    private static final Set<Integer> TOTEM_INPUT_SET = Set.of(16);

    private final PSCore plugin;
    private final ClusterFeatureModule clusters;
    private final RoleDisplayService roles;
    private final SpecialToolFactory factory;

    public SurvivalToolMenuController(
            PSCore plugin,
            ClusterFeatureModule clusters,
            RoleDisplayService roles,
            SpecialToolFactory factory
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.clusters = Objects.requireNonNull(clusters, "clusters");
        this.roles = Objects.requireNonNull(roles, "roles");
        this.factory = Objects.requireNonNull(factory, "factory");
    }

    public void open(Player player) {
        if (!canUse(player)) return;

        SelectorHolder holder = new SelectorHolder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(
                holder, MENU_SIZE, "§8PS-Survival §7» §6NPC Tool"
        );
        holder.bind(inv);
        fillAll(inv, Material.BLACK_STAINED_GLASS_PANE);

        inv.setItem(4, named(Material.KNOWLEDGE_BOOK,
                "§6§lCÔNG CỤ ĐẶC BIỆT SURVIVAL",
                "§7Chọn vật phẩm muốn chế tạo.",
                "§7Cần có rank còn hiệu lực.",
                "§eNguyên liệu chỉ bị tiêu hao khi chế tạo thành công."));
        inv.setItem(10, named(Material.NETHERITE_PICKAXE,
                "§bCuốc Netherite Silk Touch 3x3",
                "§7Cần 3 Block Netherite, 2 Gậy và 4 sách.",
                "§eNhấn để xem mẫu."));
        inv.setItem(12, named(Material.NETHERITE_PICKAXE,
                "§6Cuốc Netherite Fortune III 3x3",
                "§7Giống công thức Silk Touch, thay sách cuối bằng Fortune III.",
                "§eNhấn để xem mẫu."));
        inv.setItem(14, named(Material.NETHERITE_AXE,
                "§aRìu Netherite đặc biệt",
                "§7Cần 3 Block Netherite, 2 Gậy và 4 sách.",
                "§eNhấn để xem mẫu."));
        inv.setItem(16, named(Material.TOTEM_OF_UNDYING,
                "§dĐổi Totem of Undying",
                "§71 Netherite Ingot đổi lấy 1 Totem.",
                "§eNhấn để mở giao diện đổi."));

        player.openInventory(inv);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof SelectorHolder holder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)
                    || event.getClickedInventory() != top
                    || !holder.viewerId.equals(player.getUniqueId())) return;
            if (!canUse(player)) {
                player.closeInventory();
                return;
            }
            CraftKind kind = switch (event.getRawSlot()) {
                case 10 -> CraftKind.SILK_PICKAXE;
                case 12 -> CraftKind.FORTUNE_PICKAXE;
                case 14 -> CraftKind.AXE;
                case 16 -> CraftKind.TOTEM;
                default -> null;
            };
            if (kind != null) {
                plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
                openRecipe(player, kind);
            }
            return;
        }

        if (!(top.getHolder() instanceof RecipeHolder holder)) return;
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId.equals(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (event.getClickedInventory() == top && event.getRawSlot() == ARROW_SLOT) {
            event.setCancelled(true);
            if (isLeftOrRight(event.getClick())) craft(player, holder, top);
            return;
        }
        if (event.getClickedInventory() == top) {
            if (!holder.inputSlots.contains(event.getRawSlot())
                    || !isLeftOrRight(event.getClick())) {
                event.setCancelled(true);
            }
        } else if (event.getClickedInventory() != null
                && !isLeftOrRight(event.getClick())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        InventoryHolder topHolder = event.getView().getTopInventory().getHolder();
        if (topHolder instanceof SelectorHolder) {
            event.setCancelled(true);
            return;
        }
        if (!(topHolder instanceof RecipeHolder holder)) return;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < MENU_SIZE && !holder.inputSlots.contains(rawSlot)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof RecipeHolder holder)
                || !(event.getPlayer() instanceof Player player)) return;

        Inventory inventory = event.getInventory();
        for (int slot : holder.inputSlots) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.getType().isAir()) continue;
            inventory.setItem(slot, null);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
            for (ItemStack leftover : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
        }
    }

    private void openRecipe(Player player, CraftKind kind) {
        if (!canUse(player)) return;
        Set<Integer> inputs = kind == CraftKind.TOTEM
                ? TOTEM_INPUT_SET : TOOL_INPUT_SET;
        RecipeHolder holder = new RecipeHolder(
                player.getUniqueId(), kind, inputs
        );
        Inventory inv = Bukkit.createInventory(
                holder, MENU_SIZE, "§8NPC Tool §7» §6" + kind.title
        );
        holder.bind(inv);
        fillRecipeFrame(inv);
        renderSample(inv, kind);
        player.openInventory(inv);
    }

    private void fillRecipeFrame(Inventory inv) {
        ItemStack pane = named(Material.GRAY_STAINED_GLASS_PANE, "§r");
        for (int slot = 0; slot < 6; slot++) {
            inv.setItem(slot, pane.clone());
            inv.setItem(9 + slot, pane.clone());
            inv.setItem(18 + slot, pane.clone());
        }
        for (int slot : INPUT_SLOTS) inv.setItem(slot, null);
        inv.setItem(4, named(Material.CRAFTING_TABLE, "§6Mẫu lắp ráp"));
        inv.setItem(13, arrow());
        inv.setItem(22, named(Material.CRAFTING_TABLE, "§6Mẫu lắp ráp"));
    }

    private void renderSample(Inventory inv, CraftKind kind) {
        switch (kind) {
            case SILK_PICKAXE -> {
                inv.setItem(0, blockSample());
                inv.setItem(1, blockSample());
                inv.setItem(2, blockSample());
                inv.setItem(9, bookSample(Enchantment.MENDING, 1));
                inv.setItem(10, stickSample());
                inv.setItem(11, bookSample(Enchantment.UNBREAKING, 3));
                inv.setItem(18, bookSample(Enchantment.EFFICIENCY, 5));
                inv.setItem(19, stickSample());
                inv.setItem(20, bookSample(Enchantment.SILK_TOUCH, 1));
            }
            case FORTUNE_PICKAXE -> {
                inv.setItem(0, blockSample());
                inv.setItem(1, blockSample());
                inv.setItem(2, blockSample());
                inv.setItem(9, bookSample(Enchantment.MENDING, 1));
                inv.setItem(10, stickSample());
                inv.setItem(11, bookSample(Enchantment.UNBREAKING, 3));
                inv.setItem(18, bookSample(Enchantment.EFFICIENCY, 5));
                inv.setItem(19, stickSample());
                inv.setItem(20, bookSample(Enchantment.FORTUNE, 3));
            }
            case AXE -> {
                inv.setItem(0, bookSample(Enchantment.MENDING, 1));
                inv.setItem(1, blockSample());
                inv.setItem(2, blockSample());
                inv.setItem(9, bookSample(Enchantment.SILK_TOUCH, 1));
                inv.setItem(10, stickSample());
                inv.setItem(11, blockSample());
                inv.setItem(18, bookSample(Enchantment.EFFICIENCY, 5));
                inv.setItem(19, stickSample());
                inv.setItem(20, bookSample(Enchantment.UNBREAKING, 3));
            }
            case TOTEM -> {
                inv.setItem(10, named(Material.NETHERITE_INGOT,
                        "§eNguyên liệu đổi Totem", "§7Cần đúng 1 Netherite Ingot."));
                inv.setItem(22, named(Material.TOTEM_OF_UNDYING,
                        "§dTotem of Undying", "§71 Netherite Ingot → 1 Totem."));
                inv.setItem(13, arrow());
                return;
            }
        }
        inv.setItem(4, named(Material.CRAFTING_TABLE, "§6Mẫu lắp ráp"));
        inv.setItem(13, arrow());
        inv.setItem(22, named(Material.CRAFTING_TABLE, "§6Mẫu lắp ráp"));
    }

    private void craft(Player player, RecipeHolder holder, Inventory inv) {
        if (!canUse(player)) {
            player.closeInventory();
            return;
        }
        if (!matchesRecipe(inv, holder.kind)) {
            player.sendMessage("§cNguyên liệu chưa đúng mẫu. Hãy kiểm tra 9 ô bên phải.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }
        if (player.getInventory().firstEmpty() < 0) {
            player.sendMessage("§cTúi đồ cần ít nhất 1 ô trống để nhận thành phẩm.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        ItemStack output;
        try {
            output = switch (holder.kind) {
                case SILK_PICKAXE -> factory.createSurvivalCrafted(
                        SpecialToolType.SILK_TOUCH_PICKAXE);
                case FORTUNE_PICKAXE -> factory.createSurvivalCrafted(
                        SpecialToolType.FORTUNE_PICKAXE);
                case AXE -> factory.createSurvivalCrafted(SpecialToolType.TREE_AXE);
                case TOTEM -> new ItemStack(Material.TOTEM_OF_UNDYING, 1);
            };
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Could not create Survival tool: "
                    + exception.getMessage());
            player.sendMessage("§cKhông thể tạo thành phẩm. Nguyên liệu vẫn được giữ.");
            return;
        }

        consumeInputs(inv, holder.kind);
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(output);
        for (ItemStack leftover : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
        player.sendMessage("§aChế tạo thành công: §e" + holder.kind.resultName + "§a!");
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
    }

    private boolean matchesRecipe(Inventory inv, CraftKind kind) {
        Ingredient[] expected = recipe(kind);
        for (int i = 0; i < INPUT_SLOTS.length; i++) {
            ItemStack item = inv.getItem(INPUT_SLOTS[i]);
            if (expected[i] == null) {
                if (item != null && !item.getType().isAir()) return false;
            } else if (!expected[i].matches(item)) {
                return false;
            }
        }
        return true;
    }

    private void consumeInputs(Inventory inv, CraftKind kind) {
        Ingredient[] expected = recipe(kind);
        for (int i = 0; i < INPUT_SLOTS.length; i++) {
            if (expected[i] == null) continue;
            int slot = INPUT_SLOTS[i];
            ItemStack item = inv.getItem(slot);
            if (item == null) continue;
            if (item.getAmount() <= 1) inv.setItem(slot, null);
            else {
                item.setAmount(item.getAmount() - 1);
                inv.setItem(slot, item);
            }
        }
    }

    private Ingredient[] recipe(CraftKind kind) {
        return switch (kind) {
            case SILK_PICKAXE -> new Ingredient[]{
                    Ingredient.block(), Ingredient.block(), Ingredient.block(),
                    Ingredient.book(Enchantment.MENDING, 1), Ingredient.stick(),
                    Ingredient.book(Enchantment.UNBREAKING, 3),
                    Ingredient.book(Enchantment.EFFICIENCY, 5), Ingredient.stick(),
                    Ingredient.book(Enchantment.SILK_TOUCH, 1)
            };
            case FORTUNE_PICKAXE -> new Ingredient[]{
                    Ingredient.block(), Ingredient.block(), Ingredient.block(),
                    Ingredient.book(Enchantment.MENDING, 1), Ingredient.stick(),
                    Ingredient.book(Enchantment.UNBREAKING, 3),
                    Ingredient.book(Enchantment.EFFICIENCY, 5), Ingredient.stick(),
                    Ingredient.book(Enchantment.FORTUNE, 3)
            };
            case AXE -> new Ingredient[]{
                    Ingredient.book(Enchantment.MENDING, 1), Ingredient.block(),
                    Ingredient.block(), Ingredient.book(Enchantment.SILK_TOUCH, 1),
                    Ingredient.stick(), Ingredient.block(),
                    Ingredient.book(Enchantment.EFFICIENCY, 5), Ingredient.stick(),
                    Ingredient.book(Enchantment.UNBREAKING, 3)
            };
            case TOTEM -> new Ingredient[]{
                    null, null, null, null,
                    Ingredient.material(Material.NETHERITE_INGOT), null,
                    null, null, null
            };
        };
    }

    private boolean canUse(Player player) {
        if (clusters.getCluster(player).orElse(null) != ClusterId.SURVIVAL) {
            player.sendMessage("§cNPC Tool này chỉ sử dụng trong cụm Survival.");
            return false;
        }
        if (!roles.hasAnyRole(player)) {
            player.sendMessage("§cBạn cần có rank còn hiệu lực để sử dụng Tool Survival.");
            return false;
        }
        return true;
    }

    private ItemStack blockSample() {
        return named(Material.NETHERITE_BLOCK, "§fBlock Netherite");
    }

    private ItemStack stickSample() {
        return named(Material.STICK, "§fGậy");
    }

    private ItemStack bookSample(Enchantment enchantment, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta raw = book.getItemMeta();
        if (raw instanceof EnchantmentStorageMeta meta) {
            meta.addStoredEnchant(enchantment, level, true);
            meta.setDisplayName("§dSách " + enchantmentName(enchantment, level));
            meta.setLore(List.of("§7Sách mẫu – không thể lấy ra."));
            book.setItemMeta(meta);
        }
        return book;
    }

    private ItemStack arrow() {
        return named(Material.ARROW, "§a§lCHẾ TẠO",
                "§7Kiểm tra các ô nguyên liệu bên phải.",
                "§7Chỉ trừ nguyên liệu khi công thức chính xác.");
    }

    private ItemStack named(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore.length > 0) meta.setLore(List.of(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    private void fillAll(Inventory inv, Material material) {
        ItemStack pane = named(material, "§r");
        for (int slot = 0; slot < inv.getSize(); slot++) inv.setItem(slot, pane.clone());
    }

    private boolean isLeftOrRight(ClickType click) {
        return click == ClickType.LEFT || click == ClickType.RIGHT;
    }

    private String enchantmentName(Enchantment enchantment, int level) {
        if (enchantment.equals(Enchantment.MENDING)) return "Mending";
        if (enchantment.equals(Enchantment.UNBREAKING)) return "Unbreaking " + level;
        if (enchantment.equals(Enchantment.EFFICIENCY)) return "Efficiency " + level;
        if (enchantment.equals(Enchantment.SILK_TOUCH)) return "Silk Touch";
        if (enchantment.equals(Enchantment.FORTUNE)) return "Fortune " + level;
        return enchantment.getKey().getKey() + " " + level;
    }

    private enum CraftKind {
        SILK_PICKAXE("Cuốc Silk Touch", "Cuốc Netherite Silk Touch 3x3"),
        FORTUNE_PICKAXE("Cuốc Fortune III", "Cuốc Netherite Fortune III 3x3"),
        AXE("Rìu Netherite", "Rìu Netherite đặc biệt"),
        TOTEM("Đổi Totem", "Totem of Undying");

        private final String title;
        private final String resultName;

        CraftKind(String title, String resultName) {
            this.title = title;
            this.resultName = resultName;
        }
    }

    private static final class SelectorHolder implements InventoryHolder {
        private final UUID viewerId;
        private Inventory inventory;

        private SelectorHolder(UUID viewerId) {
            this.viewerId = viewerId;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class RecipeHolder implements InventoryHolder {
        private final UUID viewerId;
        private final CraftKind kind;
        private final Set<Integer> inputSlots;
        private Inventory inventory;

        private RecipeHolder(UUID viewerId, CraftKind kind, Set<Integer> inputSlots) {
            this.viewerId = viewerId;
            this.kind = kind;
            this.inputSlots = Set.copyOf(inputSlots);
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private record Ingredient(Material material, Enchantment enchantment, int level) {
        private static Ingredient block() {
            return material(Material.NETHERITE_BLOCK);
        }

        private static Ingredient stick() {
            return material(Material.STICK);
        }

        private static Ingredient material(Material material) {
            return new Ingredient(material, null, 0);
        }

        private static Ingredient book(Enchantment enchantment, int level) {
            return new Ingredient(Material.ENCHANTED_BOOK, enchantment, level);
        }

        private boolean matches(ItemStack item) {
            if (item == null || item.getType() != material || item.getAmount() < 1) return false;
            if (enchantment == null) return true;
            if (!(item.getItemMeta() instanceof EnchantmentStorageMeta meta)) return false;
            Map<Enchantment, Integer> stored = meta.getStoredEnchants();
            return stored.size() == 1 && Objects.equals(stored.get(enchantment), level);
        }
    }
}
