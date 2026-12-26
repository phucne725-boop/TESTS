package vn.phuc.pscore.cluster;

import org.bukkit.Material;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/** Adds shared commands to Survival and separates commands by cluster. */
public final class ClusterCommandPolicy implements Listener {

    private static final Set<String> ECO_ONLY = Set.of(
            "duel", "leavefight"
    );

    private static final Set<String> SURVIVAL_ONLY = Set.of(
            "back"
    );

    private static final Set<String> SHARED_SURVIVAL_COMMANDS = Set.of(
            "kit", "stats", "home", "sethome", "delhome",
            "huongdan", "doimatkhau", "rank", "discord", "link", "tiktok",
            "youtube", "block", "unblock",
            "text", "info", "admintool", "pschat",
            "staffrole", "staffunrole", "stafftp", "stafftphere",
            "ban", "unban", "invsee", "damage", "resetacc", "resetpass"
    );

    private static final Set<String> OWNER_ONLY = Set.of(
            "code", "text", "info", "admintool", "pschat",
            "staffon", "staffoff", "unlockspawn", "lockspawn"
    );

    private static final Set<String> STAFF_ONLY = Set.of(
            "price", "tp", "tphere", "stafftp", "stafftphere",
            "ghost", "unghosts", "staffrole", "staffunrole",
            "ban", "unban", "sus", "invsee", "damage",
            "resetacc", "resetpass"
    );

    private static final Set<String> ALWAYS_HIDDEN = Set.of(
            "plugin", "plugins", "pl", "seed"
    );

    /** Commands hidden from the public command catalog and player suggestions. */
    public static boolean isHiddenFromPlayers(String command) {
        return command != null && ALWAYS_HIDDEN.contains(normalize(command));
    }

    /** Public cluster label used by the Discord Owner command catalog. */
    public static String commandScope(String command) {
        String label = normalize(command);
        if (ECO_ONLY.contains(label)) return "eco";
        if (SURVIVAL_ONLY.contains(label)) return "survival";
        return "both";
    }

    /** Commands considered useful for the compact Discord command browser. */
    public static boolean isUsefulCommand(String command) {
        if (command == null) return false;
        return Set.of(
                "spawn", "rtp", "shop", "sell", "worth", "ah", "order",
                "bal", "baltop", "pay", "home", "sethome", "delhome",
                "tpa", "tpahere", "msg", "r", "kit", "duel", "back",
                "stats", "team", "setting", "discord", "link", "help",
                "price", "warps", "ec", "enderchest"
        ).contains(normalize(command));
    }

    private final PSCore plugin;
    private final ClusterFeatureModule clusters;
    private final RoleDisplayService roles;

    public ClusterCommandPolicy(
            PSCore plugin,
            ClusterFeatureModule clusters
    ) {
        this.plugin = plugin;
        this.clusters = clusters;
        this.roles = plugin.requireFeature(RoleDisplayService.class);
    }

