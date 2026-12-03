package vn.phuc.pscore.auth;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Objects;

public final class ChangePasswordCommand implements CommandExecutor {

    private final AuthService authService;

    public ChangePasswordCommand(AuthService authService) {
        this.authService = Objects.requireNonNull(authService);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cLệnh này chỉ dành cho người chơi.");
            return true;
        }

        if (!authService.isAuthenticated(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn phải đăng nhập trước khi đổi mật khẩu."
            );
            return true;
        }

        if (args.length != 2) {
            player.sendMessage(
                    "§eSử dụng: /doimatkhau <mật khẩu hiện tại> <mật khẩu mới>"
            );
            return true;
        }

        char[] currentPassword = args[0].toCharArray();
        char[] newPassword = args[1].toCharArray();
        char[] confirmation = args[1].toCharArray();

        try {
            authService.changePassword(
                    player.getUniqueId(),
                    currentPassword,
                    newPassword,
                    confirmation
            );

            player.sendMessage("§aĐổi mật khẩu thành công!");

        } catch (AuthException exception) {
            player.sendMessage(
                    "§c" + exception.getMessage()
            );

        } catch (Exception exception) {
            player.sendMessage(
                    "§cKhông thể đổi mật khẩu lúc này. Hãy thử lại sau."
            );
        } finally {
            Arrays.fill(currentPassword, '\0');
            Arrays.fill(newPassword, '\0');
            Arrays.fill(confirmation, '\0');
        }

        return true;
    }
}
