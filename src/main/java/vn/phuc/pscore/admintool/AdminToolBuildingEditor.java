package vn.phuc.pscore.admintool;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.GameMode;
import org.bukkit.Location;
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
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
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
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Owner-only hotbar-based WorldEdit-style tools for Eco and Survival Spawn. */
public final class AdminToolBuildingEditor implements Listener {

    private static final int SCHEMATIC_MAGIC = 0x50534231;
    private static final int MAX_SELECTION_BLOCKS = 131_072;
    private static final int MAX_HISTORY_BLOCKS = 131_072;
    private static final int MAX_BLOCKS_PER_TICK = 350;
    private static final int MAX_HISTORY = 8;
    private static final int MAX_SHAPE_RADIUS = 90;
    private static final Pattern WEIGHTED_MATERIAL_PATTERN =
            Pattern.compile("^(.+?)\\s+(\\d+(?:\\.\\d+)?)\\s*%$");

    private final PSCore plugin;
    private final RoleDisplayService roles;
    private final ClusterFeatureModule clusters;
    private final NamespacedKey toolActionKey;
    private final Path legacyClipboardDirectory;
    private final Path structureDirectory;
    private final Path inventorySnapshotDirectory;

    private final Map<UUID, Selection> selections = new HashMap<>();
    private final Map<UUID, Deque<BuildOperation>> undoHistory = new HashMap<>();
    private final Map<UUID, Deque<BuildOperation>> redoHistory = new HashMap<>();
    private final Set<UUID> busyPlayers = new HashSet<>();
    private final Set<UUID> activeBuildPlayers = new HashSet<>();
    private final Map<UUID, BukkitTask> activeTasks = new HashMap<>();
    private final Map<UUID, ShapeCenter> shapeCenters = new HashMap<>();
    private final Map<UUID, PendingBuildInput> pendingInputs =
            new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, List<Material>> materialSearchResults =
            new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, PendingStructureSave> pendingStructureSaves =
            new java.util.concurrent.ConcurrentHashMap<>();

    private BukkitTask markerTask;

    public AdminToolBuildingEditor(
            PSCore plugin,
            RoleDisplayService roles,
            ClusterFeatureModule clusters
    ) {
        this.plugin = plugin;
        this.roles = roles;
        this.clusters = clusters;
        this.toolActionKey = new NamespacedKey(plugin, "building_tool_action");
        Path buildingDirectory = plugin.getDataFolder().toPath().resolve("building");
        this.legacyClipboardDirectory = buildingDirectory.resolve("clipboards");
        this.structureDirectory = buildingDirectory.resolve("structures");
        this.inventorySnapshotDirectory = plugin.getDataFolder()
                .toPath()
                .resolve("building")
                .resolve("inventory-snapshots");
    }

