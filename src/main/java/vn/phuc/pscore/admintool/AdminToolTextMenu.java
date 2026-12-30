
package vn.phuc.pscore.admintool;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.text.TextFeatureModule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Owner-only GUI for creating, editing, moving and deleting manual TextDisplays. */
public final class AdminToolTextMenu implements Listener {

    private static final int PAGE_SIZE = 36;
    private static final int MAX_TEXT_LENGTH = 256;

    private final PSCore plugin;
    private final RoleDisplayService roles;
    private final TextFeatureModule texts;
    private final Consumer<Player> returnToManagement;
    private final Map<UUID, PendingInput> pendingInputs = new ConcurrentHashMap<>();

    public AdminToolTextMenu(
            PSCore plugin,
            RoleDisplayService roles,
            TextFeatureModule texts,
            Consumer<Player> returnToManagement
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = Objects.requireNonNull(roles, "roles");
        this.texts = Objects.requireNonNull(texts, "texts");
        this.returnToManagement = Objects.requireNonNull(
                returnToManagement,
                "returnToManagement"
        );
    }

    public void open(Player player, int requestedPage) {
        if (!requireOwner(player)) {
            return;
        }

        List<TextFeatureModule.ManualTextEntry> entries = texts.getManualTextEntries();
        int pageCount = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, pageCount - 1));
        TextHolder holder = new TextHolder(player.getUniqueId(), View.LIST, page, null);
        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§8AdminTool §7» §bQuản lý Text"
        );
        holder.bind(inventory);
        fill(inventory);

        inventory.setItem(4, item(
                Material.NAME_TAG,
                "§b§lQUẢN LÝ CHỮ NỔI",
                "§7Tổng số Text đã lưu: §f" + entries.size(),
                "§7Chọn một Text để sửa, di chuyển hoặc xóa."
        ));

        int start = page * PAGE_SIZE;
        int end = Math.min(entries.size(), start + PAGE_SIZE);
        for (int index = start; index < end; index++) {
            TextFeatureModule.ManualTextEntry entry = entries.get(index);
            int slot = 9 + index - start;
            holder.putTextId(slot, entry.id());
            inventory.setItem(slot, item(
                    Material.PAPER,
                    "§fText #" + entry.id(),
                    "§7Nội dung: §f" + truncate(entry.content(), 70),
                    "§7Thế giới: §f" + entry.worldName(),
                    "§7Tọa độ: §f" + coordinate(entry.x()) + ", "
                            + coordinate(entry.y()) + ", " + coordinate(entry.z()),
                    "§eNhấn để quản lý."
            ));
        }

        if (entries.isEmpty()) {
            inventory.setItem(22, item(
                    Material.BARRIER,
                    "§7Chưa có Text nào.",
                    "§7Nhấn THÊM TEXT để tạo chữ nổi đầu tiên."
            ));
        }

        inventory.setItem(45, item(Material.ARROW, "§eTrang trước"));
        inventory.setItem(47, item(
                Material.LIME_DYE,
                "§a§lTHÊM TEXT",
                "§7Tạo chữ nổi tại vị trí hiện tại của bạn.",
                "§eNhấn rồi nhập nội dung trong chat."
        ));
        inventory.setItem(49, item(Material.ARROW, "§eQuay lại quản lý"));
        inventory.setItem(53, item(Material.ARROW, "§eTrang sau"));

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openDetail(Player player, String id) {
        TextFeatureModule.ManualTextEntry entry = texts.getManualTextEntries()
                .stream()
                .filter(value -> value.id().equals(id))
                .findFirst()
                .orElse(null);
        if (entry == null) {
            player.sendMessage("§cText này không còn tồn tại.");
            open(player, 0);
            return;
        }

        TextHolder holder = new TextHolder(player.getUniqueId(), View.DETAIL, 0, id);
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8Text §7» §f#" + id
        );
        holder.bind(inventory);
        fill(inventory);
        inventory.setItem(4, item(
                Material.PAPER,
                "§f§lTEXT #" + id,
                "§7Nội dung hiện tại:",
                "§f" + truncate(entry.content(), 90),
                "§7Vị trí: §f" + entry.worldName() + " / "
                        + coordinate(entry.x()) + ", "
                        + coordinate(entry.y()) + ", " + coordinate(entry.z())
        ));
        inventory.setItem(10, item(
                Material.WRITABLE_BOOK,
                "§e§lSỬA NỘI DUNG",
                "§7Nhập nội dung mới trong chat."
        ));
        inventory.setItem(13, item(
                Material.COMPASS,
                "§b§lDI CHUYỂN TEXT",
                "§7Đưa chữ nổi đến vị trí hiện tại của bạn.",
                "§7Độ cao tự động cộng thêm 2 block."
        ));
        inventory.setItem(16, item(
                Material.BARRIER,
                "§c§lXÓA TEXT",
                "§7Xóa chữ nổi và dữ liệu đã lưu."
        ));
        inventory.setItem(22, item(Material.ARROW, "§eQuay lại danh sách Text"));
        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof TextHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId().equals(player.getUniqueId())
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        if (!requireOwner(player)) {
            player.closeInventory();
            return;
        }

        plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
        int slot = event.getRawSlot();
        if (holder.view() == View.LIST) {
            if (slot == 47) {
                beginAdd(player);
            } else if (slot == 49) {
                player.closeInventory();
                returnToManagement.accept(player);
            } else if (slot == 45) {
                open(player, holder.page() - 1);
            } else if (slot == 53) {
                open(player, holder.page() + 1);
            } else {
                String id = holder.textIdAt(slot);
                if (id != null) {
                    openDetail(player, id);
                }
            }
            return;
        }

        String id = holder.textId();
        if (id == null) {
            open(player, 0);
            return;
        }
        switch (slot) {
            case 10 -> beginEdit(player, id);
            case 13 -> {
                Location destination = player.getLocation().clone().add(0.0, 2.0, 0.0);
                if (texts.moveManualText(id, destination)) {
                    player.sendMessage("§aĐã di chuyển Text #" + id + " đến vị trí hiện tại.");
                    plugin.getSoundService().play(player, SoundCue.SUCCESS);
                } else {
                    player.sendMessage("§cKhông tìm thấy Text cần di chuyển.");
                }
                openDetail(player, id);
            }
            case 16 -> {
                if (texts.deleteManualText(id)) {
                    player.sendMessage("§aĐã xóa Text #" + id + ".");
                    plugin.getSoundService().play(player, SoundCue.SUCCESS);
                } else {
                    player.sendMessage("§cText này không còn tồn tại.");
                }
                open(player, 0);
            }
            case 22 -> open(player, 0);
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof TextHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChatInput(AsyncChatEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (!pendingInputs.containsKey(playerId)) {
            return;
        }
        String input = PlainTextComponentSerializer.plainText()
                .serialize(event.message())
                .trim();
        event.setCancelled(true);
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                handleInput(player, input);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        pendingInputs.remove(event.getPlayer().getUniqueId());
    }

    private void beginAdd(Player player) {
        Location location = player.getLocation().clone().add(0.0, 2.0, 0.0);
        pendingInputs.put(player.getUniqueId(), new PendingInput(
                InputAction.CREATE,
                null,
                location
        ));
        player.closeInventory();
        player.sendMessage("§eNhập nội dung Text mới trong chat (tối đa "
                + MAX_TEXT_LENGTH + " ký tự).");
        player.sendMessage("§7Gõ §fcancel §7để hủy.");
    }

    private void beginEdit(Player player, String id) {
        pendingInputs.put(player.getUniqueId(), new PendingInput(
                InputAction.EDIT,
                id,
                null
        ));
        player.closeInventory();
        player.sendMessage("§eNhập nội dung mới cho Text #" + id + " trong chat.");
        player.sendMessage("§7Gõ §fcancel §7để hủy.");
    }

    private void handleInput(Player player, String input) {
        UUID playerId = player.getUniqueId();
        PendingInput pending = pendingInputs.get(playerId);
        if (pending == null) {
            return;
        }
        if (input.equalsIgnoreCase("cancel")
                || input.equalsIgnoreCase("huy")
                || input.equalsIgnoreCase("hủy")) {
            pendingInputs.remove(playerId);
            player.sendMessage("§eĐã hủy thao tác Text.");
            open(player, 0);
            return;
        }
        if (input.isBlank() || input.length() > MAX_TEXT_LENGTH) {
            player.sendMessage("§cNội dung phải từ 1 đến " + MAX_TEXT_LENGTH + " ký tự. Hãy nhập lại hoặc cancel.");
            return;
        }

        try {
            if (pending.action() == InputAction.CREATE) {
                String id = texts.createManualText(pending.location(), input);
                player.sendMessage("§aĐã tạo Text #" + id + ".");
            } else if (!texts.updateManualText(pending.textId(), input)) {
                player.sendMessage("§cText cần sửa không còn tồn tại.");
            } else {
                player.sendMessage("§aĐã cập nhật Text #" + pending.textId() + ".");
            }
            pendingInputs.remove(playerId);
            plugin.getSoundService().play(player, SoundCue.SUCCESS);
            open(player, 0);
        } catch (RuntimeException exception) {
            player.sendMessage("§cKhông thể lưu Text: " + safeMessage(exception));
            pendingInputs.remove(playerId);
            open(player, 0);
        }
    }

    private boolean requireOwner(Player player) {
        if (roles.isOwner(player)) {
            return true;
        }
        player.sendMessage("§cChỉ Owner mới được quản lý Text trong AdminTool.");
        return false;
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, "§r");
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }
    }

    private ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(List.of(lore));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private String truncate(String value, int length) {
        if (value == null) {
            return "";
        }
        return value.length() <= length ? value : value.substring(0, length - 1) + "…";
    }

    private String coordinate(double value) {
        return String.format(java.util.Locale.US, "%.1f", value);
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "Lỗi không xác định."
                : message;
    }

    private enum View {
        LIST,
        DETAIL
    }

    private enum InputAction {
        CREATE,
        EDIT
    }

    private record PendingInput(InputAction action, String textId, Location location) {
    }

    private static final class TextHolder implements InventoryHolder {
        private final UUID viewerId;
        private final View view;
        private final int page;
        private final String textId;
        private final Map<Integer, String> textIds = new HashMap<>();
        private Inventory inventory;

        private TextHolder(UUID viewerId, View view, int page, String textId) {
            this.viewerId = viewerId;
            this.view = view;
            this.page = page;
            this.textId = textId;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private void putTextId(int slot, String id) {
            textIds.put(slot, id);
        }

        private String textIdAt(int slot) {
            return textIds.get(slot);
        }

        private UUID viewerId() { return viewerId; }
        private View view() { return view; }
        private int page() { return page; }
        private String textId() { return textId; }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
