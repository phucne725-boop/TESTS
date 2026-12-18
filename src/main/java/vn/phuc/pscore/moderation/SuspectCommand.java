package vn.phuc.pscore.moderation;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.List;
import java.util.Locale;

/** /sus displays only the evidence for the command issuer's active cluster. */
public final class SuspectCommand implements CommandExecutor, TabCompleter {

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
            if (sender instanceof Player player) {
                var cluster = service.getCurrentCluster(player);
                int count = cluster == null ? 0 : service.getSuspects(cluster).size();
                sender.sendMessage("§aĐã tải lại cấu hình Sus. Số nghi vấn trong cụm hiện tại: §f" + count);
                menu.openList(player, 0);
            } else {
                sender.sendMessage("§aĐã tải lại cấu hình Sus. ECO: §f"
                        + service.getSuspects(ClusterId.ECO).size()
                        + " §a| Survival: §f"
                        + service.getSuspects(ClusterId.SURVIVAL).size());
            }
            return true;
        }

        if (args.length != 0) {
            sender.sendMessage("§eSử dụng: /sus hoặc /sus reload");
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("§eECO: §f" + service.getSuspects(ClusterId.ECO).size()
                    + " §e| Survival: §f" + service.getSuspects(ClusterId.SURVIVAL).size());
            return true;
        }

        if (service.getCurrentCluster(player) == null) {
            player.sendMessage("§cBạn phải chọn cụm trước khi mở /sus.");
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
        if (args.length == 1 && roles.canReviewSuspects(sender)
                && "reload".startsWith(args[0].toLowerCase(Locale.ROOT))) {
            return List.of("reload");
        }
        return List.of();
    }
}