    public void start() {
        markerTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::renderSelectionMarkers,
                20L,
                10L
        );
    }

    /**
     * Building no longer opens a multi-page GUI. The complete tool set is
     * placed into the Owner's inventory by /unlockspawn.
     */
    public void openMain(Player player) {
        if (!requireOwner(player)) {
            return;
        }

        player.closeInventory();

        if (!activeBuildPlayers.contains(player.getUniqueId())) {
            player.sendMessage(
                    "§eHãy dùng §f/unlockspawn §eđể bật chế độ Building và nhận bộ công cụ."
            );
            return;
        }

        player.sendMessage(
                "§aBộ công cụ Building đang nằm trong hotbar. " +
                        "Slot cuối được chừa cho block để đặt thủ công."
        );
    }

    /**
     * Saves the real inventory before replacing it with the fixed Building
     * tool layout. The snapshot is persisted so a restart cannot destroy items.
     */
    public boolean beginBuildMode(Player player) {
        if (player == null || !player.isOnline() || !requireOwner(player)) {
            return false;
        }

        UUID playerId = player.getUniqueId();

        if (activeBuildPlayers.contains(playerId)) {
            return true;
        }

        Path snapshot = inventorySnapshotPath(playerId);

        if (!Files.isRegularFile(snapshot)) {
            try {
                saveInventorySnapshot(player);
            } catch (IOException exception) {
                plugin.getLogger().warning(
                        "Could not save inventory before Building mode for "
                                + playerId + ": " + exception.getMessage()
                );
                player.sendMessage(
                        "§cKhông thể lưu túi đồ. Building chưa được bật để tránh mất vật phẩm."
                );
                return false;
            }
        } else {
            YamlConfiguration existingSnapshot =
                    YamlConfiguration.loadConfiguration(snapshot.toFile());

            if (existingSnapshot.getInt("version", -1) != 1) {
                player.sendMessage(
                        "§cBản sao lưu túi đồ cũ không hợp lệ. Không thể bật Building an toàn."
                );
                return false;
            }

            if (!containsBuildTools(player)) {
                try {
                    Files.deleteIfExists(snapshot);
                    saveInventorySnapshot(player);
                } catch (IOException exception) {
                    player.sendMessage(
                            "§cKhông thể cập nhật bản sao lưu túi đồ. Building chưa được bật."
                    );
                    return false;
                }
            }
        }

        player.closeInventory();
        clearPlayerInventoryForBuild(player);
        giveBuildTools(player);

        selections.remove(playerId);
        shapeCenters.remove(playerId);
        pendingInputs.remove(playerId);
        materialSearchResults.remove(playerId);
        pendingStructureSaves.remove(playerId);
        activeBuildPlayers.add(playerId);

        player.updateInventory();
        player.sendMessage(
                "§aĐã bật bộ công cụ Building. §f8 công cụ đã được đặt vào 8 slot đầu hotbar."
        );
        player.sendMessage(
                "§7Slot 9 để block xây thủ công. Không cần tổ hợp phím; thao tác bằng chạm/click đơn giản."
        );
        player.sendMessage(
                "§7Rìu: chạm hai block liên tiếp để chọn hai góc; Barrier để hủy và xóa particle."
        );
        player.sendMessage(
                "§7Fill: mở menu chọn vùng, vuông, tròn, ellipse, cầu, trụ, tháp, nón, vòm hoặc đảo."
        );
        player.sendMessage(
                "§7Sau khi chọn hình, nhập block hoặc tỷ lệ như §fstone 70%, dirt 20%, gravel 10%."
        );
        player.sendMessage(
                "§7Đảo: chọn riêng vật liệu mặt trên và thân/đáy; mặt đảo dùng gần hết chiều ngang vùng đã chọn."
        );
        player.sendMessage(
                "§7Undo/Redo: chạm không khí để Undo, chạm block để Redo. Lưu công trình theo tên rồi Paste từ danh sách."
        );
        return true;
    }

    /**
     * Restores the exact inventory snapshot and removes the temporary tools.
     * A failed restore leaves Building unlocked so the Owner can retry safely.
     */
    public boolean endBuildMode(Player player) {
        if (player == null || !player.isOnline()) {
            return false;
        }

        UUID playerId = player.getUniqueId();
        Path snapshot = inventorySnapshotPath(playerId);

        if (busyPlayers.contains(playerId)) {
            player.sendMessage(
                    "§eĐang có thao tác Fill/Copy/Cut/Paste chạy. Hãy đợi hoàn tất rồi dùng /lockspawn."
            );
            return false;
        }

        if (activeBuildPlayers.contains(playerId)
                && !Files.isRegularFile(snapshot)) {
            player.sendMessage(
                    "§cKhông tìm thấy bản sao lưu túi đồ. Spawn chưa bị khóa để tránh mất vật phẩm."
            );
            return false;
        }

        if (Files.isRegularFile(snapshot)) {
            try {
                player.closeInventory();
                restoreInventorySnapshot(player);
            } catch (IOException | RuntimeException exception) {
                plugin.getLogger().warning(
                        "Could not restore inventory after Building mode for "
                                + playerId + ": " + exception.getMessage()
                );
                player.sendMessage(
                        "§cKhông thể khôi phục túi đồ. Spawn vẫn giữ trạng thái mở để bạn thử /lockspawn lại."
                );
                return false;
            }
        }

        activeBuildPlayers.remove(playerId);
        selections.remove(playerId);
        shapeCenters.remove(playerId);
        pendingInputs.remove(playerId);
        materialSearchResults.remove(playerId);
        pendingStructureSaves.remove(playerId);
        player.updateInventory();
        return true;
    }

    public boolean isBuildModeActive(Player player) {
        return player != null
                && activeBuildPlayers.contains(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWandUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        ToolAction toolAction = getToolAction(event.getItem());
        if (toolAction == null) {
            return;
        }

        Player player = event.getPlayer();
        event.setCancelled(true);

        if (!roles.isOwner(player)
                || !activeBuildPlayers.contains(player.getUniqueId())
                || !isBuildUnlockedFor(player)) {
            player.sendMessage(
                    "§cBuilding Tools chỉ hoạt động khi Owner đã dùng /unlockspawn."
            );
            return;
        }

        Action action = event.getAction();
        Block clickedBlock = event.getClickedBlock();

        if (toolAction == ToolAction.SELECT) {
            if (clickedBlock != null
                    && (action == Action.LEFT_CLICK_BLOCK
                    || action == Action.RIGHT_CLICK_BLOCK)) {
                selectCorner(player, clickedBlock);
            }
            return;
        }

        if (action != Action.RIGHT_CLICK_AIR
                && action != Action.RIGHT_CLICK_BLOCK
                && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }

        switch (toolAction) {
            case COPY -> beginSaveStructure(player, false);
            case PASTE -> openStructureMenu(player, 0);
            case CUT -> beginSaveStructure(player, true);
            case CLEAR_REGION -> clearSelection(player);
            case FILL_REGION -> openFillShapeMenu(player);
            case UNDO_REDO -> {
                if (clickedBlock == null) {
                    undo(player);
                } else {
                    redo(player);
                }
            }
            case CANCEL_SELECTION -> cancelSelection(player);
            case SELECT -> {
                // Handled above.
            }
        }
    }

    /**
     * Selects the two corners with two consecutive block interactions.
     * The same gesture works on Java desktop and Bedrock touch controls.
     */
    private void selectCorner(Player player, Block block) {
        UUID playerId = player.getUniqueId();
        Selection previous = selections.get(playerId);

        if (!isWithinSpawnBuildBounds(block.getWorld(), block.getX(), block.getY(), block.getZ())) {
            player.sendMessage("§cKhông thể chọn ngoài khu vực Spawn 300×64×300 block tính từ tâm Spawn.");
            return;
        }

        if (previous != null
                && !previous.worldId().equals(block.getWorld().getUID())) {
            player.sendMessage(
                    "§cHai điểm chọn phải nằm trong cùng một thế giới. Đã bắt đầu vùng mới."
            );
            previous = null;
        }

        if (previous == null || !previous.hasFirst() || previous.hasBoth()) {
            Selection updated = Selection.first(block);
            selections.put(playerId, updated);
            player.sendMessage(
                    "§aĐiểm 1 đã chọn: §f"
                            + block.getX() + ", "
                            + block.getY() + ", "
                            + block.getZ()
            );
            player.sendMessage("§7Chạm block thứ hai để hoàn tất vùng.");
        } else {
            Selection updated = previous.withSecond(block);
            selections.put(playerId, updated);
            player.sendMessage(
                    "§aĐiểm 2 đã chọn: §f"
                            + block.getX() + ", "
                            + block.getY() + ", "
                            + block.getZ()
            );
            player.sendMessage("§7" + updated.summary());
        }

        plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
    }

    private void openFillShapeMenu(Player player) {
        if (validSelection(player) == null) {
            return;
        }

        pendingInputs.remove(player.getUniqueId());
        materialSearchResults.remove(player.getUniqueId());
        FillMenuHolder holder = new FillMenuHolder(player.getUniqueId());
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8Building §7» §dChọn hình Fill"
        );
        holder.bind(inventory);

        inventory.setItem(4, createMenuItem(
                Material.BRICKS,
                "§d§lCHỌN KIỂU FILL",
                "§7Hình sẽ được tạo trong vùng đã chọn bằng hai góc.",
                "§7Sau khi chọn, nhập block hoặc tỷ lệ vật liệu trong chat.",
                "§7Ví dụ: §fstone 70%, dirt 20%, gravel 10%"
        ));
        for (FillShape shape : FillShape.values()) {
            if (shape == FillShape.ISLAND) {
                continue;
            }
            inventory.setItem(shape.slot(), createMenuItem(
                    shape.icon(),
                    shape.displayName(),
                    shape.description(),
                    "§eNhấn để chọn hình này."
            ));
        }
        inventory.setItem(FillShape.ISLAND.slot(), createMenuItem(
                Material.GRASS_BLOCK,
                "§a§lĐẢO NỔI",
                "§7Mặt trên tròn, phẳng, mép hơi tự nhiên.",
                "§7Thân thu nhỏ dần xuống một điểm nhọn.",
                "§7Chọn vật liệu mặt trên và thân/đáy riêng.",
                "§eNhấn để tạo đảo."
        ));
        inventory.setItem(22, createMenuItem(
                Material.BARRIER,
                "§c§lĐÓNG",
                "§7Đóng menu, không thực hiện Fill."
        ));

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFillMenuClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof FillMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId().equals(player.getUniqueId())
                || event.getClickedInventory() != top) {
            return;
        }

        if (!roles.isOwner(player)
                || !activeBuildPlayers.contains(player.getUniqueId())
                || !isBuildUnlockedFor(player)) {
            player.closeInventory();
            player.sendMessage("§cBuilding Tools không còn được mở cho bạn.");
            return;
        }

        int slot = event.getRawSlot();
        if (slot == 22) {
            player.closeInventory();
            return;
        }

        FillShape selected = FillShape.fromSlot(slot);
        if (selected == null) {
            return;
        }

        Region region = validSelection(player);
        if (region == null) {
            player.closeInventory();
            return;
        }

        plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
        player.closeInventory();

        if (selected == FillShape.ISLAND) {
            if (!validateIslandDimensions(player, region)) {
                return;
            }
            pendingInputs.put(
                    player.getUniqueId(),
                    PendingBuildInput.islandTopMaterialsPrompt()
            );
            player.sendMessage(
                    "§aĐã chọn §fĐẢO NỔI §atrong vùng §f"
                            + region.width() + "×" + region.height()
                            + "×" + region.depth() + "§a."
            );
            player.sendMessage(
                    "§eBƯỚC 1 — Nhập block mặt trên hoặc tỷ lệ, ví dụ: §fgrass_block 80%, moss_block 20%"
            );
            player.sendMessage(
                    "§7Mặt đảo phẳng, tròn hơi ngẫu nhiên và tận dụng tối đa cạnh ngắn của vùng đã chọn."
            );
            return;
        }

        pendingInputs.put(
                player.getUniqueId(),
                PendingBuildInput.regionMaterials(selected)
        );
        player.sendMessage(
                "§aĐã chọn kiểu Fill: §f" + selected.displayNamePlain() + "§a."
        );
        player.sendMessage(
                "§eNhập block hoặc tỷ lệ: §fstone 70%, dirt 20%, gravel 10%"
        );
        player.sendMessage(
                "§7Tổng tỷ lệ phải bằng 100%. Nhập một block đơn như §fstone §7cũng được."
        );
        player.sendMessage(
                "§7Có thể nhập tên gần đúng; kết quả chỉ hiển thị với bạn. Gõ §fcancel §7để hủy."
        );
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFillMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof FillMenuHolder) {
            event.setCancelled(true);
        }
    }

    private ItemStack createMenuItem(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(List.of(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    private void beginRegionFillPrompt(Player player) {
        if (validSelection(player) == null) {
            return;
        }

        pendingInputs.put(
                player.getUniqueId(),
                PendingBuildInput.regionMaterials()
        );

        player.sendMessage(
                "§e[Building] Nhập tên block bằng bàn phím để Fill. Ví dụ: §fstone"
        );
        player.sendMessage(
                "§eNhiều block: §fstone 50%, cobblestone 30%, mossy cobblestone 20%"
        );
        player.sendMessage(
                "§7Có thể nhập tên gần đúng để tìm. Kết quả và nội dung nhập chỉ hiển thị với bạn; dùng được trên PE và PC."
        );
        player.sendMessage(
                "§eTạo đảo nổi: nhập §fdao§e. Sau đó chọn block cho mặt trên và block cho phần thân/đáy riêng."
        );
    }

    private void beginShapeFill(Player player, Block clickedBlock) {
        if (clickedBlock == null) {
            player.sendMessage(
                    "§eHãy chạm hoặc click một block bằng công cụ Fill để đánh dấu tâm hình."
            );
            return;
        }

        int fillY = clickedBlock.getY() + 1;
        World world = clickedBlock.getWorld();

        if (fillY < world.getMinHeight() || fillY >= world.getMaxHeight()) {
            player.sendMessage(
                    "§cKhông thể Fill hình tại độ cao này."
            );
            return;
        }

        ShapeCenter center = new ShapeCenter(
                world.getUID(),
                world.getName(),
                clickedBlock.getX(),
                fillY,
                clickedBlock.getZ()
        );

        shapeCenters.put(player.getUniqueId(), center);
        pendingInputs.put(
                player.getUniqueId(),
                PendingBuildInput.shapeSpec(center)
        );

        player.sendMessage(
                "§aĐã đánh dấu tâm hình tại §f"
                        + center.x() + ", " + center.y() + ", " + center.z()
        );
        player.sendMessage(
                "§eNhập hình và bán kính bằng bàn phím: §fvuong 5 §ehoặc §ftron 5"
        );
        player.sendMessage(
                "§7Bán kính từ 1 đến " + MAX_SHAPE_RADIUS + " block. Hình Fill trên mặt phẳng ngang; PE và PC nhập cùng cú pháp."
        );
    }

    private void cancelSelection(Player player) {
        UUID playerId = player.getUniqueId();
        boolean hadSelection = selections.remove(playerId) != null;
        boolean hadShapeCenter = shapeCenters.remove(playerId) != null;
        boolean hadPrompt = pendingInputs.remove(playerId) != null;
        boolean hadSearch = materialSearchResults.remove(playerId) != null;
        boolean hadStructureSave = pendingStructureSaves.remove(playerId) != null;

        if (!hadSelection && !hadShapeCenter && !hadPrompt && !hadSearch
                && !hadStructureSave) {
            player.sendMessage("§eBạn chưa có vùng hoặc tâm hình nào đang chọn.");
            return;
        }

        player.sendMessage(
                "§aĐã hủy lựa chọn. Điểm đánh dấu và particle của vùng đã được xóa."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBuildChatInput(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        if (!pendingInputs.containsKey(playerId)
                && !pendingStructureSaves.containsKey(playerId)) {
            return;
        }

        String input = PlainTextComponentSerializer.plainText()
                .serialize(event.message())
                .trim();

        event.setCancelled(true);

        Bukkit.getScheduler().runTask(
                plugin,
                () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (pendingStructureSaves.containsKey(playerId)) {
                        handleStructureNameInput(player, input);
                    } else {
                        handleBuildChatInput(player, input);
                    }
                }
        );
    }

    private void handleBuildChatInput(Player player, String input) {
        UUID playerId = player.getUniqueId();
        PendingBuildInput pending = pendingInputs.get(playerId);

        if (pending == null) {
            return;
        }

        if (input.equalsIgnoreCase("cancel")
                || input.equalsIgnoreCase("huy")
                || input.equalsIgnoreCase("hủy")) {
            cancelSelection(player);
            return;
        }

        if (pending.stage() == PendingStage.REGION_MATERIALS
                && isIslandKeyword(input)) {
            Region region = validSelection(player);
            if (region == null || !validateIslandDimensions(player, region)) {
                return;
            }

            pendingInputs.put(
                    playerId,
                    PendingBuildInput.islandTopMaterialsPrompt()
            );

            player.sendMessage(
                    "§aĐã chọn tạo đảo nổi trong vùng §f"
                            + region.width() + "×"
                            + region.height() + "×"
                            + region.depth() + "§a."
            );
            player.sendMessage(
                    "§eBƯỚC 1 — Block mặt trên: nhập một block, ví dụ §fgrass block"
            );
            player.sendMessage(
                    "§7Mặt trên là một lớp phẳng hình tròn hơi ngẫu nhiên, mép tròn tự nhiên và không vượt khỏi vùng 2 góc."
            );
            player.sendMessage(
                    "§7Có thể phối nhiều block theo tỷ lệ, ví dụ: §fgrass block 80%, moss block 20%"
            );
            return;
        }

        if (pending.stage() == PendingStage.SHAPE_SPEC) {
            ShapeSpec spec = parseShapeSpec(input);

            if (spec == null) {
                player.sendMessage(
                        "§cSai định dạng. Nhập §fvuong 5 §choặc §ftron 5§c, bán kính 1-" +
                                MAX_SHAPE_RADIUS + "."
                );
                return;
            }

            pendingInputs.put(
                    playerId,
                    PendingBuildInput.shapeMaterials(pending.center(), spec)
            );

            player.sendMessage(
                    "§aĐã chọn hình §f" + spec.kind().displayName()
                            + " §abán kính §f" + spec.radius() + "§a."
            );
            player.sendMessage(
                    "§eNhập block: §fstone §ehoặc nhiều block và tỷ lệ: §fstone 50%, cobblestone 30%, mossy cobblestone 20%"
            );
            return;
        }

        if (pending.stage() == PendingStage.ISLAND_TOP_MATERIALS) {
            List<WeightedMaterial> topMaterials =
                    parseWeightedMaterials(player, input);
            if (topMaterials == null) {
                return;
            }

            pendingInputs.put(
                    playerId,
                    PendingBuildInput.islandBodyMaterials(topMaterials)
            );

            player.sendMessage(
                    "§aĐã lưu vật liệu mặt trên: §f" + materialsSummary(topMaterials) + "§a."
            );
            player.sendMessage(
                    "§eBƯỚC 2 — Block phần thân và đáy: nhập một block, ví dụ §fstone"
            );
            player.sendMessage(
                    "§7Phần thân sẽ thu nhỏ dần theo từng tầng và kết thúc bằng một điểm nhọn ở đáy."
            );
            player.sendMessage(
                    "§7Có thể phối nhiều block theo tỷ lệ, ví dụ: §fstone 70%, dirt 30%"
            );
            return;
        }

        List<WeightedMaterial> materials = parseWeightedMaterials(player, input);
        if (materials == null) {
            return;
        }

        if (pending.stage() == PendingStage.ISLAND_BODY_MATERIALS) {
            List<WeightedMaterial> topMaterials = pending.islandTopMaterials();
            pendingInputs.remove(playerId);
            fillIsland(player, topMaterials, materials);
            return;
        }

        pendingInputs.remove(playerId);

        if (pending.stage() == PendingStage.REGION_MATERIALS) {
            FillShape selected = pending.fillShape() == null
                    ? FillShape.REGION
                    : pending.fillShape();
            fillSelection(player, materials, selected);
            return;
        }

        if (pending.stage() == PendingStage.SHAPE_MATERIALS) {
            fillShape(player, pending.center(), pending.shapeSpec(), materials);
        }
    }

    private ShapeSpec parseShapeSpec(String input) {
        String[] parts = input.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length != 2) {
            return null;
        }

        ShapeKind kind = switch (parts[0]) {
            case "vuong", "vuông", "square" -> ShapeKind.SQUARE;
            case "tron", "tròn", "circle" -> ShapeKind.CIRCLE;
            default -> null;
        };

        if (kind == null) {
            return null;
        }

        final int radius;
        try {
            radius = Integer.parseInt(parts[1]);
        } catch (NumberFormatException exception) {
            return null;
        }

        if (radius < 1 || radius > MAX_SHAPE_RADIUS) {
            return null;
        }

        return new ShapeSpec(kind, radius);
    }

    private List<WeightedMaterial> parseWeightedMaterials(
            Player player,
            String input
    ) {
        if (input == null || input.isBlank()) {
            player.sendMessage("§cBạn chưa nhập tên block.");
            return null;
        }

        String[] entries = input.split("[,;]");
        List<WeightedMaterial> result = new ArrayList<>();

        if (!input.contains("%")) {
            List<Material> selectedMaterials = new ArrayList<>();
            Set<Material> uniqueMaterials = new HashSet<>();

            for (String entry : entries) {
                Material material = resolveBlockMaterial(player, entry.trim());
                if (material == null) {
                    return null;
                }

                if (!uniqueMaterials.add(material)) {
                    player.sendMessage(
                            "§cBlock §f" + prettyMaterial(material)
                                    + " §cđang bị khai báo trùng."
                    );
                    return null;
                }

                selectedMaterials.add(material);
            }

            double equalPercentage = 100.0 / selectedMaterials.size();
            return selectedMaterials.stream()
                    .map(material -> new WeightedMaterial(
                            material,
                            equalPercentage
                    ))
                    .toList();
        }

        double total = 0.0;
        Set<Material> used = new HashSet<>();

        for (String entry : entries) {
            Matcher matcher = WEIGHTED_MATERIAL_PATTERN.matcher(entry.trim());

            if (!matcher.matches()) {
                player.sendMessage(
                        "§cMỗi block phải có dạng §fstone 50%§c và các mục cách nhau bằng dấu phẩy."
                );
                return null;
            }

            String materialName = matcher.group(1).trim();
            double percentage;

            try {
                percentage = Double.parseDouble(matcher.group(2));
            } catch (NumberFormatException exception) {
                player.sendMessage("§cPhần trăm block không hợp lệ.");
                return null;
            }

            if (percentage <= 0.0 || percentage > 100.0) {
                player.sendMessage(
                        "§cPhần trăm mỗi block phải lớn hơn 0 và không vượt quá 100."
                );
                return null;
            }

            Material material = resolveBlockMaterial(player, materialName);
            if (material == null) {
                return null;
            }

            if (!used.add(material)) {
                player.sendMessage(
                        "§cBlock §f" + prettyMaterial(material)
                                + " §cđang bị khai báo trùng."
                );
                return null;
            }

            result.add(new WeightedMaterial(material, percentage));
            total += percentage;
        }

        if (Math.abs(total - 100.0) > 0.0001) {
            player.sendMessage(
                    "§cTổng tỷ lệ phải đúng 100%. Hiện tại: §f"
                            + String.format(Locale.ROOT, "%.2f", total) + "%."
            );
            return null;
        }

        return List.copyOf(result);
    }

    private Material resolveBlockMaterial(Player player, String query) {
        UUID playerId = player.getUniqueId();
        List<Material> previousResults = materialSearchResults.get(playerId);

        if (previousResults != null && query.trim().matches("\\d{1,2}")) {
            int selectedIndex;
            try {
                selectedIndex = Integer.parseInt(query.trim()) - 1;
            } catch (NumberFormatException exception) {
                selectedIndex = -1;
            }

            if (selectedIndex >= 0 && selectedIndex < previousResults.size()) {
                materialSearchResults.remove(playerId);
                Material selected = previousResults.get(selectedIndex);
                player.sendMessage(
                        "§aĐã chọn block: §f" + prettyMaterial(selected)
                );
                return selected;
            }

            player.sendMessage(
                    "§cSố thứ tự không hợp lệ. Chọn từ 1 đến "
                            + previousResults.size() + "."
            );
            return null;
        }

        materialSearchResults.remove(playerId);
        String normalized = normalizeMaterialName(query);

        if (normalized.isBlank()) {
            player.sendMessage("§cTên block không hợp lệ.");
            return null;
        }

        Material exact = Material.matchMaterial(
                query.trim()
                        .replace(' ', '_')
                        .replace('-', '_')
                        .toUpperCase(Locale.ROOT)
        );
        if (isFillableMaterial(exact)) {
            return exact;
        }

        exact = buildMaterials().stream()
                .filter(material -> normalizeMaterialName(material.name())
                        .equals(normalized))
                .findFirst()
                .orElse(null);
        if (exact != null) {
            return exact;
        }

        List<Material> matches = findMaterialMatches(normalized);

        if (matches.size() == 1) {
            player.sendMessage(
                    "§aĐã tìm thấy block: §f" + prettyMaterial(matches.get(0))
            );
            return matches.get(0);
        }

        if (matches.isEmpty()) {
            player.sendMessage(
                    "§cKhông tìm thấy block phù hợp với §f" + query
                            + "§c. Hãy thử tên khác."
            );
            return null;
        }

        List<Material> choices = List.copyOf(
                matches.subList(0, Math.min(10, matches.size()))
        );
        materialSearchResults.put(player.getUniqueId(), choices);

        player.sendMessage(
                "§eCác block khớp với §f" + query + "§e:"
        );

        for (int index = 0; index < choices.size(); index++) {
            player.sendMessage(
                    "§7" + (index + 1) + ". §f" + prettyMaterial(choices.get(index))
                            + " §8(" + choices.get(index).name().toLowerCase(Locale.ROOT) + ")"
            );
        }

        player.sendMessage(
                "§eNhập số thứ tự để chọn block, hoặc nhập tên đầy đủ."
        );
        return null;
    }

    private List<Material> findMaterialMatches(String normalizedQuery) {
        String query = normalizeMaterialName(normalizedQuery);

        return buildMaterials().stream()
                .filter(material -> {
                    String materialName = normalizeMaterialName(
                            prettyMaterial(material)
                    );
                    return materialName.contains(query)
                            || material.name().toLowerCase(Locale.ROOT)
                            .replace("_", "")
                            .contains(query);
                })
                .sorted(Comparator
                        .comparingInt((Material material) -> {
                            String name = normalizeMaterialName(prettyMaterial(material));
                            if (name.equals(query)) {
                                return 0;
                            }
                            if (name.startsWith(query)) {
                                return 1;
                            }
                            return 2;
                        })
                        .thenComparing(Material::name))
                .limit(20)
                .toList();
    }

    private String normalizeMaterialName(String value) {
        String normalized = value == null
                ? ""
                : value.trim().toLowerCase(Locale.ROOT);

        if (normalized.startsWith("minecraft:")) {
            normalized = normalized.substring("minecraft:".length());
        }

        return normalized.replaceAll("[^a-z0-9]", "");
    }

    private boolean isFillableMaterial(Material material) {
        return material != null
                && material.isBlock()
                && material.isItem()
                && material != Material.AIR
                && material != Material.CAVE_AIR
                && material != Material.VOID_AIR;
    }

    private void fillSelection(
            Player player,
            List<WeightedMaterial> materials
    ) {
        fillSelection(player, materials, FillShape.REGION);
    }

    private void fillSelection(
            Player player,
            List<WeightedMaterial> materials,
            FillShape shape
    ) {
        Region region = validSelection(player);
        if (region == null) {
            return;
        }
        if (shape == FillShape.ISLAND) {
            player.sendMessage("§cHãy chọn Đảo nổi trong menu Fill để nhập hai loại vật liệu riêng.");
            return;
        }

        List<BlockPosition> positions = collectFillPositions(region, shape);
        if (positions.isEmpty()) {
            player.sendMessage("§cHình đã chọn không tạo ra block nào trong vùng.");
            return;
        }

        List<Material> assignments = buildWeightedAssignments(
                materials,
                positions.size()
        );
        List<Change> changes = new ArrayList<>(positions.size());

        for (int index = 0; index < positions.size(); index++) {
            BlockPosition position = positions.get(index);
            addMaterialChange(
                    changes,
                    region.world(),
                    position.x(),
                    position.y(),
                    position.z(),
                    assignments.get(index)
            );
        }

        startNewOperation(
                player,
                "Fill " + shape.displayNamePlain()
                        + " bằng " + materialsSummary(materials),
                changes
        );
    }

    private List<BlockPosition> collectFillPositions(
            Region region,
            FillShape shape
    ) {
        List<BlockPosition> positions = new ArrayList<>();
        double centerX = (region.minX() + region.maxX()) / 2.0;
        double centerY = (region.minY() + region.maxY()) / 2.0;
        double centerZ = (region.minZ() + region.maxZ()) / 2.0;

        switch (shape) {
            case REGION -> {
                for (int y = region.minY(); y <= region.maxY(); y++) {
                    for (int z = region.minZ(); z <= region.maxZ(); z++) {
                        for (int x = region.minX(); x <= region.maxX(); x++) {
                            positions.add(new BlockPosition(x, y, z));
                        }
                    }
                }
            }
            case SQUARE -> {
                int side = Math.min(region.width(), region.depth());
                int startX = region.minX() + (region.width() - side) / 2;
                int startZ = region.minZ() + (region.depth() - side) / 2;
                for (int x = startX; x < startX + side; x++) {
                    for (int z = startZ; z < startZ + side; z++) {
                        positions.add(new BlockPosition(x, region.maxY(), z));
                    }
                }
            }
            case CIRCLE -> {
                double radius = Math.min(region.width(), region.depth()) / 2.0;
                double radiusSquared = radius * radius;
                for (int x = region.minX(); x <= region.maxX(); x++) {
                    double dx = x - centerX;
                    for (int z = region.minZ(); z <= region.maxZ(); z++) {
                        double dz = z - centerZ;
                        if (dx * dx + dz * dz <= radiusSquared + 1.0E-9) {
                            positions.add(new BlockPosition(x, region.maxY(), z));
                        }
                    }
                }
            }
            case ELLIPSE -> {
                double radiusX = region.width() / 2.0;
                double radiusZ = region.depth() / 2.0;
                for (int x = region.minX(); x <= region.maxX(); x++) {
                    double dx = (x - centerX) / radiusX;
                    for (int z = region.minZ(); z <= region.maxZ(); z++) {
                        double dz = (z - centerZ) / radiusZ;
                        if (dx * dx + dz * dz <= 1.0 + 1.0E-9) {
                            positions.add(new BlockPosition(x, region.maxY(), z));
                        }
                    }
                }
            }
            case SPHERE -> {
                double radius = Math.min(
                        region.width(),
                        Math.min(region.height(), region.depth())
                ) / 2.0;
                double radiusSquared = radius * radius;
                for (int y = region.minY(); y <= region.maxY(); y++) {
                    double dy = y - centerY;
                    for (int x = region.minX(); x <= region.maxX(); x++) {
                        double dx = x - centerX;
                        for (int z = region.minZ(); z <= region.maxZ(); z++) {
                            double dz = z - centerZ;
                            if (dx * dx + dy * dy + dz * dz
                                    <= radiusSquared + 1.0E-9) {
                                positions.add(new BlockPosition(x, y, z));
                            }
                        }
                    }
                }
            }
            case CYLINDER -> {
                double radius = Math.min(region.width(), region.depth()) / 2.0;
                double radiusSquared = radius * radius;
                for (int y = region.minY(); y <= region.maxY(); y++) {
                    for (int x = region.minX(); x <= region.maxX(); x++) {
                        double dx = x - centerX;
                        for (int z = region.minZ(); z <= region.maxZ(); z++) {
                            double dz = z - centerZ;
                            if (dx * dx + dz * dz <= radiusSquared + 1.0E-9) {
                                positions.add(new BlockPosition(x, y, z));
                            }
                        }
                    }
                }
            }
            case PYRAMID -> {
                for (int y = region.minY(); y <= region.maxY(); y++) {
                    double progress = (y - region.minY())
                            / (double) Math.max(1, region.height() - 1);
                    if (y == region.maxY()) {
                        positions.addAll(centeredPositions(region, y));
                        continue;
                    }
                    double scale = 1.0 - progress;
                    double halfX = (region.width() - 1) / 2.0 * scale;
                    double halfZ = (region.depth() - 1) / 2.0 * scale;
                    for (int x = region.minX(); x <= region.maxX(); x++) {
                        if (Math.abs(x - centerX) > halfX + 0.5) {
                            continue;
                        }
                        for (int z = region.minZ(); z <= region.maxZ(); z++) {
                            if (Math.abs(z - centerZ) <= halfZ + 0.5) {
                                positions.add(new BlockPosition(x, y, z));
                            }
                        }
                    }
                }
            }
            case CONE -> {
                for (int y = region.minY(); y <= region.maxY(); y++) {
                    double progress = (y - region.minY())
                            / (double) Math.max(1, region.height() - 1);
                    if (y == region.maxY()) {
                        positions.addAll(centeredPositions(region, y));
                        continue;
                    }
                    double radiusScale = 1.0 - progress;
                    double radiusX = Math.max(0.5, region.width() / 2.0 * radiusScale);
                    double radiusZ = Math.max(0.5, region.depth() / 2.0 * radiusScale);
                    for (int x = region.minX(); x <= region.maxX(); x++) {
                        double dx = (x - centerX) / radiusX;
                        for (int z = region.minZ(); z <= region.maxZ(); z++) {
                            double dz = (z - centerZ) / radiusZ;
                            if (dx * dx + dz * dz <= 1.0 + 1.0E-9) {
                                positions.add(new BlockPosition(x, y, z));
                            }
                        }
                    }
                }
            }
            case DOME -> {
                for (int y = region.minY(); y <= region.maxY(); y++) {
                    double progress = (y - region.minY())
                            / (double) Math.max(1, region.height() - 1);
                    if (y == region.maxY()) {
                        positions.addAll(centeredPositions(region, y));
                        continue;
                    }
                    double radiusScale = Math.sqrt(Math.max(0.0, 1.0 - progress * progress));
                    double radiusX = Math.max(0.5, region.width() / 2.0 * radiusScale);
                    double radiusZ = Math.max(0.5, region.depth() / 2.0 * radiusScale);
                    for (int x = region.minX(); x <= region.maxX(); x++) {
                        double dx = (x - centerX) / radiusX;
                        for (int z = region.minZ(); z <= region.maxZ(); z++) {
                            double dz = (z - centerZ) / radiusZ;
                            if (dx * dx + dz * dz <= 1.0 + 1.0E-9) {
                                positions.add(new BlockPosition(x, y, z));
                            }
                        }
                    }
                }
            }
            case ISLAND -> {
                // Island uses its own two-material geometry pipeline.
            }
        }

        return positions;
    }

    private List<BlockPosition> centeredPositions(Region region, int y) {
        int firstCenterX = region.minX() + (region.width() - 1) / 2;
        int lastCenterX = region.minX() + region.width() / 2;
        int firstCenterZ = region.minZ() + (region.depth() - 1) / 2;
        int lastCenterZ = region.minZ() + region.depth() / 2;

        List<BlockPosition> center = new ArrayList<>(4);
        for (int x = firstCenterX; x <= lastCenterX; x++) {
            for (int z = firstCenterZ; z <= lastCenterZ; z++) {
                center.add(new BlockPosition(x, y, z));
            }
        }
        return center;
    }

    private void fillShape(
            Player player,
            ShapeCenter center,
            ShapeSpec spec,
            List<WeightedMaterial> materials
    ) {
        World world = Bukkit.getWorld(center.worldId());

        if (world == null
                || !world.getUID().equals(player.getWorld().getUID())) {
            player.sendMessage(
                    "§cBạn phải ở đúng thế giới đã đánh dấu tâm hình."
            );
            shapeCenters.remove(player.getUniqueId());
            return;
        }

        long squareSide = (long) spec.radius() * 2L + 1L;
        long maximumBlocks = squareSide * squareSide;

        if (maximumBlocks > MAX_SELECTION_BLOCKS) {
            player.sendMessage(
                    "§cHình quá lớn. Giảm bán kính để nằm trong giới hạn "
                            + MAX_SELECTION_BLOCKS + " block."
            );
            return;
        }

        if (center.y() < world.getMinHeight()
                || center.y() >= world.getMaxHeight()) {
            player.sendMessage("§cTâm hình nằm ngoài chiều cao thế giới.");
            return;
        }

        int targetCount = countShapeBlocks(spec);
        List<Material> assignments = buildWeightedAssignments(
                materials,
                targetCount
        );
        List<Change> changes = new ArrayList<>(targetCount);
        int materialIndex = 0;

        for (int dx = -spec.radius(); dx <= spec.radius(); dx++) {
            for (int dz = -spec.radius(); dz <= spec.radius(); dz++) {
                if (spec.kind() == ShapeKind.CIRCLE
                        && dx * dx + dz * dz > spec.radius() * spec.radius()) {
                    continue;
                }

                addMaterialChange(
                        changes,
                        world,
                        center.x() + dx,
                        center.y(),
                        center.z() + dz,
                        assignments.get(materialIndex++)
                );
            }
        }

        shapeCenters.remove(player.getUniqueId());

        startNewOperation(
                player,
                "Fill hình " + spec.kind().displayName()
                        + " R" + spec.radius()
                        + " bằng " + materialsSummary(materials),
                changes
        );
    }

    /**
     * Builds a floating island from the selected cuboid.
     *
     * The uppermost layer is a flat, irregular round disk. Its diameter is
     * constrained by the smaller of the selected width and depth, so the disk
     * cannot leave the selected X/Z bounds. The radial edge is varied slightly
     * at random to avoid a mathematically perfect circle.
     *
     * The lower body uses a separate material selection and narrows layer by
     * layer until it reaches one pointed block at the bottom.
     */
    private void fillIsland(
            Player player,
            List<WeightedMaterial> topMaterials,
            List<WeightedMaterial> bodyMaterials
    ) {
        Region region = validSelection(player);
        if (region == null || !validateIslandDimensions(player, region)) {
            return;
        }

        World world = region.world();
        int width = region.width();
        int height = region.height();
        int depth = region.depth();

        double centerX = region.minX() + (width - 1) / 2.0;
        double centerZ = region.minZ() + (depth - 1) / 2.0;
        // The radius reaches the selected boundary instead of shrinking inward.
        // A circle is necessarily limited by the shorter of the two horizontal sides.
        double baseRadius = Math.min(width, depth) / 2.0;

        if (baseRadius <= 0.0) {
            player.sendMessage(
                    "§cVùng chọn quá nhỏ để tạo mặt đảo hình tròn."
            );
            return;
        }

        double[] edgeProfile = createIslandEdgeProfile();
        List<IslandBlock> topBlocks = collectIslandLayer(
                region,
                region.maxY(),
                centerX,
                centerZ,
                baseRadius,
                1.0,
                edgeProfile
        );

        if (topBlocks.isEmpty()) {
            player.sendMessage(
                    "§cKhông tạo được mặt đảo trong vùng đã chọn. Hãy chọn vùng rộng hơn."
            );
            return;
        }

        List<IslandBlock> bodyBlocks = new ArrayList<>();

        // For an even-sized selection the exact center lies between blocks.
        // Use the 2×2 (or 2×1/1×2) center group so the tip stays centered
        // instead of shifting half a block toward one corner.
        // Each lower layer is narrower than the layer above it.
        for (int y = region.maxY() - 1; y > region.minY(); y--) {
            double verticalScale = (y - region.minY())
                    / (double) (height - 1);

            List<IslandBlock> layer = collectIslandLayer(
                    region,
                    y,
                    centerX,
                    centerZ,
                    baseRadius,
                    verticalScale,
                    edgeProfile
            );

            // Keep the underside continuous even when the selected cuboid
            // has an even width/depth and the shrinking radius falls between
            // block centers.
            if (layer.isEmpty()) {
                for (BlockPosition centerBlock : centeredPositions(region, y)) {
                    layer.add(new IslandBlock(
                            centerBlock.x(),
                            centerBlock.y(),
                            centerBlock.z()
                    ));
                }
            }

            bodyBlocks.addAll(layer);
        }

        // A tiny centered tip footprint (1–4 blocks) keeps even selections
        // geometrically centered on the Minecraft block grid.
        for (BlockPosition centerBlock : centeredPositions(region, region.minY())) {
            bodyBlocks.add(new IslandBlock(
                    centerBlock.x(),
                    centerBlock.y(),
                    centerBlock.z()
            ));
        }

        List<Material> topAssignments = buildWeightedAssignments(
                topMaterials,
                topBlocks.size()
        );
        List<Material> bodyAssignments = buildWeightedAssignments(
                bodyMaterials,
                bodyBlocks.size()
        );

        List<Change> changes = new ArrayList<>(
                topBlocks.size() + bodyBlocks.size()
        );

        for (int index = 0; index < bodyBlocks.size(); index++) {
            IslandBlock position = bodyBlocks.get(index);
            addMaterialChange(
                    changes,
                    world,
                    position.x(),
                    position.y(),
                    position.z(),
                    bodyAssignments.get(index)
            );
        }

        for (int index = 0; index < topBlocks.size(); index++) {
            IslandBlock position = topBlocks.get(index);
            addMaterialChange(
                    changes,
                    world,
                    position.x(),
                    position.y(),
                    position.z(),
                    topAssignments.get(index)
            );
        }

        startNewOperation(
                player,
                "Tạo đảo nổi " + width + "×" + height + "×" + depth
                        + " | Mặt trên: " + materialsSummary(topMaterials)
                        + " | Thân/đáy: " + materialsSummary(bodyMaterials),
                changes
        );
    }

    /**
     * Produces a gently uneven radial outline. Neighboring values are
     * interpolated later, keeping the top surface round rather than jagged.
     */
    private double[] createIslandEdgeProfile() {
        int sectors = 72;
        double[] profile = new double[sectors];
        ThreadLocalRandom random = ThreadLocalRandom.current();

        for (int index = 0; index < sectors; index++) {
            profile[index] = random.nextDouble(0.985, 1.015);
        }

        // Keep the four main directions at the selected maximum radius.
        // This preserves the recognizable circular footprint even in the
        // smallest allowed 3×3 selection, where there are few edge blocks.
        profile[0] = 1.0;
        profile[sectors / 4] = 1.0;
        profile[sectors / 2] = 1.0;
        profile[(sectors * 3) / 4] = 1.0;

        return profile;
    }

    private List<IslandBlock> collectIslandLayer(
            Region region,
            int y,
            double centerX,
            double centerZ,
            double baseRadius,
            double verticalScale,
            double[] edgeProfile
    ) {
        List<IslandBlock> layer = new ArrayList<>();
        double radiusScale = baseRadius * verticalScale;

        for (int x = region.minX(); x <= region.maxX(); x++) {
            double offsetX = x - centerX;

            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                double offsetZ = z - centerZ;
                double distance = Math.sqrt(
                        offsetX * offsetX + offsetZ * offsetZ
                );

                double angle = Math.atan2(offsetZ, offsetX);
                double edgeFactor = islandEdgeFactor(angle, edgeProfile);
                double allowedRadius = radiusScale * edgeFactor;

                if (distance <= allowedRadius + 1.0E-9) {
                    layer.add(new IslandBlock(x, y, z));
                }
            }
        }

        return layer;
    }

    private double islandEdgeFactor(
            double angle,
            double[] edgeProfile
    ) {
        double fullCircle = Math.PI * 2.0;
        double normalizedAngle = angle % fullCircle;

        if (normalizedAngle < 0.0) {
            normalizedAngle += fullCircle;
        }

        double sectorPosition = normalizedAngle
                / fullCircle * edgeProfile.length;
        int firstIndex = (int) Math.floor(sectorPosition);
        double fraction = sectorPosition - firstIndex;
        int secondIndex = (firstIndex + 1) % edgeProfile.length;

        // Smoothstep avoids sharp corners between random outline sectors.
        fraction = fraction * fraction * (3.0 - 2.0 * fraction);

        return edgeProfile[firstIndex] * (1.0 - fraction)
                + edgeProfile[secondIndex] * fraction;
    }

    private boolean isIslandKeyword(String input) {
        if (input == null) {
            return false;
        }

        String normalized = input.trim().toLowerCase(Locale.ROOT);
        return normalized.equals("dao")
                || normalized.equals("đảo")
                || normalized.equals("island")
                || normalized.equals("floating island");
    }

    private boolean validateIslandDimensions(
            Player player,
            Region region
    ) {
        if (region.width() < 3
                || region.depth() < 3
                || region.height() < 3) {
            player.sendMessage(
                    "§cĐảo cần vùng tối thiểu 3×3×3 block. Hãy chọn lại hai góc để có đủ rộng, cao và sâu."
            );
            return false;
        }

        return true;
    }

    private int countShapeBlocks(ShapeSpec spec) {
        if (spec.kind() == ShapeKind.SQUARE) {
            int side = spec.radius() * 2 + 1;
            return side * side;
        }

        int count = 0;
        int squaredRadius = spec.radius() * spec.radius();

        for (int dx = -spec.radius(); dx <= spec.radius(); dx++) {
            for (int dz = -spec.radius(); dz <= spec.radius(); dz++) {
                if (dx * dx + dz * dz <= squaredRadius) {
                    count++;
                }
            }
        }

        return count;
    }

    /**
     * Builds an exact rounded percentage allocation, then shuffles it so the
     * selected materials are interspersed instead of appearing in stripes.
     */
    private List<Material> buildWeightedAssignments(
            List<WeightedMaterial> materials,
            int targetCount
    ) {
        Map<Material, Integer> counts = new java.util.EnumMap<>(Material.class);
        List<MaterialAllocation> allocations = new ArrayList<>(materials.size());
        int allocated = 0;

        for (WeightedMaterial weighted : materials) {
            double exactCount = targetCount * weighted.percentage() / 100.0;
            int wholeCount = (int) Math.floor(exactCount);
            counts.put(weighted.material(), wholeCount);
            allocations.add(new MaterialAllocation(
                    weighted.material(),
                    exactCount - wholeCount
            ));
            allocated += wholeCount;
        }

        int remaining = targetCount - allocated;
        allocations.sort(Comparator.comparingDouble(
                MaterialAllocation::fractionalRemainder
        ).reversed());

        for (int index = 0; index < remaining; index++) {
            Material material = allocations.get(
                    index % allocations.size()
            ).material();
            counts.compute(material, (ignored, current) -> current + 1);
        }

        List<Material> assignments = new ArrayList<>(targetCount);
        for (WeightedMaterial weighted : materials) {
            int count = counts.getOrDefault(weighted.material(), 0);
            for (int index = 0; index < count; index++) {
                assignments.add(weighted.material());
            }
        }

        Collections.shuffle(assignments, ThreadLocalRandom.current());
        return assignments;
    }

    private void addMaterialChange(
            List<Change> changes,
            World world,
            int x,
            int y,
            int z,
            Material material
    ) {
        String after = material.createBlockData().getAsString();
        Block block = world.getBlockAt(x, y, z);
        String before = block.getBlockData().getAsString();

        if (!before.equals(after)) {
            changes.add(new Change(
                    world.getUID(),
                    x,
                    y,
                    z,
                    before,
                    after
            ));
        }
    }

    private String materialsSummary(List<WeightedMaterial> materials) {
        StringBuilder summary = new StringBuilder();

        for (WeightedMaterial weighted : materials) {
            if (summary.length() > 0) {
                summary.append(", ");
            }

            String percentage = java.math.BigDecimal
                    .valueOf(weighted.percentage())
                    .stripTrailingZeros()
                    .toPlainString();

            summary.append(prettyMaterial(weighted.material()))
                    .append(' ')
                    .append(percentage)
                    .append('%');
        }

        return summary.toString();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWandBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (activeBuildPlayers.contains(player.getUniqueId())
                && getToolAction(player.getInventory().getItemInMainHand()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBuildPlayerDeath(PlayerDeathEvent event) {
        if (!activeBuildPlayers.contains(event.getEntity().getUniqueId())) {
            return;
        }

        event.setKeepInventory(true);
        event.getDrops().clear();
        event.setDroppedExp(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onToolDrop(PlayerDropItemEvent event) {
        if (activeBuildPlayers.contains(event.getPlayer().getUniqueId())
                && getToolAction(event.getItemDrop().getItemStack()) != null) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(
                    "§cKhông thể vứt công cụ Building."
            );
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onToolSwap(PlayerSwapHandItemsEvent event) {
        if (activeBuildPlayers.contains(event.getPlayer().getUniqueId())) {
            if (getToolAction(event.getMainHandItem()) != null
                    || getToolAction(event.getOffHandItem()) != null) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onToolInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)
                || !activeBuildPlayers.contains(player.getUniqueId())) {
            return;
        }

        boolean clickedToolHotbar = event.getClickedInventory() == player.getInventory()
                && event.getSlot() >= 0
                && event.getSlot() < 8;
        boolean swapsWithToolHotbar = event.getHotbarButton() >= 0
                && getToolAction(player.getInventory().getItem(
                event.getHotbarButton()
                )) != null;
        boolean touchesBuildTool = getToolAction(event.getCurrentItem()) != null
                || getToolAction(event.getCursor()) != null;

        if (clickedToolHotbar || swapsWithToolHotbar || touchesBuildTool) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onToolInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)
                || !activeBuildPlayers.contains(player.getUniqueId())) {
            return;
        }

        boolean touchesToolHotbar = event.getRawSlots().stream().anyMatch(rawSlot -> {
            if (event.getView().getInventory(rawSlot) != player.getInventory()) {
                return false;
            }

            int playerSlot = event.getView().convertSlot(rawSlot);
            return playerSlot >= 0 && playerSlot < 8;
        });

        if (touchesToolHotbar) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBuildModePickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player
                && activeBuildPlayers.contains(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBuildPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        Bukkit.getScheduler().runTaskLater(
                plugin,
                () -> {
                    if (!player.isOnline()) {
                        return;
                    }

                    if (isBuildUnlockedFor(player) && roles.isOwner(player)) {
                        beginBuildMode(player);
                        return;
                    }

                    if (Files.isRegularFile(
                            inventorySnapshotPath(player.getUniqueId())
                    )) {
                        try {
                            restoreInventorySnapshot(player);
                            player.sendMessage(
                                    "§aĐã khôi phục túi đồ trước lần bảo trì/khởi động lại Building."
                            );
                        } catch (IOException | RuntimeException exception) {
                            plugin.getLogger().warning(
                                    "Could not restore pending Building inventory for "
                                            + player.getUniqueId() + ": "
                                            + exception.getMessage()
                            );
                        }
                    }
                },
                5L
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBuildPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        activeBuildPlayers.remove(playerId);
        selections.remove(playerId);
        shapeCenters.remove(playerId);
        pendingInputs.remove(playerId);
        materialSearchResults.remove(playerId);
        pendingStructureSaves.remove(playerId);
    }

    private boolean isBuildUnlockedFor(Player player) {
        vn.phuc.pscore.spawn.SpawnFeatureModule spawnFeature =
                plugin.getFeature(vn.phuc.pscore.spawn.SpawnFeatureModule.class);

        if (spawnFeature != null
                && spawnFeature.isSpawnWorld(player.getWorld())
                && spawnFeature.isBuildUnlocked()) {
            return true;
        }

        return clusters.isSurvivalSpawnWorld(player.getWorld())
                && clusters.isSurvivalSpawnUnlocked();
    }

    private void giveBuildTools(Player player) {
        PlayerInventory inventory = player.getInventory();

        inventory.setItem(0, createTool(
                Material.GOLDEN_AXE,
                ToolAction.SELECT,
                "§6§lCHỌN VÙNG",
                "§7Chạm block lần 1: chọn góc 1.",
                "§7Chạm block lần 2: chọn góc 2.",
                "§7Dùng được bằng chạm trên PE và click trên PC."
        ));
        inventory.setItem(1, createTool(
                Material.WRITABLE_BOOK,
                ToolAction.COPY,
                "§b§lLƯU CÔNG TRÌNH",
                "§7Lưu vùng đã chọn thành công trình có tên.",
                "§7Công trình được lưu riêng và tồn tại sau restart."
        ));
        inventory.setItem(2, createTool(
                Material.PAPER,
                ToolAction.PASTE,
                "§a§lPASTE CÔNG TRÌNH",
                "§7Mở danh sách công trình đã lưu để chọn và dán."
        ));
        inventory.setItem(3, createTool(
                Material.SHEARS,
                ToolAction.CUT,
                "§6§lLƯU + CUT",
                "§7Lưu công trình theo tên rồi mới xóa vùng gốc.",
                "§7Nếu lưu thất bại, vùng gốc sẽ không bị xóa."
        ));
        inventory.setItem(4, createTool(
                Material.TNT,
                ToolAction.CLEAR_REGION,
                "§c§lXÓA VÙNG",
                "§7Dùng item để đưa vùng đã chọn về Air.",
                "§7Có thể Undo."
        ));
        inventory.setItem(5, createTool(
                Material.BRICKS,
                ToolAction.FILL_REGION,
                "§d§lFILL VÙNG / HÌNH",
                "§7Mở menu chọn hình trước khi nhập vật liệu.",
                "§7Có vùng, vuông, tròn, ellipse, cầu, trụ, tháp, nón, vòm và đảo.",
                "§7Nhập block hoặc tỷ lệ: stone 70%, dirt 20%, gravel 10%.",
                "§7Đảo cho phép chọn vật liệu mặt trên và thân/đáy riêng.",
                "§7Dùng được bằng chạm trên PE và click trên PC."
        ));
        inventory.setItem(6, createTool(
                Material.ENDER_PEARL,
                ToolAction.UNDO_REDO,
                "§e§lUNDO / REDO",
                "§7Dùng vào không khí: Undo thao tác gần nhất.",
                "§7Dùng lên block: Redo thao tác vừa Undo."
        ));
        inventory.setItem(7, createTool(
                Material.BARRIER,
                ToolAction.CANCEL_SELECTION,
                "§c§lHỦY LỰA CHỌN",
                "§7Dùng item để xóa 2 điểm, tâm hình và particle."
        ));
    }

    private ItemStack createTool(
            Material material,
            ToolAction action,
            String displayName,
            String... lore
    ) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(displayName);
            meta.setLore(List.of(lore));
            meta.setUnbreakable(true);
            meta.getPersistentDataContainer().set(
                    toolActionKey,
                    PersistentDataType.STRING,
                    action.name()
            );
            stack.setItemMeta(meta);
        }

        return stack;
    }

    private ToolAction getToolAction(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }

        String value = item.getItemMeta()
                .getPersistentDataContainer()
                .get(toolActionKey, PersistentDataType.STRING);

        if (value == null) {
            return null;
        }

        try {
            return ToolAction.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private void beginSaveStructure(Player player, boolean cutAfterSave) {
        Region region = validSelection(player);
        if (region == null) {
            return;
        }
        Clipboard captured = captureClipboard(region);
        pendingStructureSaves.put(
                player.getUniqueId(),
                new PendingStructureSave(captured, region, cutAfterSave)
        );
        pendingInputs.remove(player.getUniqueId());
        player.closeInventory();
        player.sendMessage(cutAfterSave
                ? "§eNhập tên công trình để lưu rồi xóa vùng gốc."
                : "§eNhập tên cho công trình muốn lưu.");
        player.sendMessage("§7Tên dài tối đa 40 ký tự. Tên trùng sẽ tự thêm số thứ tự.");
        player.sendMessage("§7Gõ §fcancel §7để hủy; vùng gốc sẽ được giữ nguyên.");
    }

    private void handleStructureNameInput(Player player, String input) {
        UUID playerId = player.getUniqueId();
        PendingStructureSave pending = pendingStructureSaves.get(playerId);
        if (pending == null) {
            return;
        }
        if (input.equalsIgnoreCase("cancel")
                || input.equalsIgnoreCase("huy")
                || input.equalsIgnoreCase("hủy")) {
            pendingStructureSaves.remove(playerId);
            player.sendMessage("§eĐã hủy lưu công trình. Không có block nào bị thay đổi.");
            return;
        }

        String name = input.trim().replaceAll("\\s+", " ");
        if (name.isBlank() || name.length() > 40
                || name.matches(".*[\\p{Cntrl}].*")) {
            player.sendMessage("§cTên không hợp lệ. Hãy nhập từ 1 đến 40 ký tự.");
            return;
        }

        try {
            String storedName = saveNamedStructure(playerId, name, pending.clipboard());
            pendingStructureSaves.remove(playerId);
            player.sendMessage("§aĐã lưu công trình §f" + storedName
                    + " §7(" + pending.clipboard().summary() + ").");
            if (pending.cutAfterSave()) {
                startNewOperation(
                        player,
                        "Cut công trình " + storedName,
                        buildChanges(
                                pending.sourceRegion(),
                                Material.AIR.createBlockData().getAsString()
                        )
                );
            } else {
                plugin.getSoundService().play(player, SoundCue.SUCCESS);
            }
        } catch (IOException exception) {
            plugin.getLogger().warning(
                    "Could not save named structure for " + playerId
                            + ": " + exception.getMessage()
            );
            player.sendMessage("§cKhông thể lưu công trình: "
                    + (exception.getMessage() == null
                    ? "Lỗi không xác định." : exception.getMessage()));
        }
    }

    private String saveNamedStructure(
            UUID playerId,
            String requestedName,
            Clipboard clipboard
    ) throws IOException {
        Path ownerDirectory = structureDirectory.resolve(playerId.toString());
        Files.createDirectories(ownerDirectory);
        String slug = Normalizer.normalize(requestedName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) {
            slug = "structure";
        }
        slug = slug.substring(0, Math.min(48, slug.length()));
        int suffix = 1;
        String finalName = requestedName;
        Path destination = ownerDirectory.resolve(slug + ".psb");
        while (Files.exists(destination)) {
            suffix++;
            finalName = requestedName + " (" + suffix + ")";
            destination = ownerDirectory.resolve(slug + "-" + suffix + ".psb");
        }

        Path temporary = destination.resolveSibling(destination.getFileName() + ".tmp");
        try (DataOutputStream output = new DataOutputStream(
                new BufferedOutputStream(
                        new GZIPOutputStream(Files.newOutputStream(temporary))
                )
        )) {
            output.writeInt(SCHEMATIC_MAGIC);
            output.writeUTF(finalName);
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
                    destination,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
            );
        } catch (IOException atomicMoveFailed) {
            Files.move(
                    temporary,
                    destination,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
            );
        }
        return finalName;
    }

    private NamedStructure loadNamedStructure(Path path) {
        try (DataInputStream input = new DataInputStream(
                new BufferedInputStream(
                        new GZIPInputStream(Files.newInputStream(path))
                )
        )) {
            if (input.readInt() != SCHEMATIC_MAGIC) {
                throw new IOException("Sai định dạng công trình PS-SMP.");
            }
            String name = input.readUTF();
            int width = input.readInt();
            int height = input.readInt();
            int depth = input.readInt();
            long volume = (long) width * height * depth;
            if (width < 1 || height < 1 || depth < 1
                    || width > 300 || depth > 300 || height > 64
                    || volume > MAX_SELECTION_BLOCKS) {
                throw new IOException("Kích thước công trình không hợp lệ.");
            }
            String[] blocks = new String[(int) volume];
            for (int i = 0; i < blocks.length; i++) {
                blocks[i] = input.readUTF();
                Bukkit.createBlockData(blocks[i]);
            }
            return new NamedStructure(name, new Clipboard(width, height, depth, blocks));
        } catch (IOException | IllegalArgumentException exception) {
            plugin.getLogger().warning(
                    "Could not read named structure " + path + ": "
                            + exception.getMessage()
            );
            return null;
        }
    }

    private void migrateLegacyStructure(Player player) {
        Path legacyPath = legacyClipboardPath(player.getUniqueId());
        if (!Files.isRegularFile(legacyPath)) {
            return;
        }
        Path ownerDirectory = structureDirectory.resolve(player.getUniqueId().toString());
        Path migrated = ownerDirectory.resolve("clipboard-cu.psb");
        if (Files.exists(migrated)) {
            return;
        }
        Clipboard old = loadLegacyClipboard(player.getUniqueId());
        if (old == null) {
            return;
        }
        try {
            saveNamedStructure(player.getUniqueId(), "Clipboard cũ", old);
            player.sendMessage("§aĐã nhập công trình cũ vào danh sách công trình đã lưu.");
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not migrate legacy structure data: " + exception.getMessage());
        }
    }

    private void openStructureMenu(Player player, int requestedPage) {
        migrateLegacyStructure(player);
        Path ownerDirectory = structureDirectory.resolve(player.getUniqueId().toString());
        List<Path> paths = new ArrayList<>();
        if (Files.isDirectory(ownerDirectory)) {
            try (var stream = Files.list(ownerDirectory)) {
                paths = stream
                        .filter(path -> path.getFileName().toString().endsWith(".psb"))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .toList();
            } catch (IOException exception) {
                player.sendMessage("§cKhông thể đọc danh sách công trình.");
                return;
            }
        }

        int pageSize = 36;
        int pageCount = Math.max(1, (paths.size() + pageSize - 1) / pageSize);
        int page = Math.max(0, Math.min(requestedPage, pageCount - 1));
        StructureMenuHolder holder = new StructureMenuHolder(player.getUniqueId(), page);
        Inventory inventory = Bukkit.createInventory(
                holder, 54, "§8Building §7» §aCông trình đã lưu"
        );
        holder.bind(inventory);
        ItemStack filler = createMenuItem(Material.BLACK_STAINED_GLASS_PANE, "§r");
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }
        inventory.setItem(4, createMenuItem(
                Material.BOOKSHELF,
                "§a§lCHỌN CÔNG TRÌNH ĐỂ PASTE",
                "§7Tổng số: §f" + paths.size(),
                "§7Bấm vào công trình để dán tại vị trí đang đứng."
        ));
        int start = page * pageSize;
        int end = Math.min(paths.size(), start + pageSize);
        for (int i = start; i < end; i++) {
            Path path = paths.get(i);
            NamedStructure structure = loadNamedStructure(path);
            if (structure == null) {
                continue;
            }
            int slot = 9 + (i - start);
            holder.putStructure(slot, path);
            inventory.setItem(slot, createMenuItem(
                    Material.BOOK,
                    "§a" + structure.name(),
                    "§7Kích thước: §f" + structure.clipboard().summary(),
                    "§eBấm để paste công trình."
            ));
        }
        if (paths.isEmpty()) {
            inventory.setItem(22, createMenuItem(
                    Material.BARRIER,
                    "§7Chưa có công trình nào.",
                    "§7Dùng công cụ LƯU CÔNG TRÌNH để tạo công trình."
            ));
        }
        inventory.setItem(45, createMenuItem(Material.ARROW, "§eTrang trước"));
        inventory.setItem(49, createMenuItem(Material.ARROW, "§cĐóng"));
        inventory.setItem(53, createMenuItem(Material.ARROW, "§eTrang sau"));
        player.openInventory(inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onStructureMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof StructureMenuHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId().equals(player.getUniqueId())
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == 49) {
            player.closeInventory();
        } else if (slot == 45) {
            openStructureMenu(player, holder.page() - 1);
        } else if (slot == 53) {
            openStructureMenu(player, holder.page() + 1);
        } else {
            Path selected = holder.structureAt(slot);
            if (selected != null) {
                player.closeInventory();
                pasteNamedStructure(player, selected);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onStructureMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof StructureMenuHolder) {
            event.setCancelled(true);
        }
    }

    private void pasteNamedStructure(Player player, Path path) {
        NamedStructure named = loadNamedStructure(path);
        if (named == null) {
            player.sendMessage("§cKhông thể đọc công trình đã chọn.");
            return;
        }
        Clipboard clipboard = named.clipboard();
        World world = player.getWorld();
        int baseX = player.getLocation().getBlockX();
        int baseY = player.getLocation().getBlockY();
        int baseZ = player.getLocation().getBlockZ();
        if (baseY < world.getMinHeight()
                || baseY + clipboard.height() > world.getMaxHeight()) {
            player.sendMessage("§cCông trình vượt giới hạn chiều cao thế giới.");
            return;
        }
        Region targetRegion = new Region(
                world, baseX, baseY, baseZ,
                baseX + clipboard.width() - 1,
                baseY + clipboard.height() - 1,
                baseZ + clipboard.depth() - 1
        );
        if (!isRegionInsideSpawnBuildBounds(targetRegion)) {
            player.sendMessage("§cKhông thể paste công trình vượt khỏi khu vực Spawn 300×64×300.");
            return;
        }

        List<Change> changes = new ArrayList<>(clipboard.volume());
        int index = 0;
        for (int y = 0; y < clipboard.height(); y++) {
            for (int z = 0; z < clipboard.depth(); z++) {
                for (int x = 0; x < clipboard.width(); x++) {
                    String after = clipboard.blocks()[index++];
                    Block target = world.getBlockAt(baseX + x, baseY + y, baseZ + z);
                    String before = target.getBlockData().getAsString();
                    if (!before.equals(after)) {
                        changes.add(new Change(
                                world.getUID(), baseX + x, baseY + y, baseZ + z,
                                before, after
                        ));
                    }
                }
            }
        }
        startNewOperation(player, "Paste công trình " + named.name(), changes);
    }

    private boolean isRegionInsideSpawnBuildBounds(Region region) {
        Location center = getSpawnCenter(region.world());
        if (center == null) {
            return true;
        }
        return isWithinSpawnBuildBounds(region.world(), region.minX(), region.minY(), region.minZ())
                && isWithinSpawnBuildBounds(region.world(), region.maxX(), region.maxY(), region.maxZ());
    }

    private boolean isWithinSpawnBuildBounds(World world, int x, int y, int z) {
        Location center = getSpawnCenter(world);
        if (center == null) {
            return true;
        }
        int centerX = center.getBlockX();
        int centerY = center.getBlockY();
        int centerZ = center.getBlockZ();
        return x >= centerX - 150 && x <= centerX + 149
                && z >= centerZ - 150 && z <= centerZ + 149
                && y >= centerY - 32 && y <= centerY + 31;
    }

    private Location getSpawnCenter(World world) {
        if (world == null) {
            return null;
        }
        vn.phuc.pscore.spawn.SpawnFeatureModule spawnFeature =
                plugin.getFeature(vn.phuc.pscore.spawn.SpawnFeatureModule.class);
        if (spawnFeature != null && spawnFeature.isSpawnWorld(world)) {
            AdminToolBuildingFeatureModule building =
                    plugin.getFeature(AdminToolBuildingFeatureModule.class);
            Location configured = building == null ? null
                    : building.getConfiguredSpawn(vn.phuc.pscore.cluster.ClusterId.ECO);
            return configured != null ? configured : spawnFeature.getSpawnService().getSpawnLocation();
        }
        if (clusters.isSurvivalSpawnWorld(world)) {
            AdminToolBuildingFeatureModule building =
                    plugin.getFeature(AdminToolBuildingFeatureModule.class);
            Location configured = building == null ? null
                    : building.getConfiguredSpawn(vn.phuc.pscore.cluster.ClusterId.SURVIVAL);
            return configured != null ? configured : clusters.getSpawnLocation(
                    vn.phuc.pscore.cluster.ClusterId.SURVIVAL
            );
        }
        return null;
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

        if (!isRegionInsideSpawnBuildBounds(region)) {
            player.sendMessage("§cVùng chọn vượt khu vực Spawn cho phép: 300×64×300 block tính từ tâm Spawn.");
            return null;
        }

        if (region.volume() > MAX_SELECTION_BLOCKS) {
            player.sendMessage(
                    "§cVùng quá lớn: " + region.volume()
                            + " block. Giới hạn an toàn hiện tại: "
                            + MAX_SELECTION_BLOCKS
                            + " block để giữ Undo/Redo ổn định."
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
        Map<UUID, Location> operationSpawnCenters = new HashMap<>();
        Set<UUID> nonSpawnWorlds = new HashSet<>();
        for (Change change : changes) {
            World targetWorld = Bukkit.getWorld(change.worldId());
            if (targetWorld == null || nonSpawnWorlds.contains(change.worldId())) {
                continue;
            }
            Location center = operationSpawnCenters.get(change.worldId());
            if (center == null) {
                center = getSpawnCenter(targetWorld);
                if (center == null) {
                    nonSpawnWorlds.add(change.worldId());
                    continue;
                }
                operationSpawnCenters.put(change.worldId(), center);
            }
            int centerX = center.getBlockX();
            int centerY = center.getBlockY();
            int centerZ = center.getBlockZ();
            if (change.x() < centerX - 150 || change.x() > centerX + 149
                    || change.z() < centerZ - 150 || change.z() > centerZ + 149
                    || change.y() < centerY - 32 || change.y() > centerY + 31) {
                player.sendMessage(
                        "§cThao tác bị hủy vì có block nằm ngoài khu vực Spawn 300×64×300."
                );
                return;
            }
        }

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

        trimHistoryBlockBudget(playerId, histories == undoHistory);
    }

    private void trimHistoryBlockBudget(
            UUID playerId,
            boolean undoWasTarget
    ) {
        Deque<BuildOperation> undo = undoHistory.get(playerId);
        Deque<BuildOperation> redo = redoHistory.get(playerId);

        while (historyBlockCount(undo) + historyBlockCount(redo)
                > MAX_HISTORY_BLOCKS) {
            Deque<BuildOperation> preferred = undoWasTarget ? redo : undo;
            Deque<BuildOperation> fallback = undoWasTarget ? undo : redo;

            if (preferred != null && !preferred.isEmpty()) {
                preferred.removeFirst();
            } else if (fallback != null && fallback.size() > 1) {
                fallback.removeFirst();
            } else {
                break;
            }
        }
    }

    private long historyBlockCount(Deque<BuildOperation> history) {
        if (history == null || history.isEmpty()) {
            return 0L;
        }

        long total = 0L;
        for (BuildOperation operation : history) {
            total += operation.changes().size();
        }
        return total;
    }

    private Path inventorySnapshotPath(UUID playerId) {
        return inventorySnapshotDirectory.resolve(playerId + ".yml");
    }

    private boolean containsBuildTools(Player player) {
        PlayerInventory inventory = player.getInventory();

        for (ItemStack item : inventory.getContents()) {
            if (getToolAction(item) != null) {
                return true;
            }
        }

        if (getToolAction(player.getItemOnCursor()) != null) {
            return true;
        }

        return false;
    }

    private void saveInventorySnapshot(Player player) throws IOException {
        Files.createDirectories(inventorySnapshotDirectory);

        YamlConfiguration snapshot = new YamlConfiguration();
        PlayerInventory inventory = player.getInventory();

        snapshot.set("version", 1);
        snapshot.set("held-slot", inventory.getHeldItemSlot());
        snapshot.set("game-mode", player.getGameMode().name());

        ItemStack cursor = player.getItemOnCursor();
        snapshot.set(
                "cursor",
                cursor == null || cursor.getType().isAir()
                        ? null
                        : cursor.clone()
        );

        ItemStack[] storage = inventory.getStorageContents();
        for (int index = 0; index < storage.length; index++) {
            ItemStack item = storage[index];
            snapshot.set(
                    "storage." + index,
                    item == null || item.getType().isAir() ? null : item.clone()
            );
        }

        ItemStack[] armor = inventory.getArmorContents();
        for (int index = 0; index < armor.length; index++) {
            ItemStack item = armor[index];
            snapshot.set(
                    "armor." + index,
                    item == null || item.getType().isAir() ? null : item.clone()
            );
        }

        ItemStack offhand = inventory.getItemInOffHand();
        snapshot.set(
                "offhand",
                offhand == null || offhand.getType().isAir()
                        ? null
                        : offhand.clone()
        );

        Path target = inventorySnapshotPath(player.getUniqueId());
        Path temporary = target.resolveSibling(
                target.getFileName() + ".tmp"
        );

        snapshot.save(temporary.toFile());

        try {
            Files.move(
                    temporary,
                    target,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
            );
        } catch (IOException atomicMoveFailed) {
            Files.move(
                    temporary,
                    target,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
            );
        }
    }

    private void clearPlayerInventoryForBuild(Player player) {
        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        inventory.setStorageContents(
                new ItemStack[inventory.getStorageContents().length]
        );
        inventory.setArmorContents(
                new ItemStack[inventory.getArmorContents().length]
        );
        inventory.setItemInOffHand(new ItemStack(Material.AIR));
        player.setItemOnCursor(new ItemStack(Material.AIR));
    }

    private void restoreInventorySnapshot(Player player) throws IOException {
        restoreInventorySnapshot(player, true);
    }

    private void restoreInventorySnapshot(
            Player player,
            boolean deleteSnapshot
    ) throws IOException {
        Path path = inventorySnapshotPath(player.getUniqueId());

        if (!Files.isRegularFile(path)) {
            activeBuildPlayers.remove(player.getUniqueId());
            return;
        }

        YamlConfiguration snapshot = YamlConfiguration.loadConfiguration(
                path.toFile()
        );

        if (snapshot.getInt("version", -1) != 1) {
            throw new IOException(
                    "Inventory snapshot có phiên bản không được hỗ trợ."
            );
        }

        PlayerInventory inventory = player.getInventory();
        ItemStack[] storage = new ItemStack[
                inventory.getStorageContents().length
        ];

        for (int index = 0; index < storage.length; index++) {
            storage[index] = snapshot.getItemStack("storage." + index);
        }

        ItemStack[] armor = new ItemStack[
                inventory.getArmorContents().length
        ];

        for (int index = 0; index < armor.length; index++) {
            armor[index] = snapshot.getItemStack("armor." + index);
        }

        ItemStack offhand = snapshot.getItemStack("offhand");
        ItemStack cursor = snapshot.getItemStack("cursor");
        int heldSlot = Math.max(
                0,
                Math.min(8, snapshot.getInt("held-slot", 0))
        );

        inventory.clear();
        inventory.setStorageContents(storage);
        inventory.setArmorContents(armor);
        inventory.setItemInOffHand(
                offhand == null ? new ItemStack(Material.AIR) : offhand
        );
        inventory.setHeldItemSlot(heldSlot);
        player.setItemOnCursor(
                cursor == null ? new ItemStack(Material.AIR) : cursor
        );

        String gameModeName = snapshot.getString("game-mode", "SURVIVAL");
        try {
            player.setGameMode(GameMode.valueOf(gameModeName));
        } catch (IllegalArgumentException exception) {
            throw new IOException(
                    "Game mode trong bản sao lưu không hợp lệ.",
                    exception
            );
        }

        if (deleteSnapshot) {
            Files.deleteIfExists(path);
        }
        activeBuildPlayers.remove(player.getUniqueId());
    }

    private Clipboard loadLegacyClipboard(UUID playerId) {
        Path path = legacyClipboardPath(playerId);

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

    private Path legacyClipboardPath(UUID playerId) {
        return legacyClipboardDirectory.resolve(playerId + ".psb");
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
            UUID playerId = player.getUniqueId();
            UUID worldId = player.getWorld().getUID();
            Selection selection = selections.get(playerId);

            if (selection != null
                    && selection.hasFirst()
                    && selection.worldId().equals(worldId)) {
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

            ShapeCenter shapeCenter = shapeCenters.get(playerId);
            if (shapeCenter != null && shapeCenter.worldId().equals(worldId)) {
                player.spawnParticle(
                        Particle.HAPPY_VILLAGER,
                        shapeCenter.x() + 0.5,
                        shapeCenter.y() + 0.5,
                        shapeCenter.z() + 0.5,
                        3,
                        0.12,
                        0.12,
                        0.12,
                        0.0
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

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (activeBuildPlayers.contains(player.getUniqueId())
                    || Files.isRegularFile(
                    inventorySnapshotPath(player.getUniqueId())
            )) {
                try {
                    player.closeInventory();
                    restoreInventorySnapshot(player, false);
                } catch (IOException | RuntimeException exception) {
                    plugin.getLogger().warning(
                            "Could not restore Building inventory during shutdown for "
                                    + player.getUniqueId() + ": "
                                    + exception.getMessage()
                    );
                }
            }
        }

        activeBuildPlayers.clear();
        pendingInputs.clear();
        pendingStructureSaves.clear();
        materialSearchResults.clear();
        shapeCenters.clear();
        selections.clear();
        undoHistory.clear();
        redoHistory.clear();
    }

    private enum ToolAction {
        SELECT,
        COPY,
        PASTE,
        CUT,
        CLEAR_REGION,
        FILL_REGION,
        UNDO_REDO,
        CANCEL_SELECTION
    }

    private enum PendingStage {
        SHAPE_SPEC,
        REGION_MATERIALS,
        SHAPE_MATERIALS,
        ISLAND_TOP_MATERIALS,
        ISLAND_BODY_MATERIALS
    }

    private enum FillShape {
        REGION(10, Material.BRICKS, "§e§lTOÀN BỘ VÙNG", "Toàn bộ khối hộp hai góc đã chọn."),
        SQUARE(11, Material.QUARTZ_BLOCK, "§f§lHÌNH VUÔNG", "Một lớp vuông phẳng trên mặt trên của vùng."),
        CIRCLE(12, Material.SNOW_BLOCK, "§b§lHÌNH TRÒN", "Một lớp đĩa tròn phẳng trên mặt trên."),
        ELLIPSE(13, Material.SLIME_BLOCK, "§a§lHÌNH ELIP", "Một lớp elip phẳng, rộng theo vùng đã chọn."),
        SPHERE(14, Material.ENDER_PEARL, "§d§lHÌNH CẦU", "Khối cầu 3D ở giữa vùng đã chọn."),
        CYLINDER(15, Material.DRIPSTONE_BLOCK, "§6§lHÌNH TRỤ", "Hình trụ tròn đứng, kéo dài theo chiều cao vùng."),
        PYRAMID(16, Material.GOLD_BLOCK, "§6§lHÌNH THÁP", "Đáy vuông, thu nhỏ dần lên một đỉnh."),
        CONE(17, Material.POINTED_DRIPSTONE, "§c§lHÌNH NÓN", "Đáy tròn, thu nhỏ dần lên đỉnh."),
        DOME(18, Material.AMETHYST_BLOCK, "§5§lHÌNH VÒM", "Nửa khối cầu, đáy phẳng ở dưới."),
        ISLAND(20, Material.GRASS_BLOCK, "§a§lĐẢO NỔI", "Mặt tròn phẳng và thân thu nhỏ xuống đáy nhọn.");

        private final int slot;
        private final Material icon;
        private final String displayName;
        private final String description;

        FillShape(int slot, Material icon, String displayName, String description) {
            this.slot = slot;
            this.icon = icon;
            this.displayName = displayName;
            this.description = description;
        }

        private int slot() { return slot; }
        private Material icon() { return icon; }
        private String displayName() { return displayName; }
        private String displayNamePlain() {
            return displayName.replaceAll("§.", "");
        }
        private String description() { return "§7" + description; }

        private static FillShape fromSlot(int slot) {
            for (FillShape shape : values()) {
                if (shape.slot == slot) {
                    return shape;
                }
            }
            return null;
        }
    }

    private static final class FillMenuHolder implements InventoryHolder {
        private final UUID viewerId;
        private Inventory inventory;

        private FillMenuHolder(UUID viewerId) {
            this.viewerId = viewerId;
        }

        private UUID viewerId() { return viewerId; }
        private void bind(Inventory inventory) { this.inventory = inventory; }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private record BlockPosition(int x, int y, int z) {
    }

    private enum ShapeKind {
        SQUARE("Vuông"),
        CIRCLE("Tròn");

        private final String displayName;

        ShapeKind(String displayName) {
            this.displayName = displayName;
        }

        private String displayName() {
            return displayName;
        }
    }

    private record ShapeSpec(ShapeKind kind, int radius) {
    }

    private record IslandBlock(int x, int y, int z) {
    }

    private record ShapeCenter(
            UUID worldId,
            String worldName,
            int x,
            int y,
            int z
    ) {
    }

    private record WeightedMaterial(
            Material material,
            double percentage
    ) {
    }

    private record MaterialAllocation(
            Material material,
            double fractionalRemainder
    ) {
    }

    private record PendingBuildInput(
            PendingStage stage,
            ShapeCenter center,
            ShapeSpec shapeSpec,
            List<WeightedMaterial> islandTopMaterials,
            FillShape fillShape
    ) {
        private PendingBuildInput {
            if (islandTopMaterials != null) {
                islandTopMaterials = List.copyOf(islandTopMaterials);
            }
        }

        private static PendingBuildInput regionMaterials() {
            return new PendingBuildInput(
                    PendingStage.REGION_MATERIALS,
                    null,
                    null,
                    null,
                    FillShape.REGION
            );
        }

        private static PendingBuildInput regionMaterials(FillShape shape) {
            return new PendingBuildInput(
                    PendingStage.REGION_MATERIALS,
                    null,
                    null,
                    null,
                    shape
            );
        }

        private static PendingBuildInput shapeSpec(ShapeCenter center) {
            return new PendingBuildInput(
                    PendingStage.SHAPE_SPEC,
                    center,
                    null,
                    null,
                    null
            );
        }

        private static PendingBuildInput shapeMaterials(
                ShapeCenter center,
                ShapeSpec shapeSpec
        ) {
            return new PendingBuildInput(
                    PendingStage.SHAPE_MATERIALS,
                    center,
                    shapeSpec,
                    null,
                    null
            );
        }

        private static PendingBuildInput islandTopMaterialsPrompt() {
            return new PendingBuildInput(
                    PendingStage.ISLAND_TOP_MATERIALS,
                    null,
                    null,
                    null,
                    null
            );
        }

        private static PendingBuildInput islandBodyMaterials(
                List<WeightedMaterial> topMaterials
        ) {
            return new PendingBuildInput(
                    PendingStage.ISLAND_BODY_MATERIALS,
                    null,
                    null,
                    topMaterials,
                    null
            );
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

    private record PendingStructureSave(
            Clipboard clipboard,
            Region sourceRegion,
            boolean cutAfterSave
    ) {
    }

    private record NamedStructure(String name, Clipboard clipboard) {
    }

    private static final class StructureMenuHolder implements InventoryHolder {
        private final UUID viewerId;
        private final int page;
        private final Map<Integer, Path> structures = new HashMap<>();
        private Inventory inventory;

        private StructureMenuHolder(UUID viewerId, int page) {
            this.viewerId = viewerId;
            this.page = page;
        }

        private UUID viewerId() { return viewerId; }
        private int page() { return page; }
        private void bind(Inventory inventory) { this.inventory = inventory; }
        private void putStructure(int slot, Path path) { structures.put(slot, path); }
        private Path structureAt(int slot) { return structures.get(slot); }

        @Override
        public Inventory getInventory() {
            return inventory;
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
