
package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Removes one selected role; omitting role removes the primary role only. */
public final class StaffUnroleCommand implements CommandExecutor, TabCompleter {

    private final PSCore plugin;
    private final RoleService roleService;
    private final RoleDisplayService displayService;

    public StaffUnroleCommand(
            PSCore plugin,
            RoleService roleService,
            RoleDisplayService displayService
    ) {
        this.plugin = plugin;
        this.roleService = roleService;
        this.displayService = displayService;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!displayService.canManageRoles(sender)) {
            sender.sendMessage("§cChỉ Owner, Admin hoặc Helper mới được thu hồi role.");
            return true;
        }
        if (args.length < 1 || args.length > 2) {
            sender.sendMessage("§eSử dụng: /staffunrole <người chơi> [role]");
            sender.sendMessage("§7Không nhập role sẽ thu hồi role chính; nhập donater để chỉ gỡ Donater.");
            return true;
        }

        OfflinePlayer target = resolveTarget(args[0]);
        if (target == null) {
            sender.sendMessage("§cKhông tìm thấy người chơi đã từng vào server: §f" + args[0]);
            return true;
        }
        if (target.isOp() && !RoleDisplayService.isSoleOwner(target.getUniqueId())) {
            sender.sendMessage("§cKhông thể thu hồi role của OP không phải Owner chính thức.");
            return true;
        }

        RoleAssignment assignment;
        if (args.length == 2) {
            assignment = roleService.findRole(target.getUniqueId(), args[1]).orElse(null);
            if (assignment == null) {
                sender.sendMessage("§eNgười chơi không có role §f" + args[1] + "§e.");
                return true;
            }
        } else {
            assignment = roleService.find(target.getUniqueId()).orElse(null);
        }

        if (assignment == null) {
            sender.sendMessage("§eNgười chơi này hiện không có role được cấp riêng.");
            return true;
        }
        if (!displayService.canRevokeRole(sender, assignment.roleId())) {
            sender.sendMessage(assignment.roleId().equalsIgnoreCase("admin")
                    ? "§cChỉ Owner mới được thu hồi role Admin."
                    : "§cBạn không có cấp bậc phù hợp để thu hồi role này.");
            return true;
        }

        try {
            if (!roleService.revoke(target.getUniqueId(), assignment.roleId())) {
                sender.sendMessage("§eRole đã được thu hồi hoặc không còn tồn tại.");
                return true;
            }

            Player online = target.getPlayer();
            if (online != null) {
                displayService.refreshPlayer(online);
                online.sendMessage("§eRole " + assignment.roleId() + " của bạn đã bị thu hồi.");
            }

            String targetName = target.getName() == null ? args[0] : target.getName();
            sender.sendMessage("§aĐã thu hồi role §f" + assignment.roleId()
                    + " §acủa §f" + targetName + "§a. Các role khác được giữ nguyên.");
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Could not revoke role from "
                    + target.getUniqueId() + ": " + exception.getMessage());
            sender.sendMessage("§cKhông thể thu hồi role. Vui lòng kiểm tra console.");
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
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)
                        && roleService.findAll(player.getUniqueId()).stream()
                        .anyMatch(role -> displayService.canRevokeRole(sender, role.roleId()))) {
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
            return roleService.findAll(target.getUniqueId()).stream()
                    .filter(role -> displayService.canRevokeRole(sender, role.roleId()))
                    .map(RoleAssignment::roleId)
                    .filter(roleId -> roleId.startsWith(prefix))
                    .toList();
        }
        return List.of();
    }
}
