
package vn.phuc.pscore.cluster;

import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/** Applies the reverse Eco restrictions and exposes shared commands in Survival. */
public final class ClusterCommandPolicy implements Listener {

    private static final Set<String> ECO_ONLY = Set.of(
            "duel", "leavefight"
    );

    private static final Set<String> SURVIVAL_ONLY = Set.of(
            "back"
    );

    /**
     * The legacy ClusterFeatureModule allowlist deliberately contains only a
     * subset of commands. These commands are shared by both clusters and are
     * dispatched here in Survival after applying their real role permissions.
     */
    private static final Set<String> SHARED_SURVIVAL_COMMANDS = Set.of(
            "kit", "stats", "home", "sethome", "delhome",
            "huongdan", "doimatkhau", "rank", "discord", "tiktok",
            "youtube", "toolshop", "block", "unblock",
            "text", "info", "admintool", "pschat",
            "staffrole", "staffunrole", "stafftp", "stafftphere",
            "ban", "unban", "invsee", "damage", "resetacc", "resetpass"
    );

    private static final Set<String> OWNER_ONLY = Set.of(
            "text", "info", "admintool", "pschat"
    );

    private static final Set<String> ALWAYS_HIDDEN = Set.of(
            "plugin", "plugins", "pl", "seed"
    );

    private final PSCore plugin;
    private final ClusterFeatureModule clusters;
    private final RoleDisplayService roles;

    public ClusterCommandPolicy(PSCore plugin, ClusterFeatureModule clusters) {
        this.plugin = plugin;
        this.clusters = clusters;
        this.roles = plugin.requireFeature(RoleDisplayService.class);
    }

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
        if (!canUseSharedCommand(player, label)) {
            player.sendMessage("§cBạn không có quyền sử dụng lệnh này.");
            return;
        }

        String registeredLabel = label.equals("kits") ? "kit" : label;
        PluginCommand registered = plugin.getCommand(registeredLabel);
        if (registered == null) {
            player.sendMessage(
                    "§cLệnh /" + registeredLabel + " hiện chưa được đăng ký."
            );
            return;
        }

        String[] args = Arrays.copyOfRange(parts, 1, parts.length);
        registered.execute(player, registeredLabel, args);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommandSend(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();
        ClusterId cluster = clusters.getCluster(player).orElse(null);

        event.getCommands().removeIf(raw -> {
            String label = normalize(raw);
            return ALWAYS_HIDDEN.contains(label)
                    || (cluster == null)
                    || (cluster == ClusterId.ECO && SURVIVAL_ONLY.contains(label))
                    || (cluster == ClusterId.SURVIVAL && ECO_ONLY.contains(label));
        });

        if (cluster != ClusterId.SURVIVAL) {
            return;
        }

        for (String label : SHARED_SURVIVAL_COMMANDS) {
            if (!canUseSharedCommand(player, label)) {
                continue;
            }
            PluginCommand command = plugin.getCommand(label);
            if (command != null && command.testPermissionSilent(player)) {
                event.getCommands().add(label);
            }
        }
    }

    private boolean canUseSharedCommand(Player player, String label) {
        if (OWNER_ONLY.contains(label)) {
            return roles.isOwner(player);
        }

        return switch (label) {
            case "staffrole", "staffunrole" -> roles.canManageRoles(player);
            case "stafftp", "stafftphere" -> roles.canUseStaffTeleport(player);
            case "ban", "unban" -> roles.canBan(player);
            case "damage" -> roles.canUseDamage(player);
            case "invsee" -> roles.isAdmin(player)
                    || player.hasPermission("pscore.staff.invsee");
            case "resetacc" -> roles.isAdmin(player)
                    || player.hasPermission("pscore.staff.reset-account");
            case "resetpass" -> roles.isAdmin(player);
            default -> true;
        };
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
        int separator = value.lastIndexOf(':');
        if (separator >= 0 && separator + 1 < value.length()) {
            value = value.substring(separator + 1);
        }
        return value.startsWith("/") ? value.substring(1) : value;
    }
}
