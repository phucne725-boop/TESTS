package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.staff.StaffModeAccess;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Removes a player's explicitly assigned role. OPs retain their implicit Admin role. */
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
        if (!displayService.isAdmin(sender)) {
            sender.sendMessage(
                    "§cChỉ Admin mới được thu hồi role."
            );
            return true;
        }

        if (!StaffModeAccess.hasActiveMode(sender)) {
            sender.sendMessage(
                    "§cBạn cần bật Staff Mode bằng /staffon trước khi thu hồi role."
            );
            return true;
        }

        if (args.length != 1) {
            sender.sendMessage(
                    "§eSử dụng: /staffunrole <người chơi>"
            );
            return true;
        }

        OfflinePlayer target = resolveTarget(args[0]);

        if (target == null) {
            sender.sendMessage(
                    "§cKhông tìm thấy người chơi đã từng vào server: §f"
                            + args[0]
            );
            return true;
        }

        try {
            if (!roleService.revoke(target.getUniqueId())) {
                sender.sendMessage(
                        "§eNgười chơi này hiện không có role được cấp riêng."
                );
                return true;
            }

            Player online = target.getPlayer();

            if (online != null) {
                displayService.refreshPlayer(online);
                online.sendMessage(
                        "§eRole được cấp riêng của bạn đã bị thu hồi."
                );
            }

            String targetName = target.getName() == null
                    ? args[0]
                    : target.getName();

            sender.sendMessage(
                    "§aĐã thu hồi role được cấp riêng của §f"
                            + targetName + "§a."
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not revoke role from " + target.getUniqueId()
                            + ": " + exception.getMessage()
            );

            sender.sendMessage(
                    "§cKhông thể thu hồi role. Vui lòng kiểm tra log máy chủ."
            );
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
        if (!displayService.isAdmin(sender)
                || !StaffModeAccess.hasActiveMode(sender)
                || args.length != 1) {
            return List.of();
        }

        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(Locale.ROOT)
                    .startsWith(prefix)) {
                names.add(player.getName());
            }
        }

        return names;
    }
}
