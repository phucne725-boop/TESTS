package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Two-step confirmation for a complete player-data reset. */
public final class ResetAccountCommand implements CommandExecutor {

    private static final long CONFIRM_WINDOW_MILLIS = 30_000L;

    private final Plugin plugin;
    private final AuthService authService;
    private final PlayerDataResetService resetService;
    private final RoleDisplayService roles;
    private final Map<String, PendingReset> pending = new ConcurrentHashMap<>();

    public ResetAccountCommand(
            Plugin plugin,
            AuthService authService,
            PlayerDataResetService resetService,
            RoleDisplayService roles
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.authService = Objects.requireNonNull(authService, "authService");
        this.resetService = Objects.requireNonNull(resetService, "resetService");
        this.roles = Objects.requireNonNull(roles, "roles");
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

        String senderKey = sender.getName().toLowerCase(java.util.Locale.ROOT);
        if (args.length == 2 && args[0].equalsIgnoreCase("confirm")) {
            return confirm(sender, senderKey, args[1]);
        }
        if (args.length != 1) {
            sender.sendMessage("§eSử dụng: /resetacc <người chơi>");
            sender.sendMessage(
                    "§7Xác nhận bằng /resetacc confirm <người chơi> trong 30 giây."
            );
            sender.sendMessage(
                    "§cLệnh này xóa dữ liệu chơi, tiền, đồ, role, home, stats và đăng nhập của đúng người đó."
            );
            sender.sendMessage(
                    "§7Bounty đang hoạt động sẽ được hoàn lại cho đúng những người đã góp tiền."
            );
            sender.sendMessage(
                    "§7Nếu sổ góp bounty không khớp số tiền đang treo, reset sẽ bị từ chối để tránh hoàn sai."
            );
            return true;
        }

        OfflinePlayer target = resolveTarget(args[0]);
        if (target == null) {
            sender.sendMessage(
                    "§cKhông tìm thấy người chơi đã từng vào server: §f" + args[0]
            );
            return true;
        }

        String targetName = target.getName() == null ? args[0] : target.getName();
        try {
            resetService.validate(target.getUniqueId());
        } catch (RuntimeException exception) {
            sender.sendMessage(
                    "§cKhông thể reset lúc này: " + safeMessage(exception)
            );
            return true;
        }

        pending.put(senderKey, new PendingReset(
                target.getUniqueId(),
                targetName,
                System.currentTimeMillis() + CONFIRM_WINDOW_MILLIS
        ));

        sender.sendMessage(
                "§cBạn sắp reset TOÀN BỘ dữ liệu của §f" + targetName + "§c."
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
            resetService.validate(request.playerId());
        } catch (RuntimeException exception) {
            sender.sendMessage(
                    "§cKhông thể reset lúc này: " + safeMessage(exception)
            );
            return true;
        }

        Player online = Bukkit.getPlayer(request.playerId());
        if (online == null) {
            completeReset(sender, request);
            return true;
        }

        online.kickPlayer(
                "§cTài khoản của bạn đang được reset toàn bộ dữ liệu. Hãy vào lại để đăng ký mới."
        );
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (Bukkit.getPlayer(request.playerId()) != null) {
                sender.sendMessage(
                        "§cNgười chơi chưa thoát hoàn toàn; dữ liệu chưa bị reset."
                );
                return;
            }
            completeReset(sender, request);
        }, 2L);
        sender.sendMessage(
                "§eĐã ngắt kết nối người chơi. Đang hoàn tất reset an toàn..."
        );
        return true;
    }

    private void completeReset(CommandSender sender, PendingReset request) {
        try {
            resetService.reset(request.playerId());
            authService.logout(request.playerId());
            sender.sendMessage(
                    "§aĐã reset toàn bộ dữ liệu của §f"
                            + request.playerName()
                            + "§a. Bounty đang hoạt động (nếu có) đã được hoàn cho người góp ban đầu; người chơi phải đăng ký lại khi vào server."
            );
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not reset all player data for "
                            + request.playerId() + ": " + exception.getMessage()
            );
            plugin.getLogger().log(
                    java.util.logging.Level.WARNING,
                    "Full player-data reset failed",
                    exception
            );
            sender.sendMessage(
                    "§cReset thất bại; dữ liệu SQLite chưa được commit. "
                            + safeMessage(exception)
            );
        }
    }

    private OfflinePlayer resolveTarget(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
        return offline.hasPlayedBefore() ? offline : null;
    }

    private static String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "Lỗi không xác định."
                : message;
    }

    private record PendingReset(
            java.util.UUID playerId,
            String playerName,
            long expiresAtMillis
    ) { }
}
