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

/** Removes a role. A different role can be assigned only after this succeeds. */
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
        if (args.length != 1) {
            sender.sendMessage("§eSử dụng: /staffunrole <người chơi>");
            return true;
        }

        OfflinePlayer target = resolveTarget(args[0]);
        if (target == null) {
            sender.sendMessage("§cKhông tìm thấy người chơi đã từng vào server: §f" + args[0]);
            return true;
        }
        if (target.isOp()) {
            sender.sendMessage("§cKhông thể thu hồi Owner bằng /staffunrole. Owner được xác định bằng OP.");
            return true;
        }

        RoleAssignment assignment = roleService.find(target.getUniqueId()).orElse(null);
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
            if (!roleService.revoke(target.getUniqueId())) {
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
                    + " §acủa §f" + targetName + "§a. Có thể cấp role mới sau bước này.");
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
        if (!displayService.canManageRoles(sender) || args.length != 1) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isOp() || !player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                continue;
            }
            RoleAssignment assignment = roleService.find(player.getUniqueId()).orElse(null);
            if (assignment != null && displayService.canRevokeRole(sender, assignment.roleId())) {
                names.add(player.getName());
            }
        }
        return names;
    }
}
