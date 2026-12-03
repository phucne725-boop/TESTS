package vn.phuc.pscore.staff;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

/** Broadcasts a staff announcement to every online player. */
public final class AnnounceCommand implements CommandExecutor {

    private final RoleDisplayService roles;

    public AnnounceCommand(RoleDisplayService roles) {
        this.roles = Objects.requireNonNull(roles);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command,
                             String label, String[] args) {
        if (!StaffFeatureModule.hasAccess(sender, roles, "pscore.staff.announce")) {
            sender.sendMessage("§cBạn không có quyền sử dụng lệnh này.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("§eSử dụng: /announce <nội dung>");
            return true;
        }
        String message = String.join(" ", args).trim();
        if (message.isEmpty()) {
            sender.sendMessage("§cNội dung thông báo không được để trống.");
            return true;
        }
        String formatted = ChatColor.translateAlternateColorCodes(
                '&', "§6[PS-SMP] §f" + message
        );
        Bukkit.broadcastMessage(formatted);
        return true;
    }
}
