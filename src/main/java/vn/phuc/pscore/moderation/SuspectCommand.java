package vn.phuc.pscore.moderation;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.List;

/** /sus opens the staff GUI; /sus reload reloads detection settings. */
public final class SuspectCommand
        implements CommandExecutor, TabCompleter {

    private final PSCore plugin;
    private final RoleDisplayService roles;
    private final SuspectService service;
    private final SuspectDetectionListener detector;
    private final SuspectMenuController menu;

    public SuspectCommand(
            PSCore plugin,
            RoleDisplayService roles,
            SuspectService service,
            SuspectDetectionListener detector,
            SuspectMenuController menu
    ) {
        this.plugin = plugin;
        this.roles = roles;
        this.service = service;
        this.detector = detector;
        this.menu = menu;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!roles.canReviewSuspects(sender)) {
            sender.sendMessage("§cBạn không có quyền sử dụng /sus hoặc Staff Mode đang tắt.");
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            service.reload();
            detector.resetSamples();

            sender.sendMessage(
                    "§aĐã tải lại cấu hình phát hiện Sus. Số nghi vấn hiện tại: §f"
                            + service.getSuspects().size()
            );

            if (sender instanceof Player player) {
                menu.openList(player, 0);
            }

            return true;
        }

        if (args.length != 0) {
            sender.sendMessage("§eSử dụng: /sus hoặc /sus reload");
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "§eHiện có " + service.getSuspects().size()
                            + " người chơi trong bảng Sus."
            );
            return true;
        }

        menu.openList(player, 0);
        return true;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender,
            Command command,
            String alias,
            String[] args
    ) {
        if (args.length == 1
                && roles.canReviewSuspects(sender)
                && "reload".startsWith(
                        args[0].toLowerCase(java.util.Locale.ROOT)
                )) {
            return List.of("reload");
        }

        return List.of();
    }
        }
