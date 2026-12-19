package vn.phuc.pscore.economy.command;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.economy.Money;

public final class BalanceCommand extends EconomyCommandBase {

    public BalanceCommand(EconomyCommandContext context) {
        super(context);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player viewer)) {
            error(sender, "Lệnh này chỉ dành cho người chơi.");
            return true;
        }
        if (args.length > 1) {
            usage(sender, "/bal [người chơi]");
            return true;
        }

        Player onlineTarget = args.length == 0
                ? viewer
                : findOnlinePlayer(args[0]);
        OfflinePlayer target = onlineTarget != null
                ? onlineTarget
                : args.length == 0
                        ? viewer
                        : Bukkit.getOfflinePlayer(args[0]);

        if (onlineTarget == null && args.length == 1
                && !target.hasPlayedBefore()) {
            error(viewer, "Không tìm thấy dữ liệu người chơi.");
            return true;
        }

        String targetName = onlineTarget != null
                ? onlineTarget.getName()
                : target.getName() == null ? args[0] : target.getName();

        try {
            Money balance = context.getEconomy()
                    .getOrCreateAccount(
                            target.getUniqueId(),
                            targetName
                    )
                    .getBalance();

            if (target.getUniqueId().equals(viewer.getUniqueId())) {
                message(viewer, "Số dư của bạn: &a"
                        + EconomyCommandFormatter.money(balance));
            } else {
                message(viewer, "Số dư của &e" + targetName + "&f: &a"
                        + EconomyCommandFormatter.money(balance));
            }
        } catch (RuntimeException exception) {
            context.getPlugin().getLogger().severe(
                    "Could not load balance for " + targetName
                            + ": " + exception.getMessage()
            );
            error(viewer, "Không thể tải số dư. Vui lòng thử lại.");
        }
        return true;
    }

    private Player findOnlinePlayer(String name) {
        Player exact = Bukkit.getPlayerExact(name);
        if (exact != null) {
            return exact;
        }
        return Bukkit.getOnlinePlayers().stream()
                .filter(player -> player.getName().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }
}
