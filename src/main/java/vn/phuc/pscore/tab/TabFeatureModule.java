package vn.phuc.pscore.tab;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.staff.GhostStateService;
import vn.phuc.pscore.team.TeamFeatureModule;
import vn.phuc.pscore.sound.SoundCue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Paginated /tab roster sorted by configured role priority. */
public final class TabFeatureModule
        implements PSCore.FeatureModule, Listener, CommandExecutor {

    private static final int PAGE_SIZE = 45;

    private PSCore plugin;
    private ClusterFeatureModule clusters;
    private RoleDisplayService roles;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        clusters = plugin.requireFeature(ClusterFeatureModule.class);
        roles = plugin.requireFeature(RoleDisplayService.class);

        PluginCommand command = plugin.getCommand("tab");
        if (command == null) {
            throw new IllegalStateException("Command 'tab' is missing from plugin.yml.");
        }
        command.setExecutor(this);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command,
                             String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }
        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /tab");
            return true;
        }
        open(player, 0);
        return true;
    }

    private void open(Player viewer, int requestedPage) {
        ClusterId cluster = clusters.getCluster(viewer).orElse(null);
        if (cluster == null) {
            viewer.sendMessage("§cBạn cần chọn cụm trước khi xem danh sách người chơi.");
            return;
        }

        List<Player> online = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (clusters.getCluster(target).orElse(null) != cluster) {
                continue;
            }
            if (!target.getUniqueId().equals(viewer.getUniqueId())
                    && GhostStateService.isHiddenGhost(target.getUniqueId())) {
                continue;
            }
            online.add(target);
        }

        online.sort(Comparator
                .comparingInt((Player target) -> roles.getRole(target)
                        .map(RoleDefinition::priority).orElse(0)).reversed()
                .thenComparing(Player::getName, String.CASE_INSENSITIVE_ORDER));

        int pageCount = Math.max(1, (online.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, pageCount - 1));

        TabHolder holder = new TabHolder(viewer.getUniqueId(), page);
        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§8PS-Smp » Online §7(" + online.size() + ")"
        );
        holder.bind(inventory);

        int start = page * PAGE_SIZE;
        int end = Math.min(online.size(), start + PAGE_SIZE);
        for (int index = start; index < end; index++) {
            Player target = online.get(index);
            inventory.setItem(index - start, createPlayerHead(target));
        }

        inventory.setItem(45, item(Material.ARROW,
                page > 0 ? "§eTrang trước" : "§8Không có trang trước"));
        inventory.setItem(48, item(Material.BARRIER, "§cĐóng"));
        inventory.setItem(49, item(Material.PLAYER_HEAD,
                "§bOnline: §f" + online.size(),
                "§7Cụm: §f" + cluster.displayName(),
                "§7Trang: §f" + (page + 1) + "/" + pageCount,
                "§7Sắp xếp: §frank từ cao xuống thấp"));
        inventory.setItem(53, item(Material.ARROW,
                page + 1 < pageCount ? "§eTrang tiếp" : "§8Không có trang tiếp"));

        viewer.openInventory(inventory);
        plugin.getSoundService().play(viewer, SoundCue.GUI_OPEN);
    }

    private ItemStack createPlayerHead(Player target) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta raw = head.getItemMeta();
        if (raw instanceof SkullMeta meta) {
            meta.setOwningPlayer(target);
            RoleDefinition role = roles.getRole(target).orElse(null);
            String roleText = role == null
                    ? "§7Người chơi"
                    : roles.formatRole(role);
            String teamTag = TeamFeatureModule.getDisplayTag(target.getUniqueId());
            meta.setDisplayName("§f" + target.getName());
            meta.setLore(List.of(
                    "§7Rank: " + roleText,
                    teamTag.isBlank() ? "§7Chưa có Team" : "§7Team:" + teamTag,
                    "§7Trạng thái: §aĐang trực tuyến"
            ));
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack item(Material material, String name, String... lore) {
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

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof TabHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId().equals(player.getUniqueId())
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == 45 && holder.page() > 0) {
            open(player, holder.page() - 1);
        } else if (slot == 53) {
            open(player, holder.page() + 1);
        } else if (slot == 48) {
            player.closeInventory();
        }
        plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
    }

    @Override
    public void disable() {
        roles = null;
        clusters = null;
        plugin = null;
    }

    private static final class TabHolder implements InventoryHolder {
        private final UUID viewerId;
        private final int page;
        private Inventory inventory;

        private TabHolder(UUID viewerId, int page) {
            this.viewerId = viewerId;
            this.page = page;
        }

        private void bind(Inventory inventory) { this.inventory = inventory; }
        private UUID viewerId() { return viewerId; }
        private int page() { return page; }
        @Override public Inventory getInventory() { return inventory; }
    }
             }
