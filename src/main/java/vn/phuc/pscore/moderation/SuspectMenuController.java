package vn.phuc.pscore.moderation;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Staff GUI for reviewing, teleporting to and dismissing suspects. */
public final class SuspectMenuController implements Listener {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")
                    .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final PSCore plugin;
    private final SuspectService service;
    private final RoleDisplayService roles;

    public SuspectMenuController(
            PSCore plugin,
            SuspectService service,
            RoleDisplayService roles
    ) {
        this.plugin = plugin;
        this.service = service;
        this.roles = roles;
    }

    private boolean ensureAccess(Player viewer) {
        if (roles.canReviewSuspects(viewer)) {
            return true;
        }

        viewer.closeInventory();
        viewer.sendMessage(
                "§cStaff Mode đang tắt hoặc bạn không có quyền xem bảng Sus."
        );
        return false;
    }

    public void openList(Player viewer, int page) {
        if (!ensureAccess(viewer)) {
            return;
        }

        List<SuspectEntry> entries = service.getSuspects();

        int maxPage = Math.max(0, (entries.size() - 1) / 45);
        int safePage = Math.min(Math.max(0, page), maxPage);

        SuspectMenuHolder holder = new SuspectMenuHolder(
                viewer.getUniqueId(),
                SuspectMenuHolder.Screen.LIST,
                safePage
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§8PS-Smp §7» §cSus (" + entries.size() + ")"
        );

        holder.bind(inventory);

        int start = safePage * 45;
        int end = Math.min(entries.size(), start + 45);

        for (int index = start; index < end; index++) {
            SuspectEntry entry = entries.get(index);
            int slot = index - start;

            inventory.setItem(slot, suspectHead(entry));
            holder.action(slot, SuspectMenuHolder.Action.OPEN);
            holder.suspect(slot, entry.playerId());
        }

        if (entries.isEmpty()) {
            inventory.setItem(
                    22,
                    item(
                            Material.PAPER,
                            "§aKhông có người chơi đáng ngờ",
                            "§7Chưa ghi nhận dấu hiệu vượt ngưỡng phát hiện."
                    )
            );
        }

        inventory.setItem(
                45,
                item(Material.OAK_DOOR, "§cĐóng", "")
        );
        holder.action(45, SuspectMenuHolder.Action.CLOSE);

        inventory.setItem(
                48,
                item(Material.ARROW, "§eTrang trước", "")
        );
        holder.action(48, SuspectMenuHolder.Action.PREVIOUS);

        inventory.setItem(
                49,
                item(
                        Material.COMPASS,
                        "§bTải lại danh sách",
                        "§7Cập nhật danh sách hiện tại"
                )
        );
        holder.action(49, SuspectMenuHolder.Action.REFRESH);

        inventory.setItem(
                50,
                item(Material.ARROW, "§eTrang sau", "")
        );
        holder.action(50, SuspectMenuHolder.Action.NEXT);

        viewer.openInventory(inventory);
    }

    public void openDetail(Player viewer, UUID suspectId) {
        if (!ensureAccess(viewer)) {
            return;
        }

        SuspectEntry entry = service.find(suspectId);

        if (entry == null) {
            viewer.sendMessage(
                    "§eNgười chơi này không còn trong bảng Sus."
            );
            openList(viewer, 0);
            return;
        }

        SuspectMenuHolder holder = new SuspectMenuHolder(
                viewer.getUniqueId(),
                SuspectMenuHolder.Screen.DETAIL,
                0
        );

        holder.targetId(suspectId);

        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8Sus §7» §c" + entry.playerName()
        );

        holder.bind(inventory);

        inventory.setItem(13, suspectHead(entry));

        inventory.setItem(
                11,
                item(
                        Material.COMPASS,
                        "§bDịch chuyển đến",
                        "§7Dịch chuyển tức thì đến người chơi này"
                )
        );
        holder.action(11, SuspectMenuHolder.Action.TELEPORT);

        inventory.setItem(
                15,
                item(
                        Material.EMERALD,
                        "§aXóa nghi ngờ",
                        "§7Ẩn khỏi bảng Sus trong 10 phút"
                )
        );
        holder.action(15, SuspectMenuHolder.Action.DISMISS);

