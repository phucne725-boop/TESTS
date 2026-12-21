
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
            6, 7, 8,
            15, 16, 17,
            24, 25, 26
    };

    private static final Set<Integer> TOOL_INPUT_SLOTS = Set.of(
            6, 7, 8, 15, 16, 17, 24, 25, 26
    );

    private static final Set<Integer> TOTEM_INPUT_SLOTS = Set.of(16);

    private final PSCore plugin;
    private final ClusterFeatureModule clusters;
    private final RoleDisplayService roles;
    private final SpecialToolFactory factory;
    private final SurvivalToolCraftLimitService craftLimit;

    public SurvivalToolMenuController(
            PSCore plugin,
            ClusterFeatureModule clusters,
            RoleDisplayService roles,
            SpecialToolFactory factory,
            SurvivalToolCraftLimitService craftLimit
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.clusters = Objects.requireNonNull(clusters, "clusters");
        this.roles = Objects.requireNonNull(roles, "roles");
        this.factory = Objects.requireNonNull(factory, "factory");
        this.craftLimit = Objects.requireNonNull(craftLimit, "craftLimit");
    }

    public void open(Player player) {
        if (!canUse(player)) {
            return;
        }

        SelectorHolder holder = new SelectorHolder(player.getUniqueId());
        Inventory inventory = Bukkit.createInventory(
                holder,
                MENU_SIZE,
                "§8PS-Survival §7» §6NPC Tool"
        );
        holder.bind(inventory);
        fill(inventory, Material.BLACK_STAINED_GLASS_PANE);

        inventory.setItem(4, named(
                Material.KNOWLEDGE_BOOK,
                "§6§lCÔNG CỤ ĐẶC BIỆT SURVIVAL",
                "§7Chọn công cụ muốn chế tạo.",
                "§7Cần có rank còn hiệu lực.",
                "§eMỗi ngày chỉ chế tạo được 1 món bất kỳ.",
                "§eTool Survival sau khi chế tạo là vĩnh viễn."
        ));

        inventory.setItem(10, named(
                Material.NETHERITE_PICKAXE,
                "§bCuốc Netherite Silk Touch 3x3",
                "§7Cần 3 Block Netherite, 2 Gậy và 4 sách.",
                "§eNhấn để xem mẫu."
        ));

        inventory.setItem(12, named(
                Material.NETHERITE_PICKAXE,
                "§6Cuốc Netherite Fortune III 3x3",
                "§7Giống công thức Silk Touch, thay sách cuối bằng Fortune III.",
                "§eNhấn để xem mẫu."
        ));

        inventory.setItem(14, named(
                Material.NETHERITE_AXE,
                "§aRìu Netherite chặt cả cây",
                "§7Cần 3 Block Netherite, 2 Gậy và 4 sách.",
                "§7Chặt cây như rìu Tool Eco.",
                "§eNhấn để xem mẫu."
        ));

        inventory.setItem(16, named(
                Material.TOTEM_OF_UNDYING,
                "§dĐổi Totem of Undying",
                "§71 Netherite Ingot đổi lấy 1 Totem.",
                "§eNhấn để mở giao diện đổi."
        ));

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        InventoryHolder topHolder = top.getHolder();

        if (topHolder instanceof SelectorHolder holder) {
            event.setCancelled(true);

            if (!(event.getWhoClicked() instanceof Player player)
                    || event.getClickedInventory() != top
                    || !holder.viewerId.equals(player.getUniqueId())) {
                return;
            }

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
                plugin.getSoundService().play(
                        player,
                        SoundCue.GUI_CLICK
                );
                openRecipe(player, kind);
            }
            return;
        }

        if (!(topHolder instanceof RecipeHolder holder)) {
            return;
        }

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId.equals(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }

        if (event.getClickedInventory() == top
                && event.getRawSlot() == ARROW_SLOT) {
            event.setCancelled(true);

            if (isNormalClick(event.getClick())) {
                craft(player, holder, top);
            }
            return;
        }

        if (event.getClickedInventory() == top) {
            if (!holder.inputSlots.contains(event.getRawSlot())
                    || !isNormalClick(event.getClick())) {
                event.setCancelled(true);
            }
            return;
        }

        if (event.getClickedInventory() != null
                && !isNormalClick(event.getClick())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        InventoryHolder holder =
                event.getView().getTopInventory().getHolder();

        if (holder instanceof SelectorHolder) {
            event.setCancelled(true);
            return;
        }

        if (!(holder instanceof RecipeHolder recipeHolder)) {
            return;
        }

        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < MENU_SIZE
                    && !recipeHolder.inputSlots.contains(rawSlot)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof RecipeHolder holder)
                || !(event.getPlayer() instanceof Player player)) {
            return;
        }

        Inventory inventory = event.getInventory();

        for (int slot : holder.inputSlots) {
            ItemStack item = inventory.getItem(slot);

            if (item == null || item.getType().isAir()) {
                continue;
            }

            inventory.setItem(slot, null);

            Map<Integer, ItemStack> overflow =
                    player.getInventory().addItem(item);

            for (ItemStack leftover : overflow.values()) {
                player.getWorld().dropItemNaturally(
                        player.getLocation(),
                        leftover
                );
            }
        }
    }

    private void openRecipe(Player player, CraftKind kind) {
        if (!canUse(player)) {
            return;
        }

        Set<Integer> inputSlots = kind == CraftKind.TOTEM
                ? TOTEM_INPUT_SLOTS
                : TOOL_INPUT_SLOTS;

        RecipeHolder holder = new RecipeHolder(
                player.getUniqueId(),
                kind,
                inputSlots
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                MENU_SIZE,
                "§8NPC Tool §7» §6" + kind.title
        );
        holder.bind(inventory);

        renderFrame(inventory);
        renderSample(inventory, kind);
        player.openInventory(inventory);
    }

    private void renderFrame(Inventory inventory) {
        ItemStack pane = named(
                Material.GRAY_STAINED_GLASS_PANE,
                "§r"
        );

        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 6; column++) {
                inventory.setItem(
                        row * 9 + column,
                        pane.clone()
                );
            }
        }

        for (int slot : INPUT_SLOTS) {
            inventory.setItem(slot, null);
        }

        inventory.setItem(4, named(
                Material.CRAFTING_TABLE,
                "§6Mẫu lắp ráp"
        ));

        inventory.setItem(13, arrow());

        inventory.setItem(22, named(
                Material.CRAFTING_TABLE,
                "§6Mẫu lắp ráp"
        ));
    }

    private void renderSample(
            Inventory inventory,
            CraftKind kind
    ) {
        switch (kind) {
            case SILK_PICKAXE -> renderPickaxeSample(
                    inventory,
                    Enchantment.SILK_TOUCH
            );

            case FORTUNE_PICKAXE -> renderPickaxeSample(
                    inventory,
                    Enchantment.FORTUNE
            );

            case AXE -> {
                inventory.setItem(
                        0,
                        bookSample(Enchantment.MENDING, 1)
                );
                inventory.setItem(1, blockSample());
                inventory.setItem(2, blockSample());
                inventory.setItem(
                        9,
                        bookSample(Enchantment.SILK_TOUCH, 1)
                );
                inventory.setItem(10, stickSample());
                inventory.setItem(11, blockSample());
                inventory.setItem(
                        18,
                        bookSample(Enchantment.EFFICIENCY, 5)
                );
                inventory.setItem(19, stickSample());
                inventory.setItem(
                        20,
                        bookSample(Enchantment.UNBREAKING, 3)
                );
            }

            case TOTEM -> {
                inventory.setItem(10, named(
                        Material.NETHERITE_INGOT,
                        "§eNguyên liệu đổi Totem",
                        "§7Cần đúng 1 Netherite Ingot."
                ));

                inventory.setItem(22, named(
                        Material.TOTEM_OF_UNDYING,
                        "§dTotem of Undying",
                        "§71 Netherite Ingot → 1 Totem."
                ));

                inventory.setItem(13, arrow());
                return;
            }
        }

        inventory.setItem(4, named(
                Material.CRAFTING_TABLE,
                "§6Mẫu lắp ráp"
        ));

        inventory.setItem(13, arrow());

        inventory.setItem(22, named(
                Material.CRAFTING_TABLE,
                "§6Mẫu lắp ráp"
        ));
    }

    private void renderPickaxeSample(
            Inventory inventory,
            Enchantment finalEnchantment
    ) {
        inventory.setItem(0, blockSample());
        inventory.setItem(1, blockSample());
        inventory.setItem(2, blockSample());

        inventory.setItem(
                9,
                bookSample(Enchantment.MENDING, 1)
        );
        inventory.setItem(10, stickSample());
        inventory.setItem(
                11,
                bookSample(Enchantment.UNBREAKING, 3)
        );

        inventory.setItem(
                18,
                bookSample(Enchantment.EFFICIENCY, 5)
        );
        inventory.setItem(19, stickSample());
        inventory.setItem(
                20,
                bookSample(
                        finalEnchantment,
                        finalEnchantment == Enchantment.FORTUNE ? 3 : 1
                )
        );
    }

    private void craft(
            Player player,
            RecipeHolder holder,
            Inventory inventory
    ) {
        if (!canUse(player)) {
            player.closeInventory();
            return;
        }

        if (!matchesRecipe(inventory, holder.kind)) {
            player.sendMessage(
                    "§cNguyên liệu chưa đúng mẫu. Hãy kiểm tra 9 ô bên phải."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        ItemStack output;

        try {
            output = switch (holder.kind) {
                case SILK_PICKAXE -> factory.createSurvivalCrafted(
                        SpecialToolType.SILK_TOUCH_PICKAXE
                );

                case FORTUNE_PICKAXE -> factory.createSurvivalCrafted(
                        SpecialToolType.FORTUNE_PICKAXE
                );

                case AXE -> factory.createSurvivalCrafted(
                        SpecialToolType.TREE_AXE
                );

                case TOTEM -> new ItemStack(
                        Material.TOTEM_OF_UNDYING,
                        1
                );
            };
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not create Survival tool: "
                            + exception.getMessage()
            );
            player.sendMessage(
                    "§cKhông thể tạo thành phẩm. Nguyên liệu vẫn được giữ."
            );
            return;
        }

        if (!hasRoomFor(player, output)) {
            player.sendMessage(
                    "§cTúi đồ không đủ chỗ nhận thành phẩm. "
                            + "Hãy để trống ít nhất một ô."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        try {
            if (!craftLimit.tryClaim(
                    player.getUniqueId(),
                    holder.kind.name().toLowerCase(java.util.Locale.ROOT)
            )) {
                String alreadyCrafted =
                        craftLimit.getTodaysCraft(player.getUniqueId());

                player.sendMessage(
                        "§cMỗi ngày bạn chỉ được chế tạo 1 món "
                                + "tại NPC Tool Survival."
                );

                if (alreadyCrafted != null) {
                    player.sendMessage(
                            "§7Hôm nay bạn đã chế tạo: §f"
                                    + alreadyCrafted
                                    + "§7. Lượt mới lúc 00:00 giờ Việt Nam."
                    );
                }

                plugin.getSoundService().play(
                        player,
                        SoundCue.FAILURE
                );
                return;
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not reserve daily Survival tool craft for "
                            + player.getName() + ": "
                            + exception.getMessage()
            );
            player.sendMessage(
                    "§cKhông thể xác nhận lượt chế tạo hôm nay. "
                            + "Nguyên liệu vẫn được giữ."
            );
            return;
        }

        consumeInputs(inventory, holder.kind);

        Map<Integer, ItemStack> overflow =
                player.getInventory().addItem(output);

        // The output was simulated before the craft, so this is only a safety fallback.
        for (ItemStack leftover : overflow.values()) {
            player.getWorld().dropItemNaturally(
                    player.getLocation(),
                    leftover
            );
        }

        player.sendMessage(
                "§aChế tạo thành công: §e"
                        + holder.kind.resultName + "§a!"
        );
        player.sendMessage(
                "§7Tool Survival này là vĩnh viễn. Lượt chế tạo mới "
                        + "được cấp lúc 00:00 giờ Việt Nam."
        );

        plugin.getSoundService().play(
                player,
                SoundCue.SUCCESS
        );
    }

    private boolean hasRoomFor(
            Player player,
            ItemStack output
    ) {
        Inventory simulation = Bukkit.createInventory(null, 36);
        simulation.setContents(
                player.getInventory().getStorageContents()
        );

        return simulation.addItem(output.clone()).isEmpty();
    }

    private boolean matchesRecipe(
            Inventory inventory,
            CraftKind kind
    ) {
        Ingredient[] expected = recipe(kind);

        for (int index = 0; index < INPUT_SLOTS.length; index++) {
            ItemStack item = inventory.getItem(INPUT_SLOTS[index]);
            Ingredient ingredient = expected[index];

            if (ingredient == null) {
                if (item != null && !item.getType().isAir()) {
                    return false;
                }
            } else if (!ingredient.matches(item)) {
                return false;
            }
        }

        return true;
    }

    private void consumeInputs(
            Inventory inventory,
            CraftKind kind
    ) {
        Ingredient[] expected = recipe(kind);

        for (int index = 0; index < INPUT_SLOTS.length; index++) {
            if (expected[index] == null) {
                continue;
            }

            int slot = INPUT_SLOTS[index];
            ItemStack item = inventory.getItem(slot);

            if (item == null) {
                continue;
            }

            if (item.getAmount() <= 1) {
                inventory.setItem(slot, null);
            } else {
                item.setAmount(item.getAmount() - 1);
                inventory.setItem(slot, item);
            }
        }
    }

    private Ingredient[] recipe(CraftKind kind) {
        return switch (kind) {
            case SILK_PICKAXE -> new Ingredient[]{
                    Ingredient.block(),
                    Ingredient.block(),
                    Ingredient.block(),
                    Ingredient.book(Enchantment.MENDING, 1),
                    Ingredient.stick(),
                    Ingredient.book(Enchantment.UNBREAKING, 3),
                    Ingredient.book(Enchantment.EFFICIENCY, 5),
                    Ingredient.stick(),
                    Ingredient.book(Enchantment.SILK_TOUCH, 1)
            };

            case FORTUNE_PICKAXE -> new Ingredient[]{
                    Ingredient.block(),
                    Ingredient.block(),
                    Ingredient.block(),
                    Ingredient.book(Enchantment.MENDING, 1),
                    Ingredient.stick(),
                    Ingredient.book(Enchantment.UNBREAKING, 3),
                    Ingredient.book(Enchantment.EFFICIENCY, 5),
                    Ingredient.stick(),
                    Ingredient.book(Enchantment.FORTUNE, 3)
            };

            case AXE -> new Ingredient[]{
                    Ingredient.book(Enchantment.MENDING, 1),
                    Ingredient.block(),
                    Ingredient.block(),
                    Ingredient.book(Enchantment.SILK_TOUCH, 1),
                    Ingredient.stick(),
                    Ingredient.block(),
                    Ingredient.book(Enchantment.EFFICIENCY, 5),
                    Ingredient.stick(),
                    Ingredient.book(Enchantment.UNBREAKING, 3)
            };

            case TOTEM -> new Ingredient[]{
                    null,
                    null,
                    null,
                    null,
                    Ingredient.material(Material.NETHERITE_INGOT),
                    null,
                    null,
                    null,
                    null
            };
        };
    }

    private boolean canUse(Player player) {
        if (clusters.getCluster(player).orElse(null)
                != ClusterId.SURVIVAL) {
            player.sendMessage(
                    "§cNPC Tool này chỉ sử dụng trong cụm Survival."
            );
            return false;
        }

        if (!roles.hasAnyRole(player)) {
            player.sendMessage(
                    "§cBạn cần có rank còn hiệu lực để sử dụng Tool Survival."
            );
            return false;
        }

        return true;
    }

    private ItemStack blockSample() {
        return named(
                Material.NETHERITE_BLOCK,
                "§fBlock Netherite"
        );
    }

    private ItemStack stickSample() {
        return named(
                Material.STICK,
                "§fGậy"
        );
    }

    private ItemStack bookSample(
            Enchantment enchantment,
            int level
    ) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta raw = book.getItemMeta();

        if (raw instanceof EnchantmentStorageMeta meta) {
            meta.addStoredEnchant(enchantment, level, true);
            meta.setDisplayName(
                    "§dSách " + enchantmentName(enchantment, level)
            );
            meta.setLore(List.of(
                    "§7Sách mẫu – không thể lấy ra."
            ));
            book.setItemMeta(meta);
        }

        return book;
    }

    private ItemStack arrow() {
        return named(
                Material.ARROW,
                "§a§lCHẾ TẠO",
                "§7Kiểm tra các ô nguyên liệu bên phải.",
                "§7Chỉ trừ nguyên liệu khi công thức chính xác.",
                "§7Mỗi ngày chỉ chế tạo một lựa chọn."
        );
    }

    private ItemStack named(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);

            if (lore.length > 0) {
                meta.setLore(List.of(lore));
            }

            item.setItemMeta(meta);
        }

        return item;
    }

    private void fill(
            Inventory inventory,
            Material material
    ) {
        ItemStack pane = named(material, "§r");

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, pane.clone());
        }
    }

    private boolean isNormalClick(ClickType click) {
        return click == ClickType.LEFT
                || click == ClickType.RIGHT;
    }

    private String enchantmentName(
            Enchantment enchantment,
            int level
    ) {
        if (enchantment.equals(Enchantment.MENDING)) {
            return "Mending";
        }
        if (enchantment.equals(Enchantment.UNBREAKING)) {
            return "Unbreaking " + level;
        }
        if (enchantment.equals(Enchantment.EFFICIENCY)) {
            return "Efficiency " + level;
        }
        if (enchantment.equals(Enchantment.SILK_TOUCH)) {
            return "Silk Touch";
        }
        if (enchantment.equals(Enchantment.FORTUNE)) {
            return "Fortune " + level;
        }

        return enchantment.getKey().getKey() + " " + level;
    }

    private enum CraftKind {
        SILK_PICKAXE(
                "Cuốc Silk Touch",
                "Cuốc Netherite Silk Touch 3x3"
        ),
        FORTUNE_PICKAXE(
                "Cuốc Fortune III",
                "Cuốc Netherite Fortune III 3x3"
        ),
        AXE(
                "Rìu Netherite",
                "Rìu Netherite chặt cả cây"
        ),
        TOTEM(
                "Đổi Totem",
                "Totem of Undying"
        );

        private final String title;
        private final String resultName;

        CraftKind(String title, String resultName) {
            this.title = title;
            this.resultName = resultName;
        }
    }

    private static final class SelectorHolder
            implements InventoryHolder {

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

    private static final class RecipeHolder
            implements InventoryHolder {

        private final UUID viewerId;
        private final CraftKind kind;
        private final Set<Integer> inputSlots;
        private Inventory inventory;

        private RecipeHolder(
                UUID viewerId,
                CraftKind kind,
                Set<Integer> inputSlots
        ) {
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

    private record Ingredient(
            Material material,
            Enchantment enchantment,
            int level
    ) {
        private static Ingredient block() {
            return material(Material.NETHERITE_BLOCK);
        }

        private static Ingredient stick() {
            return material(Material.STICK);
        }

        private static Ingredient material(Material material) {
            return new Ingredient(material, null, 0);
        }

        private static Ingredient book(
                Enchantment enchantment,
                int level
        ) {
            return new Ingredient(
                    Material.ENCHANTED_BOOK,
                    enchantment,
                    level
            );
        }

        private boolean matches(ItemStack item) {
            if (item == null
                    || item.getType() != material
                    || item.getAmount() < 1) {
                return false;
            }

            if (enchantment == null) {
                return true;
            }

            if (!(item.getItemMeta()
                    instanceof EnchantmentStorageMeta meta)) {
                return false;
            }

            Map<Enchantment, Integer> stored =
                    meta.getStoredEnchants();

            return stored.size() == 1
                    && Objects.equals(
                            stored.get(enchantment),
                            level
                    );
        }
    }
}
