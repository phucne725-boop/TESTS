package vn.phuc.pscore.economy.command;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.stats.PlayerStatistics;
import vn.phuc.pscore.stats.StatsMenuController;

import java.util.UUID;

public final class StatsCommand extends EconomyCommandBase {

    private final StatsMenuController menu;

    public StatsCommand(EconomyCommandContext context) {
        super(context);
        Plugin plugin = context.getPlugin();
        this.menu = new StatsMenuController(plugin);
        Bukkit.getPluginManager().registerEvents(menu, plugin);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player viewer)) {
            error(sender, "Console không thể mở GUI /stats.");
            return true;
        }
        if (args.length > 1) {
            usage(sender, "/stats [người chơi]");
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

        UUID targetId = target.getUniqueId();
        String targetName = onlineTarget != null
                ? onlineTarget.getName()
                : target.getName() == null ? args[0] : target.getName();

        try {
            PlayerStatistics statistics = context.getStatistics()
                    .getOrCreate(targetId);
            Money balance = context.getEconomy()
                    .getOrCreateAccount(targetId, targetName)
                    .getBalance();

            long playtime = statistics.getPlaytimeSeconds();
            if (onlineTarget != null && context.getPlugin() instanceof PSCore core) {
                playtime += core.getStatisticsManager()
                        .getPlaytimeTracker()
                        .getCurrentSessionSeconds(targetId);
            }

            menu.open(viewer, targetName, balance, statistics, playtime);
        } catch (RuntimeException exception) {
            context.getPlugin().getLogger().warning(
                    "Could not load statistics for " + targetName
                            + ": " + exception.getMessage()
            );
            error(viewer, "Không thể tải thống kê người chơi.");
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