        inventory.setItem(
                18,
                item(Material.ARROW, "§eQuay lại", "")
        );
        holder.action(18, SuspectMenuHolder.Action.BACK);

        inventory.setItem(
                26,
                item(Material.OAK_DOOR, "§cĐóng", "")
        );
        holder.action(26, SuspectMenuHolder.Action.CLOSE);

        viewer.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SuspectMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player viewer)
                || !holder.viewerId().equals(viewer.getUniqueId())
                || event.getClickedInventory()
                != event.getView().getTopInventory()) {
            return;
        }

        if (!ensureAccess(viewer)) {
            return;
        }

        int slot = event.getRawSlot();
        SuspectMenuHolder.Action action = holder.action(slot);

        if (action == null) {
            if (holder.screen() == SuspectMenuHolder.Screen.LIST) {
                UUID id = holder.suspect(slot);

                if (id != null) {
                    openDetail(viewer, id);
                }
            }
            return;
        }

        switch (action) {
            case OPEN -> {
                UUID id = holder.suspect(slot);

                if (id != null) {
                    openDetail(viewer, id);
                }
            }

            case PREVIOUS ->
                    openList(viewer, Math.max(0, holder.page() - 1));

            case NEXT -> openList(viewer, holder.page() + 1);

            case REFRESH -> openList(viewer, holder.page());

            case BACK -> openList(viewer, 0);

            case TELEPORT -> teleport(viewer, holder.targetId());

            case DISMISS -> dismiss(viewer, holder.targetId());

            case CLOSE -> viewer.closeInventory();
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof SuspectMenuHolder) {
            event.setCancelled(true);
        }
    }

    private void teleport(Player viewer, UUID targetId) {
        Player target = targetId == null
                ? null
                : Bukkit.getPlayer(targetId);

        if (target == null || !target.isOnline()) {
            viewer.sendMessage("§cNgười chơi này đã offline.");
            openList(viewer, 0);
            return;
        }

        boolean success = viewer.teleport(target.getLocation());

        if (success) {
            viewer.sendMessage(
                    "§aĐã dịch chuyển đến §f"
                            + target.getName() + "§a."
            );
        } else {
            viewer.sendMessage(
                    "§cKhông thể dịch chuyển đến người chơi này."
            );
        }

        viewer.closeInventory();
    }

    private void dismiss(Player viewer, UUID targetId) {
        if (targetId == null || !service.dismiss(targetId)) {
            viewer.sendMessage(
                    "§eNghi ngờ này đã được xử lý hoặc không còn tồn tại."
            );
        } else {
            viewer.sendMessage(
                    "§aĐã xóa nghi ngờ. Nếu dấu hiệu bất thường xuất hiện lại "
                            + "sau 10 phút, người chơi sẽ được đưa trở lại bảng Sus."
            );
        }

        openList(viewer, 0);
    }

    private ItemStack suspectHead(SuspectEntry entry) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);

        if (stack.getItemMeta() instanceof SkullMeta meta) {
            OfflinePlayer owner =
                    Bukkit.getOfflinePlayer(entry.playerId());

            meta.setOwningPlayer(owner);
            meta.setDisplayName(
                    "§c" + entry.playerName()
                            + " §8[" + entry.score() + "]"
            );

            List<String> lore = new ArrayList<>();
            lore.add("§7Thế giới: §f" + entry.worldName());
            lore.add("§7Dấu hiệu: §e" + entry.reasonSummary());
            lore.add("§7Điểm nghi vấn: §c" + entry.score());
            lore.add(
                    "§7Lần đầu: §f"
                            + TIME.format(
                                    Instant.ofEpochMilli(
                                            entry.firstDetectedAt()
                                    )
                            )
            );
            lore.add(
                    "§7Gần nhất: §f"
                            + TIME.format(
                                    Instant.ofEpochMilli(
                                            entry.lastDetectedAt()
                                    )
                            )
            );

            for (Map.Entry<String, String> evidence
                    : entry.reasons().entrySet()) {
                lore.add("§8• §e" + evidence.getKey());

                if (!evidence.getValue().isBlank()) {
                    lore.add("§7  " + evidence.getValue());
                }
            }

            lore.add("§aNhấn để xem thao tác");

            meta.setLore(lore);
            stack.setItemMeta(meta);
        }

        return stack;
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
                           }
