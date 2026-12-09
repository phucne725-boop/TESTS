package vn.phuc.pscore.staff;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.role.RoleDisplayService;

/** Implements /damage <amount> as a one-hit Staff Mode effect. */
public final class StaffDamageCommand {

    private static final double MAX_DAMAGE = 1_000_000.0;

    private final RoleDisplayService roles;
    private final StaffDamageService damageService;

    public StaffDamageCommand(
            RoleDisplayService roles,
            StaffDamageService damageService
    ) {
        this.roles = roles;
        this.damageService = damageService;
    }

    public void execute(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "§cLệnh này chỉ dành cho Staff đang chơi trong server."
            );
            return;
        }

        if (!roles.canUseDamage(sender)) {
            player.sendMessage(
                    "§cBạn không có quyền sử dụng /damage."
            );
            return;
        }

        if (!StaffModeAccess.isGlobalModeEnabled()) {
            player.sendMessage(
                    "§cCần bật Staff Mode bằng /staffon trước khi dùng /damage."
            );
            return;
        }

        if (args.length != 1) {
            player.sendMessage("§eSử dụng: /damage <sát thương>");
            return;
        }

        final double amount;

        try {
            amount = Double.parseDouble(args[0]);
        } catch (NumberFormatException exception) {
            player.sendMessage(
                    "§cSát thương phải là một số hợp lệ lớn hơn 0."
            );
            return;
        }

        if (!Double.isFinite(amount)
                || amount <= 0.0
                || amount > MAX_DAMAGE) {
            player.sendMessage(
                    "§cSát thương phải nằm trong khoảng lớn hơn 0 đến 1.000.000."
            );
            return;
        }

        damageService.arm(player, amount);

        player.sendMessage(
                "§aĐã nạp một cú đánh có sát thương cơ bản §f"
                        + args[0]
                        + "§a. Đòn đánh cận chiến kế tiếp sẽ tiêu thụ hiệu ứng này."
        );
    }

    public java.util.Collection<String> suggest(String[] args) {
        return java.util.List.of();
    }
}
