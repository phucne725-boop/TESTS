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
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.staff.GhostStateService;
import vn.phuc.pscore.staff.StaffModeAccess;
import vn.phuc.pscore.team.TeamFeatureModule;
import vn.phuc.pscore.sound.SoundCue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** /tab list for both clusters, plus staff-command visibility and cluster-picker counts. */
public final class TabFeatureModule
        implements PSCore.FeatureModule, Listener, CommandExecutor {

    private static final int PAGE_SIZE = 45;
    private static final String CLUSTER_SELECTION_TITLE = "Chọn cụm máy chủ";

    private static final Set<String> ADMIN_COMMANDS = Set.of(
            "staffrole", "staffunrole", "tp", "tphere", "stafftp", "stafftphere",
            "ghost", "unghosts", "staffon", "staffoff", "damage", "ban", "unban",
            "sus", "invsee", "resetacc", "unlockspawn", "lockspawn", "info",
            "text", "pschat", "admintool"
    );

    private PSCore plugin;
    private ClusterFeatureModule clusters;
    private RoleDisplayService roles;
    private BukkitTask selectionRefreshTask;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        clusters = plugin.requireFeature(ClusterFeatureModule.class);
        roles = plugin.requireFeature(RoleDisplayService.class);

        PluginCommand command = plugin.getCommand("tab");
        if (command == null) {
            throw new IllegalStateException(
                    "Command 'tab' is missing from plugin.yml."
            );
        }
        command.setExecutor(this);
        command.setTabCompleter((sender, ignored, alias, args) -> List.of());
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // The picker can remain open while other players join or leave. Refresh its counts once per second.
        selectionRefreshTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::refreshOpenClusterPickers,
                1L,
                20L
        );
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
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
            viewer.sendMessage(
                    "§cBạn cần chọn cụm trước khi xem danh sách người chơi."
            );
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
                "§8PS-Smp » " + cluster.displayName()
                        + " §7Online (" + online.size() + ")"
        );
        holder.bind(inventory);

        int start = page * PAGE_SIZE;
        int end = Math.min(online.size(), start + PAGE_SIZE);
        for (int index = start; index < end; index++) {
            inventory.setItem(index - start, createPlayerHead(online.get(index)));
        }

        inventory.setItem(45, item(
                Material.ARROW,
                page > 0 ? "§eTrang trước" : "§8Không có trang trước"
        ));
        inventory.setItem(48, item(Material.BARRIER, "§cĐóng"));
        inventory.setItem(49, item(
                Material.PLAYER_HEAD,
                "§bOnline: §f" + online.size(),
                "§7Cụm: §f" + cluster.displayName(),
                "§7Trang: §f" + (page + 1) + "/" + pageCount,
                "§7Sắp xếp: §frank từ cao xuống thấp"
        ));
        inventory.setItem(53, item(
                Material.ARROW,
                page + 1 < pageCount ? "§eTrang tiếp" : "§8Không có trang tiếp"
        ));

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
            String teamTag = TeamFeatureModule.getDisplayTag(
                    target.getUniqueId()
            );
            meta.setDisplayName("§f" + target.getName());
            meta.setLore(List.of(
                    "§7Rank: " + roleText,
                    teamTag.isBlank() ? "§7Chưa có Team" : "§7Team: " + teamTag,
                    "§7Trạng thái: §aĐang trực tuyến"
            ));
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore.length > 0) {
                meta.setLore(List.of(lore));
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getView().getTitle().contains(CLUSTER_SELECTION_TITLE)
                && event.getPlayer() instanceof Player player) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()
                        && player.getOpenInventory().getTitle()
                                .contains(CLUSTER_SELECTION_TITLE)) {
                    updateClusterPicker(
                            player.getOpenInventory().getTopInventory()
                    );
                }
            });
        }
    }

    private void refreshOpenClusterPickers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTitle()
                    .contains(CLUSTER_SELECTION_TITLE)) {
                updateClusterPicker(
                        player.getOpenInventory().getTopInventory()
                );
            }
        }
    }

    private void updateClusterPicker(Inventory inventory) {
        updateClusterItem(
                inventory,
                11,
                ClusterId.ECO,
                Material.GOLD_INGOT,
                "§6§lPS-ECO",
                "§7Cụm kinh tế PS-SMP.",
                "§7Túi đồ, nhà, Ender Chest và vị trí riêng."
        );
        updateClusterItem(
                inventory,
                15,
                ClusterId.SURVIVAL,
                Material.GRASS_BLOCK,
                "§a§lPS-SURVIVAL",
                "§7Cụm sinh tồn độc lập.",
                "§7Không dùng chung vật phẩm với Eco.",
                "§7Có Overworld, Nether và The End riêng."
        );
    }

    private void updateClusterItem(
            Inventory inventory,
            int slot,
            ClusterId cluster,
            Material fallbackMaterial,
            String name,
            String... description
    ) {
        ItemStack current = inventory.getItem(slot);
        ItemStack updated = current == null || current.getType().isAir()
                ? new ItemStack(fallbackMaterial)
                : current.clone();
        ItemMeta meta = updated.getItemMeta();
        if (meta == null) {
            return;
        }
        int count = countOnline(cluster);
        meta.setDisplayName(name + " §8• §fOnline: §a" + count);
        List<String> lore = new ArrayList<>(List.of(description));
        lore.add("");
        lore.add("§aĐang có §f" + count + " §angười chơi trực tuyến trong cụm.");
        lore.add("§eNhấn để vào " + cluster.serverName() + ".");
        meta.setLore(lore);
        updated.setItemMeta(meta);
        inventory.setItem(slot, updated);
    }

    private int countOnline(ClusterId cluster) {
        int count = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (clusters.getCluster(player).orElse(null) == cluster) {
                count++;
            }
        }
        return count;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof TabHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId().equals(player.getUniqueId())
                || event.getClickedInventory()
                        != event.getView().getTopInventory()) {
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

    /** Hides privileged command suggestions for players who cannot execute the command. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommandSend(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();
        // The Survival allowlist intentionally hides staff commands. Re-expose
        // /sus only to staff who pass its real permission/Staff Mode check.
        if (clusters.getCluster(player).orElse(null) == ClusterId.SURVIVAL
                && roles.canReviewSuspects(player)) {
            event.getCommands().add("sus");
        }
        event.getCommands().removeIf(command -> {
            String label = normalizeCommand(command);
            return ADMIN_COMMANDS.contains(label)
                    && !canUseAdminCommand(player, label);
        });
    }

    /** Also blocks manually typed privileged commands; hiding tab suggestions alone is not security. */
    @EventHandler(
            priority = EventPriority.LOWEST,
            ignoreCancelled = true
    )
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        String message = event.getMessage();
        if (message == null || !message.startsWith("/")) {
            return;
        }
        String[] parts = message.substring(1).trim().split("\\s+");
        if (parts.length == 0 || parts[0].isBlank()) {
            return;
        }
        String label = normalizeCommand(parts[0]);

        // ClusterFeatureModule's Survival command whitelist excludes staff tools.
        // Allow only authorized /sus users through; execute the registered command
        // directly after cancelling preprocessing so the whitelist cannot block it.
        if (label.equals("sus")
                && clusters.getCluster(player).orElse(null) == ClusterId.SURVIVAL) {
            event.setCancelled(true);
            if (!roles.canReviewSuspects(player)) {
                player.sendMessage(
                        "§cBạn không có quyền sử dụng /sus hoặc Staff Mode đang tắt."
                );
                plugin.getSoundService().play(player, SoundCue.FAILURE);
                return;
            }
            PluginCommand suspectCommand = plugin.getCommand("sus");
            if (suspectCommand == null) {
                player.sendMessage("§cLệnh /sus hiện chưa sẵn sàng.");
                return;
            }
            String[] args = parts.length <= 1
                    ? new String[0]
                    : java.util.Arrays.copyOfRange(parts, 1, parts.length);
            suspectCommand.execute(player, "sus", args);
            return;
        }

        if (ADMIN_COMMANDS.contains(label)
                && !canUseAdminCommand(player, label)) {
            event.setCancelled(true);
            player.sendMessage(
                    "§cBạn không có quyền sử dụng lệnh quản trị này."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
        }
    }

    private boolean canUseAdminCommand(Player player, String command) {
        return switch (command) {
            case "staffrole", "staffunrole" -> roles.canManageRoles(player);
            case "tp", "tphere" -> roles.isAdmin(player);
            case "stafftp", "stafftphere" -> roles.canUseStaffTeleport(player);
            case "staffon", "staffoff", "unlockspawn", "lockspawn", "info",
                    "text", "pschat", "admintool" -> roles.isOwner(player);
            case "ghost" -> canUseGhost(player);
            case "unghosts" ->
                    GhostStateService.isHiddenGhost(player.getUniqueId())
                            || canUseGhost(player);
            case "damage" -> roles.canUseDamage(player);
            case "ban", "unban" -> roles.canBan(player);
            case "sus" -> roles.canReviewSuspects(player);
            case "invsee" -> roles.isAdmin(player)
                    || player.hasPermission("pscore.staff.invsee");
            case "resetacc" -> roles.isAdmin(player)
                    || player.hasPermission("pscore.staff.reset-account");
            default -> false;
        };
    }

    private boolean canUseGhost(Player player) {
        if (roles.isOwner(player)) {
            return true;
        }
        boolean privilegedRole = roles.isAdmin(player)
                || roles.getRole(player)
                .map(role -> role.id().equalsIgnoreCase("spectator"))
                .orElse(false);
        return privilegedRole && StaffModeAccess.isGlobalModeEnabled();
    }

    private String normalizeCommand(String raw) {
        String label = raw == null
                ? ""
                : raw.toLowerCase(Locale.ROOT).trim();
        int colon = label.lastIndexOf(':');
        if (colon >= 0 && colon + 1 < label.length()) {
            label = label.substring(colon + 1);
        }
        if (label.startsWith("/")) {
            label = label.substring(1);
        }
        return label;
    }

    @Override
    public void disable() {
        if (selectionRefreshTask != null) {
            selectionRefreshTask.cancel();
            selectionRefreshTask = null;
        }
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

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private UUID viewerId() {
            return viewerId;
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
