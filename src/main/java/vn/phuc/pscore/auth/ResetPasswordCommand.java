package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

/** Resets only a player's login credential; all game data is retained. */
public final class ResetPasswordCommand implements CommandExecutor {

    private final AuthService authService;
    private final RoleDisplayService roles;

    public ResetPasswordCommand(
            AuthService authService,
            RoleDisplayService roles
    ) {
        this.authService = Objects.requireNonNull(authService, "authService");
        this.roles = Objects.requireNonNull(roles, "roles");
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!roles.isAdmin(sender)) {
            sender.sendMessage("§cChỉ Owner hoặc Admin mới được dùng /resetpass.");
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage("§eSử dụng: /resetpass <người chơi>");
            sender.sendMessage("§7Lệnh chỉ xóa mật khẩu đăng nhập, không xóa tiền, vật phẩm, role, home hoặc thống kê.");
            return true;
        }

        Player online = Bukkit.getPlayerExact(args[0]);
        OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(args[0]);
        if (online == null && !target.hasPlayedBefore()) {
            sender.sendMessage("§cKhông tìm thấy người chơi đã từng vào server: " + args[0]);
            return true;
        }

        boolean removed;
        try {
            removed = authService.resetAccount(target.getUniqueId());
        } catch (RuntimeException exception) {
            sender.sendMessage("§cKhông thể reset mật khẩu: " + exception.getMessage());
            return true;
        }

        if (!removed) {
            sender.sendMessage("§eNgười chơi này chưa có tài khoản đăng nhập cần reset.");
            return true;
        }

        if (online != null) {
            online.kickPlayer("§cMật khẩu của bạn đã được Admin reset. Hãy vào lại để đăng ký mật khẩu mới.");
        }

        String name = target.getName() == null ? args[0] : target.getName();
        sender.sendMessage("§aĐã reset mật khẩu của §f" + name
                + "§a. Toàn bộ dữ liệu chơi được giữ nguyên.");
        return true;
    }
}
