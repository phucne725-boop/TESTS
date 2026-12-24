package vn.phuc.pscore.admintool;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Owner-only WorldEdit-style building tools for the AdminTool menu. */
public final class AdminToolBuildingEditor implements Listener {

    private static final int SCHEMATIC_MAGIC = 0x50534231;
    private static final int MAX_SELECTION_BLOCKS = 32_768;
    private static final int MAX_BLOCKS_PER_TICK = 350;
    private static final int MAX_HISTORY = 8;
    private static final int MATERIALS_PER_PAGE = 36;

    private final PSCore plugin;
    private final RoleDisplayService roles;
    private final ClusterFeatureModule clusters;
    private final Consumer<Player> returnToAdminTool;
    private final NamespacedKey wandKey;
    private final Path clipboardDirectory;

    private final Map<UUID, Selection> selections = new HashMap<>();
    private final Map<UUID, Deque<BuildOperation>> undoHistory = new HashMap<>();
    private final Map<UUID, Deque<BuildOperation>> redoHistory = new HashMap<>();
    private final Set<UUID> busyPlayers = new HashSet<>();
    private final Map<UUID, BukkitTask> activeTasks = new HashMap<>();

    private BukkitTask markerTask;

    public AdminToolBuildingEditor(
            PSCore plugin,
            RoleDisplayService roles,
            ClusterFeatureModule clusters,
            Consumer<Player> returnToAdminTool
    ) {
        this.plugin = plugin;
        this.roles = roles;
        this.clusters = clusters;
        this.returnToAdminTool = returnToAdminTool;
        this.wandKey = new NamespacedKey(plugin, "building_selection_wand");
        this.clipboardDirectory = plugin.getDataFolder()
                .toPath()
                .resolve("building")
                .resolve("clipboards");
    }

