package vn.phuc.pscore.economy.command;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.stats.PlayerStatistics;

import java.util.UUID;

public final class StatsCommand extends EconomyCommandBase {

    public StatsCommand(EconomyCommandContext context) {
        super(context);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        UUID targetId;
        String targetName;

        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                error(sender, "Console cần nhập tên người chơi.");
                return true;
            }

            targetId = player.getUniqueId();
            targetName = player.getName();
        } else if (args.length == 1) {
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);

            if (!target.hasPlayedBefore()
                    && !target.isOnline()) {
                error(sender, "Không tìm thấy dữ liệu người chơi.");
                return true;
            }

            targetId = target.getUniqueId();
            targetName = target.getName() == null
                    ? args[0]
                    : target.getName();
        } else {
            usage(sender, "/stats [người chơi]");
            return true;
        }

        try {
            PlayerStatistics stats =
                    context.getStatistics().getOrCreate(targetId);

            message(sender, "&6&lTHỐNG KÊ: &e" + targetName);
            message(sender, "&fKills: &a" + stats.getKills());
            message(sender, "&fDeaths: &c" + stats.getDeaths());
            message(
                    sender,
                    "&fK/D: &e"
                            + String.format(
                                    java.util.Locale.US,
                                    "%.2f",
                                    stats.getKdr()
                            )
            );
            message(
                    sender,
                    "&fPlaytime: &b"
                            + EconomyCommandFormatter.playtime(
                                    stats.getPlaytimeSeconds()
                            )
            );
        } catch (RuntimeException exception) {
            context.getPlugin().getLogger().warning(
                    "Could not load statistics: "
                            + exception.getMessage()
            );
            error(sender, "Không thể tải thống kê người chơi.");
        }

        return true;
    }
}
