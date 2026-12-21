
package vn.phuc.pscore.admintool;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.npc.NpcManagementFeatureModule;
import vn.phuc.pscore.npc.NpcType;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** Owner-only NPC management menus opened from AdminTool's More section. */
public final class AdminToolMoreMenu implements Listener {

    private final PSCore plugin;
    private final RoleDisplayService roles;
    private final NpcManagementFeatureModule npcs;
    private final Consumer<Player> returnToAdminTool;

    public AdminToolMoreMenu(
            PSCore plugin,
            RoleDisplayService roles,
            NpcManagementFeatureModule npcs,
            Consumer<Player> returnToAdminTool
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = Objects.requireNonNull(roles, "roles");
        this.npcs = Objects.requireNonNull(npcs, "npcs");
        this.returnToAdminTool = Objects.requireNonNull(
                returnToAdminTool,
                "returnToAdminTool"
        );
    }

    public void open(Player player) {
        if (!requireOwner(player)) {
            return;
        }

        MoreHolder holder = new MoreHolder(
                player.getUniqueId(),
                View.MAIN,
                null,
                0
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8PS-SMP §7» §6More"
        );
        holder.bind(inventory);
        fill(inventory);

        inventory.setItem(4, item(
                Material.COMPASS,
                "§6§lQUẢN LÝ NPC",
                "§7Thêm hoặc xóa NPC của từng cụm.",
                "§7Vị trí NPC được lưu sau khi restart."
        ));
        inventory.setItem(10, item(
                Material.LIME_DYE,
                "§a§lTHÊM NPC ECO",
                "§7Chọn NPC Tool, AH hoặc Order Eco."
        ));
        inventory.setItem(12, item(
                Material.RED_DYE,
                "§c§lXÓA NPC ECO",
                "§7Chọn NPC Eco muốn xóa."
        ));
        inventory.setItem(14, item(
                Material.LIME_DYE,
                "§a§lTHÊM NPC SURVIVAL",
                "§7Chọn NPC Tool, Kit hoặc Nhiệm Vụ."
        ));
        inventory.setItem(16, item(
                Material.RED_DYE,
                "§c§lXÓA NPC SURVIVAL",
                "§7Chọn NPC Survival muốn xóa."
        ));
        inventory.setItem(
                22,
                item(Material.ARROW, "§eQuay lại AdminTool")
        );

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openAddMenu(Player player, ClusterId cluster) {
        MoreHolder holder = new MoreHolder(
                player.getUniqueId(),
                View.ADD,
                cluster,
                0
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8More §7» §aThêm NPC " + cluster.displayName()
        );
        holder.bind(inventory);
        fill(inventory);

        inventory.setItem(4, item(
                Material.NAME_TAG,
                "§e§lCHỌN LOẠI NPC",
                "§7NPC được đặt ngay tại vị trí hiện tại.",
                "§7Bạn phải đứng trong đúng cụm cần đặt NPC."
        ));

        int[] slots = {10, 13, 16};
        List<NpcType> types = NpcType.forCluster(cluster);

        for (int index = 0; index < types.size(); index++) {
            NpcType type = types.get(index);
            inventory.setItem(
                    slots[index],
                    item(
                            type.icon(),
                            "§a" + type.displayName(),
                            "§7Cụm: §f" + cluster.displayName(),
                            "§eNhấn để đặt NPC tại vị trí hiện tại."
                    )
            );
        }

        inventory.setItem(
                22,
                item(Material.ARROW, "§eQuay lại More")
        );
        player.openInventory(inventory);
    }

    private void openRemoveMenu(
            Player player,
            ClusterId cluster,
            int requestedPage
    ) {
        List<NpcManagementFeatureModule.NpcEntry> records =
                npcs.getNpcs(cluster);

        int pageSize = 36;
        int pageCount = Math.max(
                1,
                (records.size() + pageSize - 1) / pageSize
        );
        int page = Math.max(
                0,
                Math.min(requestedPage, pageCount - 1)
        );

        MoreHolder holder = new MoreHolder(
                player.getUniqueId(),
                View.REMOVE,
                cluster,
                page
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§8More §7» §cXóa NPC " + cluster.displayName()
        );
        holder.bind(inventory);
        fill(inventory);

        inventory.setItem(4, item(
                Material.BARRIER,
                "§c§lCHỌN NPC MUỐN XÓA",
                "§7Tổng số NPC đã lưu: §f" + records.size(),
                "§7Nhấn vào NPC cụ thể để xóa."
        ));

        int start = page * pageSize;
        int end = Math.min(records.size(), start + pageSize);

        for (int index = start; index < end; index++) {
            NpcManagementFeatureModule.NpcEntry entry =
                    records.get(index);
            int slot = index - start + 9;

            holder.putNpcId(slot, entry.id());
            inventory.setItem(
                    slot,
                    item(
                            entry.type().icon(),
                            "§c" + entry.type().displayName(),
                            "§7Thế giới: §f" + entry.worldName(),
                            "§7Vị trí: §f" + coordinate(entry.x())
                                    + ", " + coordinate(entry.y())
                                    + ", " + coordinate(entry.z()),
                            "§eNhấn để xóa NPC này."
                    )
            );
        }

        if (records.isEmpty()) {
            inventory.setItem(
                    22,
                    item(
                            Material.BARRIER,
                            "§7Chưa có NPC nào trong cụm này."
                    )
            );
        }

        inventory.setItem(
                45,
                item(Material.ARROW, "§eTrang trước")
        );
        inventory.setItem(
                49,
                item(Material.ARROW, "§eQuay lại More")
        );
        inventory.setItem(
                53,
                item(Material.ARROW, "§eTrang sau")
        );

        player.openInventory(inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof MoreHolder holder)) {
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

        plugin.getSoundService().play(
                player,
                SoundCue.GUI_CLICK
        );
        handleClick(player, holder, event.getRawSlot());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof MoreHolder) {
            event.setCancelled(true);
        }
    }