    public void start() {
        markerTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::renderSelectionMarkers,
                20L,
                10L
        );
    }

    public void openMain(Player player) {
        if (!requireOwner(player)) {
            return;
        }

        BuildHolder holder = new BuildHolder(
                player.getUniqueId(),
                View.MAIN,
                0
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§8PS-SMP §7» §6Building"
        );

        holder.bind(inventory);
        fill(inventory);

        Selection selection = selections.get(player.getUniqueId());
        Clipboard clipboard = loadClipboard(player.getUniqueId());

        int undoCount = undoHistory.getOrDefault(
                player.getUniqueId(),
                new ArrayDeque<>()
        ).size();

        int redoCount = redoHistory.getOrDefault(
                player.getUniqueId(),
                new ArrayDeque<>()
        ).size();

        inventory.setItem(4, item(
                Material.BRICKS,
                "§6§lPS-SMP BUILDING TOOLS",
                "§7Công cụ xây dựng dành riêng cho Owner.",
                "§7Clipboard có thể dùng giữa Eco và Survival.",
                "§cGiới hạn vùng: " + MAX_SELECTION_BLOCKS + " block."
        ));

        inventory.setItem(10, item(
                Material.GOLDEN_AXE,
                "§e§lLẤY RÌU CHỌN VÙNG",
                "§7Chuột trái vào block: đánh dấu điểm 1.",
                "§7Chuột phải vào block: đánh dấu điểm 2.",
                "§7Chọn hai điểm trong cùng một thế giới."
        ));

        inventory.setItem(12, item(
                Material.GLOWSTONE_DUST,
                "§a§lTHÔNG TIN VÙNG ĐÃ CHỌN",
                selection == null
                        ? "§7Chưa đánh dấu đủ hai điểm."
                        : "§7Thế giới: §f" + selection.worldName(),
                selection == null
                        ? "§eDùng rìu để chọn hai góc."
                        : selection.summary()
        ));

        inventory.setItem(14, item(
                Material.WRITABLE_BOOK,
                "§b§lCOPY VÙNG",
                "§7Sao chép toàn bộ block trong hai điểm.",
                "§7Clipboard được lưu trên máy chủ.",
                clipboard == null
                        ? "§cClipboard hiện đang trống."
                        : "§aClipboard: " + clipboard.summary()
        ));

        inventory.setItem(16, item(
                Material.PAPER,
                "§a§lPASTE VÙNG ĐÃ COPY",
                "§7Đứng tại góc thấp nhất muốn dán.",
                "§7Dùng được giữa hai cụm trên cùng server.",
                clipboard == null
                        ? "§cChưa có clipboard."
                        : "§eNhấn để dán."
        ));

        inventory.setItem(19, item(
                Material.SHEARS,
                "§6§lCUT VÙNG",
                "§7Copy vùng rồi xóa vùng cũ.",
                "§7Có thể Undo nếu thao tác chưa đúng."
        ));

        inventory.setItem(21, item(
                Material.TNT,
                "§c§lXÓA VÙNG",
                "§7Đưa toàn bộ block trong vùng về Air.",
                "§cHành động có thể Undo trong phiên hiện tại."
        ));

        inventory.setItem(23, item(
                Material.BRICKS,
                "§d§lFILL BLOCK",
                "§7Chọn block muốn lấp đầy vùng.",
                "§7Dùng hai điểm để xác định vùng."
        ));

        inventory.setItem(28, item(
                Material.ENDER_PEARL,
                "§e§lUNDO",
                "§7Hoàn tác thao tác xây gần nhất.",
                "§7Số thao tác có thể hoàn tác: §f" + undoCount
        ));

        inventory.setItem(30, item(
                Material.FIREWORK_ROCKET,
                "§b§lREDO",
                "§7Làm lại thao tác vừa Undo.",
                "§7Số thao tác có thể làm lại: §f" + redoCount
        ));

        inventory.setItem(32, item(
                Material.BARRIER,
                "§c§lXÓA CLIPBOARD",
                "§7Xóa bản copy đã lưu của bạn.",
                "§7Không ảnh hưởng các block đã paste."
        ));

        inventory.setItem(
                49,
                item(Material.ARROW, "§eQuay lại AdminTool")
        );

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openMaterials(Player player, int requestedPage) {
        List<Material> materials = buildMaterials();

        int pageCount = Math.max(
                1,
                (materials.size() + MATERIALS_PER_PAGE - 1)
                        / MATERIALS_PER_PAGE
        );

        int page = Math.max(
                0,
                Math.min(requestedPage, pageCount - 1)
        );

        BuildHolder holder = new BuildHolder(
                player.getUniqueId(),
                View.MATERIALS,
                page
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§8Building §7» §dChọn block fill"
        );

        holder.bind(inventory);
        fill(inventory);

        inventory.setItem(4, item(
                Material.BRICKS,
                "§d§lCHỌN BLOCK ĐỂ FILL",
                "§7Chọn vật liệu bên dưới để lấp vùng.",
                "§7Trang §f" + (page + 1) + "§7/§f" + pageCount
        ));

        int start = page * MATERIALS_PER_PAGE;
        int end = Math.min(
                materials.size(),
                start + MATERIALS_PER_PAGE
        );

        for (int index = start; index < end; index++) {
            Material material = materials.get(index);
            int slot = index - start + 9;

            ItemStack icon = new ItemStack(material);
            ItemMeta meta = icon.getItemMeta();

            if (meta != null) {
                meta.setDisplayName("§a" + prettyMaterial(material));
                meta.setLore(List.of("§7Nhấn để fill vùng đã chọn."));
                icon.setItemMeta(meta);
            }

            inventory.setItem(slot, icon);
        }

        inventory.setItem(
                45,
                item(Material.ARROW, "§eTrang trước")
        );

        inventory.setItem(
                49,
                item(Material.BARRIER, "§cHủy / Quay lại")
        );

        inventory.setItem(
                53,
                item(Material.ARROW, "§eTrang sau")
        );

        player.openInventory(inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWandUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND
                || !isWand(event.getItem())) {
            return;
        }

        Player player = event.getPlayer();

        if (!requireOwner(player)) {
            event.setCancelled(true);
            return;
        }

        if (event.getClickedBlock() == null) {
            return;
        }

        Action action = event.getAction();

        if (action != Action.LEFT_CLICK_BLOCK
                && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        event.setCancelled(true);

        Block block = event.getClickedBlock();
        Selection previous = selections.get(player.getUniqueId());

        if (previous != null
                && !previous.worldId().equals(block.getWorld().getUID())) {
            player.sendMessage(
                    "§cHai điểm chọn phải nằm trong cùng một thế giới. Đã bắt đầu vùng mới."
            );
            previous = null;
        }

        if (action == Action.LEFT_CLICK_BLOCK) {
            Selection updated = previous == null
                    ? Selection.first(block)
                    : previous.withFirst(block);

            selections.put(player.getUniqueId(), updated);

            player.sendMessage(
                    "§aĐiểm 1 đã chọn: §f"
                            + coordinate(block.getX()) + ", "
                            + coordinate(block.getY()) + ", "
                            + coordinate(block.getZ())
            );
        } else {
            if (previous == null || !previous.hasFirst()) {
                selections.put(
                        player.getUniqueId(),
                        Selection.first(block)
                );

                player.sendMessage(
                        "§eĐã đặt điểm 1. Chọn thêm điểm 2 bằng chuột phải."
                );
            } else {
                Selection updated = previous.withSecond(block);
                selections.put(player.getUniqueId(), updated);

                player.sendMessage(
                        "§aĐiểm 2 đã chọn: §f"
                                + coordinate(block.getX()) + ", "
                                + coordinate(block.getY()) + ", "
                                + coordinate(block.getZ())
                );

                player.sendMessage("§7" + updated.summary());
            }
        }

        plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWandBreak(BlockBreakEvent event) {
        if (isWand(event.getPlayer().getInventory().getItemInMainHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof BuildHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId().equals(player.getUniqueId())
                || event.getClickedInventory()
                != event.getView().getTopInventory()) {
            return;
        }

        if (!requireOwner(player)) {
            player.closeInventory();
            return;
        }

        plugin.getSoundService().play(player, SoundCue.GUI_CLICK);

        int slot = event.getRawSlot();

        if (holder.view() == View.MATERIALS) {
            handleMaterialClick(player, holder, slot);
            return;
        }

        switch (slot) {
            case 10 -> giveWand(player);
            case 12 -> showSelection(player);
            case 14 -> copySelection(player);
            case 16 -> pasteClipboard(player);
            case 19 -> cutSelection(player);
            case 21 -> clearSelection(player);
            case 23 -> {
                if (validSelection(player) != null) {
                    openMaterials(player, 0);
                }
            }
            case 28 -> undo(player);
            case 30 -> redo(player);
            case 32 -> clearClipboard(player);
            case 49 -> returnToAdminTool.accept(player);
            default -> {
            }
        }
    }

    private void handleMaterialClick(
            Player player,
            BuildHolder holder,
            int slot
    ) {
        if (slot == 45) {
            openMaterials(player, holder.page() - 1);
            return;
        }

        if (slot == 49) {
            openMain(player);
            return;
        }

        if (slot == 53) {
            openMaterials(player, holder.page() + 1);
            return;
        }

        if (slot < 9 || slot > 44) {
            return;
        }

        List<Material> materials = buildMaterials();

        int index = holder.page() * MATERIALS_PER_PAGE + (slot - 9);

        if (index >= materials.size()) {
            return;
        }

        fillSelection(player, materials.get(index));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof BuildHolder) {
            event.setCancelled(true);
        }
    }

    private void giveWand(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isWand(item)) {
                player.sendMessage(
                        "§eBạn đã có Building Wand trong túi đồ."
                );
                return;
            }
        }

        ItemStack wand = createWand();

        Map<Integer, ItemStack> overflow =
                player.getInventory().addItem(wand);

        for (ItemStack extra : overflow.values()) {
            player.getWorld().dropItemNaturally(
                    player.getLocation(),
                    extra
            );
        }

        player.sendMessage(
                "§aĐã nhận Building Wand. Chuột trái chọn điểm 1, chuột phải chọn điểm 2."
        );

        int hotbarSlot = player.getInventory().first(wand);

        if (hotbarSlot >= 0 && hotbarSlot < 9) {
            player.getInventory().setHeldItemSlot(hotbarSlot);
        }
    }

    private ItemStack createWand() {
        ItemStack wand = new ItemStack(Material.GOLDEN_AXE);
        ItemMeta meta = wand.getItemMeta();

        if (meta != null) {
            meta.setDisplayName("§6§lPS-SMP Building Wand");

            meta.setLore(List.of(
                    "§7Chuột trái: chọn điểm 1.",
                    "§7Chuột phải: chọn điểm 2.",
                    "§8Chỉ Owner dùng được."
            ));

            meta.getPersistentDataContainer().set(
                    wandKey,
                    PersistentDataType.BYTE,
                    (byte) 1
            );

            wand.setItemMeta(meta);
        }

        return wand;
    }

    private boolean isWand(ItemStack item) {
        if (item == null
                || item.getType() != Material.GOLDEN_AXE
                || !item.hasItemMeta()) {
            return false;
        }

        Byte value = item.getItemMeta()
                .getPersistentDataContainer()
                .get(wandKey, PersistentDataType.BYTE);

        return value != null && value == (byte) 1;
    }

    private void showSelection(Player player) {
        Selection selection = selections.get(player.getUniqueId());

        if (selection == null || !selection.hasBoth()) {
            player.sendMessage(
                    "§cBạn cần chọn đủ hai điểm bằng Building Wand."
            );
            return;
        }

        player.sendMessage("§aVùng đã chọn: §f" + selection.summary());

        player.sendMessage(
                "§7Điểm 1: "
                        + selection.firstX() + ", "
                        + selection.firstY() + ", "
                        + selection.firstZ()
        );

        player.sendMessage(
                "§7Điểm 2: "
                        + selection.secondX() + ", "
                        + selection.secondY() + ", "
                        + selection.secondZ()
        );
    }

    private void copySelection(Player player) {
        Region region = validSelection(player);

        if (region == null) {
            return;
        }

        Clipboard clipboard = captureClipboard(region);

        if (clipboard == null) {
            player.sendMessage("§cKhông thể sao chép vùng này.");
            return;
        }

        try {
            saveClipboard(player.getUniqueId(), clipboard);

            player.sendMessage(
                    "§aĐã sao chép vùng: §f" + clipboard.summary()
            );

            player.sendMessage(
                    "§7Clipboard đã lưu, có thể sang cụm khác để paste."
            );

            plugin.getSoundService().play(player, SoundCue.SUCCESS);
        } catch (IOException exception) {
            plugin.getLogger().warning(
                    "Could not save building clipboard: "
                            + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể lưu clipboard: " + exception.getMessage()
            );
        }

        openMain(player);
    }

    private void cutSelection(Player player) {
        Region region = validSelection(player);

        if (region == null) {
            return;
        }

        Clipboard clipboard = captureClipboard(region);

        if (clipboard == null) {
            return;
        }

        try {
            saveClipboard(player.getUniqueId(), clipboard);
        } catch (IOException exception) {
            player.sendMessage(
                    "§cKhông thể lưu clipboard; vùng chưa bị xóa."
            );

            plugin.getLogger().warning(
                    "Could not save cut clipboard: "
                            + exception.getMessage()
            );

            return;
        }

        startNewOperation(
                player,
                "Cut vùng",
                buildChanges(
                        region,
                        Material.AIR.createBlockData().getAsString()
                )
        );
    }

    private void pasteClipboard(Player player) {
        Clipboard clipboard = loadClipboard(player.getUniqueId());

        if (clipboard == null) {
            player.sendMessage(
                    "§cBạn chưa có clipboard. Hãy chọn vùng và Copy trước."
            );
            return;
        }

        World world = player.getWorld();

        int baseX = player.getLocation().getBlockX();
        int baseY = player.getLocation().getBlockY();
        int baseZ = player.getLocation().getBlockZ();

        if (baseY < world.getMinHeight()
                || baseY + clipboard.height() > world.getMaxHeight()) {
            player.sendMessage(
                    "§cVùng paste vượt quá giới hạn chiều cao thế giới."
            );
            return;
        }

        List<Change> changes = new ArrayList<>(clipboard.volume());
        int index = 0;

        for (int y = 0; y < clipboard.height(); y++) {
            for (int z = 0; z < clipboard.depth(); z++) {
                for (int x = 0; x < clipboard.width(); x++) {
                    String after = clipboard.blocks()[index++];

                    Block target = world.getBlockAt(
                            baseX + x,
                            baseY + y,
                            baseZ + z
                    );

                    String before = target.getBlockData().getAsString();

                    if (!before.equals(after)) {
                        changes.add(new Change(
                                world.getUID(),
                                baseX + x,
                                baseY + y,
                                baseZ + z,
                                before,
                                after
                        ));
                    }
                }
            }
        }

        startNewOperation(
                player,
                "Paste clipboard",
                changes
        );
    }

    private void clearSelection(Player player) {
        Region region = validSelection(player);

        if (region == null) {
            return;
        }

        startNewOperation(
                player,
                "Xóa vùng",
                buildChanges(
                        region,
                        Material.AIR.createBlockData().getAsString()
                )
        );
    }

    private void fillSelection(Player player, Material material) {
        Region region = validSelection(player);

        if (region == null) {
            openMain(player);
            return;
        }

        String blockData = material.createBlockData().getAsString();

        startNewOperation(
                player,
                "Fill " + prettyMaterial(material),
                buildChanges(region, blockData)
        );
    }

    private List<Change> buildChanges(
            Region region,
            String replacement
    ) {
        List<Change> changes = new ArrayList<>(
                (int) region.volume()
        );

        World world = region.world();

        for (int y = region.minY(); y <= region.maxY(); y++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                for (int x = region.minX(); x <= region.maxX(); x++) {
                    Block block = world.getBlockAt(x, y, z);

                    String before = block.getBlockData().getAsString();

                    if (!before.equals(replacement)) {
                        changes.add(new Change(
                                world.getUID(),
                                x,
                                y,
                                z,
                                before,
                                replacement
                        ));
                    }
                }
            }
        }

        return changes;
    }

    private Clipboard captureClipboard(Region region) {
        int width = region.width();
        int height = region.height();
        int depth = region.depth();

        String[] blocks = new String[(int) region.volume()];
        int index = 0;

        for (int y = region.minY(); y <= region.maxY(); y++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                for (int x = region.minX(); x <= region.maxX(); x++) {
                    blocks[index++] = region.world()
                            .getBlockAt(x, y, z)
                            .getBlockData()
                            .getAsString();
                }
            }
        }

        return new Clipboard(
                width,
                height,
                depth,
                blocks
        );
    }

    private Region validSelection(Player player) {
        Selection selection = selections.get(player.getUniqueId());

        if (selection == null || !selection.hasBoth()) {
            player.sendMessage(
                    "§cBạn cần chọn đủ hai điểm bằng Building Wand."
            );
            return null;
        }

        if (!selection.worldId().equals(player.getWorld().getUID())) {
            player.sendMessage(
                    "§cBạn phải đứng trong đúng thế giới đã chọn vùng."
            );
            return null;
        }

        Region region = selection.region(player.getWorld());

        if (region.volume() > MAX_SELECTION_BLOCKS) {
            player.sendMessage(
                    "§cVùng quá lớn: " + region.volume()
                            + " block. Giới hạn hiện tại: "
                            + MAX_SELECTION_BLOCKS + "."
            );
            return null;
        }

        if (region.minY() < region.world().getMinHeight()
                || region.maxY() >= region.world().getMaxHeight()) {
            player.sendMessage(
                    "§cVùng chọn vượt giới hạn chiều cao thế giới."
            );
            return null;
        }

        return region;
    }

    private void startNewOperation(
            Player player,
            String label,
            List<Change> changes
    ) {
        if (changes.isEmpty()) {
            player.sendMessage("§eKhông có block nào cần thay đổi.");
            openMain(player);
            return;
        }

        if (!beginBusy(player)) {
            return;
        }

        BuildOperation operation = new BuildOperation(
                label,
                List.copyOf(changes)
        );

        player.closeInventory();

        player.sendMessage(
                "§eĐang thực hiện " + label
                        + "... §7(" + changes.size() + " block)"
        );

        executeOperation(
                player,
                operation,
                true,
                () -> {
                    push(
                            undoHistory,
                            player.getUniqueId(),
                            operation
                    );

                    redoHistory.remove(player.getUniqueId());

                    if (player.isOnline()) {
                        player.sendMessage(
                                "§aHoàn tất " + label
                                        + ". Có thể Undo trong Building."
                        );

                        plugin.getSoundService().play(
                                player,
                                SoundCue.SUCCESS
                        );

                        openMain(player);
                    }
                },
                applied -> {
                    if (!applied.isEmpty()) {
                        push(
                                undoHistory,
                                player.getUniqueId(),
                                new BuildOperation(
                                        label + " (một phần)",
                                        applied
                                )
                        );
                    }
                }
        );
    }

    private void undo(Player player) {
        if (!beginBusy(player)) {
            return;
        }

        Deque<BuildOperation> history =
                undoHistory.get(player.getUniqueId());

        if (history == null || history.isEmpty()) {
            busyPlayers.remove(player.getUniqueId());
            player.sendMessage("§eKhông còn thao tác nào để Undo.");
            openMain(player);
            return;
        }

        BuildOperation operation = history.removeLast();

        player.closeInventory();

        executeOperation(
                player,
                operation,
                false,
                () -> {
                    push(
                            redoHistory,
                            player.getUniqueId(),
                            operation
                    );

                    if (player.isOnline()) {
                        player.sendMessage(
                                "§aĐã Undo: " + operation.label() + "."
                        );
                        openMain(player);
                    }
                },
                applied -> {
                    if (applied.size() < operation.changes().size()) {
                        history.addLast(operation);
                    } else {
                        push(
                                redoHistory,
                                player.getUniqueId(),
                                operation
                        );
                    }
                }
        );
    }

    private void redo(Player player) {
        if (!beginBusy(player)) {
            return;
        }

        Deque<BuildOperation> history =
                redoHistory.get(player.getUniqueId());

        if (history == null || history.isEmpty()) {
            busyPlayers.remove(player.getUniqueId());
            player.sendMessage("§eKhông còn thao tác nào để Redo.");
            openMain(player);
            return;
        }

        BuildOperation operation = history.removeLast();

        player.closeInventory();

        executeOperation(
                player,
                operation,
                true,
                () -> {
                    push(
                            undoHistory,
                            player.getUniqueId(),
                            operation
                    );

                    if (player.isOnline()) {
                        player.sendMessage(
                                "§aĐã Redo: " + operation.label() + "."
                        );
                        openMain(player);
                    }
                },
                applied -> {
                    if (applied.size() < operation.changes().size()) {
                        history.addLast(operation);
                    } else {
                        push(
                                undoHistory,
                                player.getUniqueId(),
                                operation
                        );
                    }
                }
        );
    }

    private boolean beginBusy(Player player) {
        if (!busyPlayers.add(player.getUniqueId())) {
            player.sendMessage(
                    "§eBạn đang có một thao tác xây dựng chạy. Hãy chờ hoàn tất."
            );
            return false;
        }

        return true;
    }

    private void executeOperation(
            Player player,
            BuildOperation operation,
            boolean forward,
            Runnable completed,
            Consumer<List<Change>> failed
    ) {
        UUID playerId = player.getUniqueId();
        List<Change> changes = operation.changes();

        int[] cursor = {0};

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> {
                    try {
                        int processed = 0;

                        while (cursor[0] < changes.size()
                                && processed < MAX_BLOCKS_PER_TICK) {
                            Change change = changes.get(cursor[0]);

                            World world = Bukkit.getWorld(change.worldId());

                            if (world == null) {
                                throw new IllegalStateException(
                                        "Thế giới đích không còn được tải."
                                );
                            }

                            String blockData = forward
                                    ? change.after()
                                    : change.before();

                            world.getBlockAt(
                                    change.x(),
                                    change.y(),
                                    change.z()
                            ).setBlockData(
                                    Bukkit.createBlockData(blockData),
                                    false
                            );

                            cursor[0]++;
                            processed++;
                        }

                        if (cursor[0] >= changes.size()) {
                            finishTask(playerId);
                            completed.run();
                        }
                    } catch (RuntimeException exception) {
                        finishTask(playerId);

                        List<Change> applied = List.copyOf(
                                changes.subList(0, cursor[0])
                        );

                        plugin.getLogger().warning(
                                "Building operation failed: "
                                        + exception.getMessage()
                        );

                        failed.accept(applied);

                        if (player.isOnline()) {
                            player.sendMessage(
                                    "§cThao tác bị dừng sau "
                                            + cursor[0] + " block: "
                                            + safeMessage(exception)
                            );

                            openMain(player);
                        }
                    }
                },
                1L,
                1L
        );

        activeTasks.put(playerId, task);
    }

    private void finishTask(UUID playerId) {
        BukkitTask task = activeTasks.remove(playerId);

        if (task != null) {
            task.cancel();
        }

        busyPlayers.remove(playerId);
    }

    private void push(
            Map<UUID, Deque<BuildOperation>> histories,
            UUID playerId,
            BuildOperation operation
    ) {
        Deque<BuildOperation> history = histories.computeIfAbsent(
                playerId,
                ignored -> new ArrayDeque<>()
        );

        history.addLast(operation);

        while (history.size() > MAX_HISTORY) {
            history.removeFirst();
        }
    }

    private void clearClipboard(Player player) {
        try {
            Files.deleteIfExists(clipboardPath(player.getUniqueId()));

            player.sendMessage("§aĐã xóa clipboard đã lưu.");

            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );
        } catch (IOException exception) {
            player.sendMessage(
                    "§cKhông thể xóa clipboard: "
                            + exception.getMessage()
            );
        }

        openMain(player);
    }

    private void saveClipboard(
            UUID playerId,
            Clipboard clipboard
    ) throws IOException {
        Files.createDirectories(clipboardDirectory);

        Path path = clipboardPath(playerId);
        Path temporary = path.resolveSibling(
                path.getFileName() + ".tmp"
        );

        try (DataOutputStream output = new DataOutputStream(
                new BufferedOutputStream(
                        new GZIPOutputStream(
                                Files.newOutputStream(temporary)
                        )
                )
        )) {
            output.writeInt(SCHEMATIC_MAGIC);
            output.writeInt(clipboard.width());
            output.writeInt(clipboard.height());
            output.writeInt(clipboard.depth());

            for (String blockData : clipboard.blocks()) {
                output.writeUTF(blockData);
            }
        }

        try {
            Files.move(
                    temporary,
                    path,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
            );
        } catch (IOException atomicMoveFailed) {
            Files.move(
                    temporary,
                    path,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
            );
        }
    }

    private Clipboard loadClipboard(UUID playerId) {
        Path path = clipboardPath(playerId);

        if (!Files.isRegularFile(path)) {
            return null;
        }

        try (DataInputStream input = new DataInputStream(
                new BufferedInputStream(
                        new GZIPInputStream(Files.newInputStream(path))
                )
        )) {
            if (input.readInt() != SCHEMATIC_MAGIC) {
                throw new IOException(
                        "Clipboard không đúng định dạng PS-SMP."
                );
            }

            int width = input.readInt();
            int height = input.readInt();
            int depth = input.readInt();

            long volume = (long) width * height * depth;

            if (width < 1 || height < 1 || depth < 1
                    || volume > MAX_SELECTION_BLOCKS) {
                throw new IOException(
                        "Kích thước clipboard không hợp lệ."
                );
            }

            String[] blocks = new String[(int) volume];

            for (int index = 0; index < blocks.length; index++) {
                blocks[index] = input.readUTF();
                Bukkit.createBlockData(blocks[index]);
            }

            return new Clipboard(
                    width,
                    height,
                    depth,
                    blocks
            );
        } catch (IOException | IllegalArgumentException exception) {
            plugin.getLogger().warning(
                    "Could not read building clipboard for "
                            + playerId + ": " + exception.getMessage()
            );
            return null;
        }
    }

    private Path clipboardPath(UUID playerId) {
        return clipboardDirectory.resolve(playerId + ".psb");
    }

    private List<Material> buildMaterials() {
        return java.util.Arrays.stream(Material.values())
                .filter(Material::isBlock)
                .filter(Material::isItem)
                .filter(material -> material != Material.AIR
                        && material != Material.CAVE_AIR
                        && material != Material.VOID_AIR)
                .sorted(Comparator.comparing(Material::name))
                .toList();
    }

    private String prettyMaterial(Material material) {
        String[] parts = material.name()
                .toLowerCase(java.util.Locale.ROOT)
                .split("_");

        StringBuilder result = new StringBuilder();

        for (String part : parts) {
            if (result.length() > 0) {
                result.append(' ');
            }

            result.append(Character.toUpperCase(part.charAt(0)))
                    .append(part.substring(1));
        }

        return result.toString();
    }

    private void renderSelectionMarkers() {
        if (plugin == null || !plugin.isEnabled()) {
            return;
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            Selection selection = selections.get(player.getUniqueId());

            if (selection == null
                    || !selection.hasFirst()
                    || !selection.worldId().equals(player.getWorld().getUID())) {
                continue;
            }

            player.spawnParticle(
                    Particle.END_ROD,
                    selection.firstX() + 0.5,
                    selection.firstY() + 0.5,
                    selection.firstZ() + 0.5,
                    2,
                    0.08,
                    0.08,
                    0.08,
                    0.0
            );

            if (selection.hasBoth()) {
                player.spawnParticle(
                        Particle.HAPPY_VILLAGER,
                        selection.secondX() + 0.5,
                        selection.secondY() + 0.5,
                        selection.secondZ() + 0.5,
                        2,
                        0.08,
                        0.08,
                        0.08,
                        0.0
                );

                drawOutline(
                        player,
                        selection.region(player.getWorld())
                );
            }
        }
    }

    private void drawOutline(Player player, Region region) {
        double minX = region.minX();
        double minY = region.minY();
        double minZ = region.minZ();

        double maxX = region.maxX() + 1.0;
        double maxY = region.maxY() + 1.0;
        double maxZ = region.maxZ() + 1.0;

        double[][] corners = {
                {minX, minY, minZ},
                {maxX, minY, minZ},
                {minX, minY, maxZ},
                {maxX, minY, maxZ},
                {minX, maxY, minZ},
                {maxX, maxY, minZ},
                {minX, maxY, maxZ},
                {maxX, maxY, maxZ}
        };

        int[][] edges = {
                {0, 1}, {0, 2}, {1, 3}, {2, 3},
                {4, 5}, {4, 6}, {5, 7}, {6, 7},
                {0, 4}, {1, 5}, {2, 6}, {3, 7}
        };

        for (int[] edge : edges) {
            drawLine(
                    player,
                    corners[edge[0]],
                    corners[edge[1]]
            );
        }
    }

    private void drawLine(
            Player player,
            double[] start,
            double[] end
    ) {
        double dx = end[0] - start[0];
        double dy = end[1] - start[1];
        double dz = end[2] - start[2];

        int steps = Math.max(
                1,
                Math.min(
                        24,
                        (int) Math.ceil(
                                Math.sqrt(dx * dx + dy * dy + dz * dz)
                        )
                )
        );

        for (int index = 0; index <= steps; index++) {
            double progress = (double) index / steps;

            player.spawnParticle(
                    Particle.END_ROD,
                    start[0] + dx * progress,
                    start[1] + dy * progress,
                    start[2] + dz * progress,
                    1,
                    0,
                    0,
                    0,
                    0
            );
        }
    }

    private boolean requireOwner(CommandSender sender) {
        if (roles.isOwner(sender)) {
            return true;
        }

        sender.sendMessage(
                "§cChỉ Owner mới được sử dụng Building Tools."
        );

        return false;
    }

    private ItemStack item(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(List.of(lore));
            stack.setItemMeta(meta);
        }

        return stack;
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(
                Material.BLACK_STAINED_GLASS_PANE,
                "§r"
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }
    }

    private String coordinate(int value) {
        return Integer.toString(value);
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? "Lỗi không xác định."
                : message;
    }

    public void disable() {
        if (markerTask != null) {
            markerTask.cancel();
            markerTask = null;
        }

        for (BukkitTask task : activeTasks.values()) {
            task.cancel();
        }

        activeTasks.clear();
        busyPlayers.clear();
        selections.clear();
        undoHistory.clear();
        redoHistory.clear();
    }

    private enum View {
        MAIN,
        MATERIALS
    }

    private static final class BuildHolder
            implements InventoryHolder {

        private final UUID viewerId;
        private final View view;
        private final int page;
        private Inventory inventory;

        private BuildHolder(
                UUID viewerId,
                View view,
                int page
        ) {
            this.viewerId = viewerId;
            this.view = view;
            this.page = page;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private UUID viewerId() {
            return viewerId;
        }

        private View view() {
            return view;
        }

        private int page() {
            return page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private record Selection(
            UUID worldId,
            String worldName,
            int firstX,
            int firstY,
            int firstZ,
            int secondX,
            int secondY,
            int secondZ,
            boolean hasFirst,
            boolean hasSecond
    ) {

        private static Selection first(Block block) {
            return new Selection(
                    block.getWorld().getUID(),
                    block.getWorld().getName(),
                    block.getX(),
                    block.getY(),
                    block.getZ(),
                    0,
                    0,
                    0,
                    true,
                    false
            );
        }

        private Selection withFirst(Block block) {
            return new Selection(
                    block.getWorld().getUID(),
                    block.getWorld().getName(),
                    block.getX(),
                    block.getY(),
                    block.getZ(),
                    0,
                    0,
                    0,
                    true,
                    false
            );
        }

        private Selection withSecond(Block block) {
            return new Selection(
                    worldId,
                    worldName,
                    firstX,
                    firstY,
                    firstZ,
                    block.getX(),
                    block.getY(),
                    block.getZ(),
                    true,
                    true
            );
        }

        private boolean hasFirst() {
            return hasFirst;
        }

        private boolean hasBoth() {
            return hasFirst && hasSecond;
        }

        private String summary() {
            if (!hasBoth()) {
                return "Chưa đủ hai điểm.";
            }

            long volume = (long) (Math.abs(firstX - secondX) + 1)
                    * (Math.abs(firstY - secondY) + 1)
                    * (Math.abs(firstZ - secondZ) + 1);

            return "Kích thước "
                    + (Math.abs(firstX - secondX) + 1)
                    + "×"
                    + (Math.abs(firstY - secondY) + 1)
                    + "×"
                    + (Math.abs(firstZ - secondZ) + 1)
                    + " = "
                    + volume
                    + " block";
        }

        private Region region(World world) {
            return new Region(
                    world,
                    Math.min(firstX, secondX),
                    Math.min(firstY, secondY),
                    Math.min(firstZ, secondZ),
                    Math.max(firstX, secondX),
                    Math.max(firstY, secondY),
                    Math.max(firstZ, secondZ)
            );
        }
    }

    private record Region(
            World world,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ
    ) {

        private int width() {
            return maxX - minX + 1;
        }

        private int height() {
            return maxY - minY + 1;
        }

        private int depth() {
            return maxZ - minZ + 1;
        }

        private long volume() {
            return (long) width() * height() * depth();
        }
    }

    private record Clipboard(
            int width,
            int height,
            int depth,
            String[] blocks
    ) {

        private Clipboard {
            if ((long) width * height * depth != blocks.length) {
                throw new IllegalArgumentException(
                        "Clipboard dimensions do not match its block data."
                );
            }
        }

        private int volume() {
            return blocks.length;
        }

        private String summary() {
            return width + "×" + height + "×" + depth
                    + " (" + blocks.length + " block)";
        }
    }

    private record Change(
            UUID worldId,
            int x,
            int y,
            int z,
            String before,
            String after
    ) {
    }

    private record BuildOperation(
            String label,
            List<Change> changes
    ) {
    }
}
