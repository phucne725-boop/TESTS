
package vn.phuc.pscore.quest;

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

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/** Player-facing Survival daily quest NPC menu. */
public final class DailyQuestMenuController implements Listener {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final DailyQuestService quests;

    public DailyQuestMenuController(DailyQuestService quests) {
        this.quests = quests;
    }

    public void open(Player player) {
        DailyQuestAssignment assignment =
                quests.getToday(player).orElse(null);

        if (assignment == null) {
            player.sendMessage(
                    "§cKhông thể tải nhiệm vụ Survival của bạn."
            );
            return;
        }

        DailyQuestDefinition definition =
                DailyQuestDefinition.fromKey(assignment.questKey())
                        .orElse(null);

        if (definition == null) {
            player.sendMessage(
                    "§cDữ liệu nhiệm vụ không hợp lệ. Hãy báo Owner."
            );
            return;
        }

        QuestMenuHolder holder =
                new QuestMenuHolder(player.getUniqueId());

        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8Survival §7» §6Nhiệm Vụ"
        );
        holder.bind(inventory);

        ItemStack filler = item(
                Material.GRAY_STAINED_GLASS_PANE,
                "§r"
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }

        Material questIcon =
                assignment.status() == DailyQuestAssignment.Status.COMPLETED
                        ? Material.LIME_DYE
                        : Material.WRITABLE_BOOK;

        String status = switch (assignment.status()) {
            case ACTIVE -> "§eĐang thực hiện";
            case COMPLETED -> "§aĐã hoàn thành – chờ nhận thưởng";
            case CLAIMED -> "§7Đã nhận thưởng hôm nay";
        };

        inventory.setItem(13, item(
                questIcon,
                "§6§l" + definition.displayName(),
                "§7Ngày: §f"
                        + assignment.questDate().format(DATE_FORMAT),
                "§7" + definition.description(),
                " ",
                "§eTiến độ: §f"
                        + assignment.progress() + "/" + definition.goal(),
                progressBar(
                        assignment.progress(),
                        definition.goal()
                ),
                " ",
                status
        ));

        int pending = quests.pendingRewardCount(
                player.getUniqueId()
        );

        if (pending > 0) {
            inventory.setItem(22, item(
                    Material.CHEST,
                    "§a§lNHẬN THƯỞNG",
                    "§7Bạn có §e" + pending
                            + " §7nhiệm vụ chờ nhận thưởng.",
                    "§eNhấn để nhận phần thưởng cũ nhất.",
                    "§7Cần có chỗ trống trong túi đồ."
            ));
        } else {
            inventory.setItem(22, item(
                    Material.BARRIER,
                    "§7CHƯA CÓ THƯỞNG ĐANG CHỜ",
                    "§7Hoàn thành nhiệm vụ để mở khóa phần thưởng."
            ));
        }

        inventory.setItem(18, item(
                Material.CLOCK,
                "§bNhiệm vụ ngẫu nhiên riêng",
                "§7Mỗi người chơi có nhiệm vụ khác nhau.",
                "§7Nhiệm vụ mới được cấp lúc 00:00 giờ Việt Nam.",
                "§7Nhiệm vụ đã hoàn thành vẫn giữ thưởng chờ nhận."
        ));

        inventory.setItem(
                26,
                item(Material.BARRIER, "§cĐóng")
        );

        player.openInventory(inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof QuestMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId.equals(player.getUniqueId())
                || event.getClickedInventory()
                        != event.getView().getTopInventory()) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot == 26) {
            player.closeInventory();
            return;
        }

        if (slot == 22) {
            quests.claimNext(player);
            open(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof QuestMenuHolder) {
            event.setCancelled(true);
        }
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

    private String progressBar(int progress, int goal) {
        int filled = Math.max(
                0,
                Math.min(
                        10,
                        (int) Math.floor(progress * 10.0 / goal)
                )
        );

        return "§a" + "■".repeat(filled)
                + "§7" + "■".repeat(10 - filled);
    }

    private static final class QuestMenuHolder
            implements InventoryHolder {

        private final UUID viewerId;
        private Inventory inventory;

        private QuestMenuHolder(UUID viewerId) {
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
}