    private void handleClick(
            Player player,
            MoreHolder holder,
            int slot
    ) {
        switch (holder.view()) {
            case MAIN -> {
                switch (slot) {
                    case 10 -> openAddMenu(player, ClusterId.ECO);
                    case 12 -> openRemoveMenu(player, ClusterId.ECO, 0);
                    case 14 -> openAddMenu(player, ClusterId.SURVIVAL);
                    case 16 -> openRemoveMenu(
                            player,
                            ClusterId.SURVIVAL,
                            0
                    );
                    case 22 -> returnToAdminTool.accept(player);
                    default -> {
                    }
                }
            }

            case ADD -> {
                if (slot == 22) {
                    open(player);
                    return;
                }

                if (holder.cluster() == null) {
                    return;
                }

                int[] slots = {10, 13, 16};
                List<NpcType> types =
                        NpcType.forCluster(holder.cluster());

                for (int index = 0; index < types.size(); index++) {
                    if (slots[index] == slot) {
                        if (npcs.addNpc(player, types.get(index))) {
                            plugin.getSoundService().play(
                                    player,
                                    SoundCue.SUCCESS
                            );
                            open(player);
                        }
                        return;
                    }
                }
            }

            case REMOVE -> {
                if (slot == 49) {
                    open(player);
                    return;
                }

                if (slot == 45) {
                    openRemoveMenu(
                            player,
                            holder.cluster(),
                            holder.page() - 1
                    );
                    return;
                }

                if (slot == 53) {
                    openRemoveMenu(
                            player,
                            holder.cluster(),
                            holder.page() + 1
                    );
                    return;
                }

                String npcId = holder.npcIdAt(slot);
                if (npcId == null) {
                    return;
                }

                try {
                    if (npcs.removeNpc(npcId)) {
                        player.sendMessage(
                                "§aĐã xóa NPC được chọn."
                        );
                        plugin.getSoundService().play(
                                player,
                                SoundCue.SUCCESS
                        );
                    } else {
                        player.sendMessage(
                                "§eNPC này không còn trong danh sách."
                        );
                    }
                } catch (RuntimeException exception) {
                    player.sendMessage(
                            "§cKhông thể xóa NPC: "
                                    + safeMessage(exception)
                    );
                }

                openRemoveMenu(
                        player,
                        holder.cluster(),
                        holder.page()
                );
            }
        }
    }

    private boolean requireOwner(Player player) {
        if (roles.isOwner(player)) {
            return true;
        }

        player.sendMessage(
                "§cChỉ Owner mới được quản lý NPC trong AdminTool."
        );
        return false;
    }

    private String coordinate(double value) {
        return String.format(Locale.US, "%.1f", value);
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "Lỗi không xác định."
                : message;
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

    private enum View {
        MAIN,
        ADD,
        REMOVE
    }

    private static final class MoreHolder
            implements InventoryHolder {

        private final UUID viewerId;
        private final View view;
        private final ClusterId cluster;
        private final int page;
        private final Map<Integer, String> npcIds =
                new HashMap<>();

        private Inventory inventory;

        private MoreHolder(
                UUID viewerId,
                View view,
                ClusterId cluster,
                int page
        ) {
            this.viewerId = viewerId;
            this.view = view;
            this.cluster = cluster;
            this.page = page;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private void putNpcId(int slot, String id) {
            npcIds.put(slot, id);
        }

        private String npcIdAt(int slot) {
            return npcIds.get(slot);
        }

        private UUID viewerId() {
            return viewerId;
        }

        private View view() {
            return view;
        }

        private ClusterId cluster() {
            return cluster;
        }

        private int page() {
            return page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
