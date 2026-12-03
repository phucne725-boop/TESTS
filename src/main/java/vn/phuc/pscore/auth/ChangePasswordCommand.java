package vn.phuc.pscore.auth;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Objects;

public final class ChangePasswordCommand implements CommandExecutor {

    private final AuthService authService;
    private final AuthFormCoordinator formCoordinator;

    public ChangePasswordCommand(
            AuthService authService,
            AuthFormCoordinator formCoordinator
    ) {
        this.authService = Objects.requireNonNull(authService);
        this.formCoordinator = Objects.requireNonNull(formCoordinator);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "§cLệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /changepassword");
            return true;
        }

        if (!authService.isAuthenticated(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn cần đăng nhập trước khi đổi mật khẩu."
            );
            return true;
        }

        formCoordinator.openChangePasswordForm(player);
        return true;
    }
}
