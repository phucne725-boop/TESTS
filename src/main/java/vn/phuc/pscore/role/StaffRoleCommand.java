
package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** /staffrole <player> <role> [duration], with Donater-only role stacking. */
public final class StaffRoleCommand implements CommandExecutor, TabCompleter {

    private static final Pattern DURATION = Pattern.compile("([1-9][0-9]*)([smhdw])");
    private static final List<String> REQUIRED_DURATION_ROLES = List.of("media", "booster");

    private final PSCore plugin;
    private final RoleService roleService;
    private final RoleConfigLoader roleConfig;
    private final RoleDisplayService displayService;

    public StaffRoleCommand(
            PSCore plugin,
            RoleService roleService,
            RoleConfigLoader roleConfig,
            RoleDisplayService displayService
    ) {
        this.plugin = plugin;
        this.roleService = roleService;
        this.roleConfig = roleConfig;
        this.displayService = displayService;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (args.length < 2 || args.length > 3) {
            sender.sendMessage("§eSử dụng: /staffrole <người chơi> <role> [thời hạn]");
            sender.sendMessage("§7Ví dụ: /staffrole Steve helper 30d");
            sender.sendMessage("§7Donater có thể cấp vĩnh viễn; Media và Booster cần thời hạn.");
            return true;
        }

        RoleDefinition definition = roleConfig.find(args[1]).orElse(null);
        if (definition == null) {
            sender.sendMessage("§cRole không tồn tại: §f" + args[1]);
            return true;
        }
        if (!displayService.canAssignRole(sender, definition)) {
            sender.sendMessage(definition.id().equalsIgnoreCase("admin")
                    ? "§cChỉ Owner mới được cấp role Admin."
                    : "§cBạn không có cấp bậc phù hợp để cấp role này.");
            return true;
        }
        if (definition.id().equalsIgnoreCase("owner")) {
            sender.sendMessage("§cOwner được xác định bằng OP, không thể cấp bằng /staffrole.");
            return true;
        }

        OfflinePlayer target = resolveTarget(args[0]);
        if (target == null) {
            sender.sendMessage("§cKhông tìm thấy người chơi đã từng vào server: §f" + args[0]);
            return true;
        }
        if (target.isOp()
                && !(definition.id().equalsIgnoreCase("donater")
                && RoleDisplayService.isSoleOwner(target.getUniqueId()))) {
            sender.sendMessage("§cKhông thể cấp role cho OP; chỉ Owner chính thức mới có thể nhận Donater bổ sung.");
            return true;
        }

        if (!roleService.canAssign(target.getUniqueId(), definition.id())) {
            List<String> current = roleService.findAll(target.getUniqueId()).stream()
                    .map(RoleAssignment::roleId)
                    .toList();
            sender.sendMessage("§cKhông thể cấp role này. Role hiện tại: §f"
                    + (current.isEmpty() ? "không có" : String.join(" + ", current))
                    + "§c. Chỉ Donater được phép kết hợp với một role khác.");
            return true;
        }

        String roleId = definition.id().toLowerCase(Locale.ROOT);
        boolean requiresDuration = REQUIRED_DURATION_ROLES.contains(roleId);
        if (requiresDuration && args.length != 3) {
            sender.sendMessage("§cRole " + definition.displayName()
                    + " bắt buộc nhập thời hạn, ví dụ: 30d, 2w hoặc 3m.");
            return true;
        }

        final Instant expiresAt;
        try {
            expiresAt = args.length == 3 ? parseExpiry(args[2]) : null;
        } catch (RuntimeException exception) {
            sender.sendMessage("§cThời hạn không hợp lệ. Dùng 30m, 2h, 7d, 2w hoặc permanent.");
            return true;
        }

        if (requiresDuration && expiresAt == null) {
            sender.sendMessage("§cMedia và Booster không được cấp vĩnh viễn; phải nhập thời hạn cụ thể.");
            return true;
        }

        UUID assignedBy = sender instanceof Player player ? player.getUniqueId() : null;
        try {
            roleService.assign(target.getUniqueId(), definition, assignedBy, expiresAt);

            Player online = target.getPlayer();
            if (online != null) {
                displayService.refreshPlayer(online);
                online.sendMessage("§aBạn đã được cấp role §r"
                        + displayService.formatRole(definition));
            }

            String duration = expiresAt == null ? "vĩnh viễn" : "đến " + expiresAt;
            String targetName = target.getName() == null ? args[0] : target.getName();
            sender.sendMessage("§aĐã cấp role §r" + displayService.formatRole(definition)
                    + " §acho §f" + targetName + " §7(" + duration + ").");
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Could not assign role " + definition.id()
                    + " to " + target.getUniqueId() + ": " + exception.getMessage());
            sender.sendMessage("§cKhông thể cấp role: " + safeMessage(exception));
        }
        return true;
    }

    private OfflinePlayer resolveTarget(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
        return offline.hasPlayedBefore() ? offline : null;
    }

    private Instant parseExpiry(String raw) {
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.equals("permanent") || value.equals("perm") || value.equals("vĩnhviễn")) {
            return null;
        }
        Matcher matcher = DURATION.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Unsupported duration format.");
        }
        long amount = Long.parseLong(matcher.group(1));
        long multiplier = switch (matcher.group(2)) {
            case "s" -> 1L;
            case "m" -> 60L;
            case "h" -> 3_600L;
            case "d" -> 86_400L;
            case "w" -> 604_800L;
            default -> throw new IllegalArgumentException("Unsupported duration unit.");
        };
        return Instant.now().plusSeconds(Math.multiplyExact(amount, multiplier));
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "lỗi dữ liệu, vui lòng kiểm tra console"
                : message;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender,
            Command command,
            String alias,
            String[] args
    ) {
        if (!displayService.canManageRoles(sender)) {
            return List.of();
        }

        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.isOp() && !RoleDisplayService.isSoleOwner(player.getUniqueId())) {
                    continue;
                }
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)
                        && roleConfig.getRoles().stream().anyMatch(definition ->
                        displayService.canAssignRole(sender, definition)
                                && roleService.canAssign(player.getUniqueId(), definition.id()))) {
                    names.add(player.getName());
                }
            }
            return names;
        }

        if (args.length == 2) {
            OfflinePlayer target = resolveTarget(args[0]);
            if (target == null) {
                return List.of();
            }
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return roleConfig.getRoles().stream()
                    .filter(definition -> displayService.canAssignRole(sender, definition))
                    .filter(definition -> roleService.canAssign(target.getUniqueId(), definition.id()))
                    .map(RoleDefinition::id)
                    .filter(id -> id.startsWith(prefix))
                    .toList();
        }

        if (args.length == 3) {
            String roleId = RoleCombinationPolicy.normalize(args[1]);
            String prefix = args[2].toLowerCase(Locale.ROOT);
            List<String> suggestions = REQUIRED_DURATION_ROLES.contains(roleId)
                    ? List.of("30m", "2h", "1d", "7d", "2w", "30d")
                    : List.of("30m", "2h", "1d", "7d", "2w", "30d", "permanent");
            return suggestions.stream().filter(value -> value.startsWith(prefix)).toList();
        }
        return List.of();
    }
}
