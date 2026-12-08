package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.staff.StaffModeAccess;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Two-step confirmation for deleting an account so the player can register again. */
public final class ResetAccountCommand implements CommandExecutor {

    private static final long CONFIRM_WINDOW_MILLIS = 30_000L;

    private final PSCore plugin;
    private final AuthService authService;
    private final RoleDisplayService roles;

    private final Map<String, PendingReset> pending =
            new ConcurrentHashMap<>();

    public ResetAccountCommand(
            PSCore plugin,
            AuthService authService,
            RoleDisplayService roles
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.authService = Objects.requireNonNull(authService);
        this.roles = Objects.requireNonNull(roles);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        boolean hasResetPermission = sender instanceof Player player
                && player.hasPermission("pscore.staff.reset-account");

        if (!roles.isAdmin(sender) && !hasResetPermission) {
            sender.sendMessage(
                    "§cChỉ Admin hoặc người có quyền reset tài khoản mới được dùng lệnh này."
            );
            return true;
        }

        if (!StaffModeAccess.hasActiveMode(sender)) {
            sender.sendMessage(
                    "§cBạn cần bật Staff Mode bằng /staffon trước khi dùng lệnh Staff."
            );
            return true;
        }

        String senderKey = sender.getName().toLowerCase(
                java.util.Locale.ROOT
        );

        if (args.length == 2
                && args[0].equalsIgnoreCase("confirm")) {
            return confirm(sender, senderKey, args[1]);
        }

        if (args.length != 1) {
            sender.sendMessage(
                    "§eSử dụng: /resetacc <người chơi>"
            );
            sender.sendMessage(
                    "§7Sau đó xác nhận bằng /resetacc confirm <người chơi> trong 30 giây."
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

        String targetName = target.getName() == null
                ? args[0]
                : target.getName();

        pending.put(
                senderKey,
                new PendingReset(
                        target.getUniqueId(),
                        targetName,
                        System.currentTimeMillis()
                                + CONFIRM_WINDOW_MILLIS
                )
        );

        sender.sendMessage(
                "§cBạn sắp xóa tài khoản của §f" + targetName + "§c."
        );

        sender.sendMessage(
                "§eXác nhận: §f/resetacc confirm " + targetName
        );

        return true;
    }

    private boolean confirm(
            CommandSender sender,
            String senderKey,
            String suppliedName
    ) {
        PendingReset request = pending.remove(senderKey);

        if (request == null
                || request.expiresAtMillis() < System.currentTimeMillis()) {
            sender.sendMessage(
                    "§cYêu cầu xác nhận không tồn tại hoặc đã hết hạn. Hãy dùng /resetacc trước."
            );
            return true;
        }

        if (!request.playerName().equalsIgnoreCase(suppliedName)) {
            sender.sendMessage(
                    "§cTên người chơi xác nhận không khớp. Hãy tạo yêu cầu mới."
            );
            return true;
        }

        try {
            if (!authService.resetAccount(request.playerId())) {
                sender.sendMessage(
                        "§eNgười chơi này chưa có tài khoản đăng ký."
                );
                return true;
            }

            Player online = Bukkit.getPlayer(request.playerId());

            if (online != null) {
                online.kickPlayer(
                        "§cTài khoản của bạn đã được đặt lại. "
                                + "Hãy vào lại để đăng ký mật khẩu mới."
                );
            }

            sender.sendMessage(
                    "§aĐã đặt lại tài khoản của §f"
                            + request.playerName()
                            + "§a. Người chơi sẽ đăng ký lại khi vào server."
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not reset auth account for "
                            + request.playerId()
                            + ": " + exception.getMessage()
            );

            sender.sendMessage(
                    "§cKhông thể đặt lại tài khoản. Vui lòng kiểm tra console."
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

    private record PendingReset(
            java.util.UUID playerId,
            String playerName,
            long expiresAtMillis
    ) {
    }
}