    /** Shared Survival commands are executed before the cluster allowlist. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        String[] parts = parse(event.getMessage());
        if (parts.length == 0) {
            return;
        }

        String label = parts[0];
        ClusterId cluster = clusters.getCluster(player).orElse(null);

        if (ALWAYS_HIDDEN.contains(label)) {
            deny(event, player, "§cLệnh này không khả dụng trên PS-SMP.");
            return;
        }
        if (cluster == null) {
            deny(event, player, "§eBạn cần chọn cụm trước khi sử dụng lệnh.");
            return;
        }
        if (cluster == ClusterId.ECO && SURVIVAL_ONLY.contains(label)) {
            deny(
                    event,
                    player,
                    "§cLệnh /" + label + " chỉ khả dụng trong cụm PS-Survival."
            );
            return;
        }
        if (cluster == ClusterId.SURVIVAL && ECO_ONLY.contains(label)) {
            deny(
                    event,
                    player,
                    "§cLệnh /" + label + " chỉ khả dụng trong cụm PS-Eco."
            );
            return;
        }

        if (cluster != ClusterId.SURVIVAL
                || !SHARED_SURVIVAL_COMMANDS.contains(label)) {
            return;
        }

        event.setCancelled(true);
        if (!canUseCommand(player, label)) {
            player.sendMessage("§cBạn không có quyền sử dụng lệnh này.");
            return;
        }

        PluginCommand registered = plugin.getCommand(label);
        if (registered == null) {
            player.sendMessage(
                    "§cLệnh /" + label + " hiện chưa được đăng ký."
            );
            return;
        }

        String[] args = Arrays.copyOfRange(parts, 1, parts.length);
        registered.execute(player, label, args);
    }

    /** Re-allows interaction with the Survival Spawn Ender Chest only. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSurvivalSpawnEnderChest(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK
                || event.getClickedBlock() == null
                || event.getClickedBlock().getType() != Material.ENDER_CHEST) {
            return;
        }

        org.bukkit.World survivalSpawn =
                clusters.getSpawnWorld(ClusterId.SURVIVAL);
        if (survivalSpawn != null
                && event.getClickedBlock().getWorld().getUID()
                        .equals(survivalSpawn.getUID())) {
            event.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommandSend(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();
        ClusterId cluster = clusters.getCluster(player).orElse(null);

        event.getCommands().removeIf(raw -> {
            String label = normalize(raw);
            if (ALWAYS_HIDDEN.contains(label) || cluster == null) {
                return true;
            }
            if (cluster == ClusterId.ECO && SURVIVAL_ONLY.contains(label)) {
                return true;
            }
            if (cluster == ClusterId.SURVIVAL && ECO_ONLY.contains(label)) {
                return true;
            }
            if (OWNER_ONLY.contains(label) || STAFF_ONLY.contains(label)) {
                return !canUseCommand(player, label);
            }
            return false;
        });

        if (cluster != ClusterId.SURVIVAL) {
            return;
        }

        for (String label : SHARED_SURVIVAL_COMMANDS) {
            if (!canUseCommand(player, label)) {
                continue;
            }
            PluginCommand command = plugin.getCommand(label);
            if (command != null && command.testPermissionSilent(player)) {
                event.getCommands().add(label);
            }
        }
    }

    private boolean canUseCommand(Player player, String label) {
        if (OWNER_ONLY.contains(label)) {
            return roles.isOwner(player);
        }

        return switch (label) {
            case "price" -> RoleDisplayService.canEditPricesFor(player);
            case "tp", "tphere" -> roles.isAdmin(player);
            case "stafftp", "stafftphere" -> roles.canUseStaffTeleport(player);
            case "staffrole", "staffunrole" -> roles.canManageRoles(player);
            case "ban", "unban" -> roles.canBan(player);
            case "sus" -> roles.canReviewSuspects(player);
            case "damage" -> roles.canUseDamage(player);
            case "invsee" -> roles.isAdmin(player)
                    || player.hasPermission("pscore.staff.invsee");
            case "resetacc" -> roles.isAdmin(player)
                    || player.hasPermission("pscore.staff.reset-account");
            case "resetpass" -> roles.isAdmin(player);
            case "ghost", "unghosts" -> canUseGhost(player);
            default -> true;
        };
    }

    private boolean canUseGhost(Player player) {
        if (roles.isAdmin(player)) {
            return true;
        }
        RoleDefinition role = roles.getRole(player).orElse(null);
        return role != null && role.id().equalsIgnoreCase("spectator");
    }

    private void deny(
            PlayerCommandPreprocessEvent event,
            Player player,
            String message
    ) {
        event.setCancelled(true);
        player.sendMessage(message);
    }

    private static String[] parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return new String[0];
        }

        String value = raw.trim();
        if (value.startsWith("/")) {
            value = value.substring(1);
        }
        if (value.isBlank()) {
            return new String[0];
        }

        String[] parts = value.split("\\s+");
        parts[0] = normalize(parts[0]);
        if (parts[0].equals("kits")) {
            parts[0] = "kit";
        }
        return parts;
    }

    private static String normalize(String command) {
        if (command == null) {
            return "";
        }

        String value = command.toLowerCase(Locale.ROOT).trim();
        if (value.startsWith("/")) {
            value = value.substring(1);
        }
        int separator = value.lastIndexOf(':');
        if (separator >= 0 && separator + 1 < value.length()) {
            value = value.substring(separator + 1);
        }
        return value.equals("kits") ? "kit" : value;
    }
}
