
package vn.phuc.pscore.economy.command;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.stats.PlayerFinancialStatsRepository;
import vn.phuc.pscore.stats.PlayerStatistics;
import vn.phuc.pscore.stats.StatsMenuController;

import java.util.UUID;

/** Opens the player's read-only statistics GUI. */
public final class StatsCommand extends EconomyCommandBase {

    private final StatsMenuController menu;
    private final PlayerFinancialStatsRepository financialStats;
    private final PSCore plugin;

    public StatsCommand(EconomyCommandContext context) {
        super(context);
        if (!(context.getPlugin() instanceof PSCore core)) {
            throw new IllegalArgumentException(
                    "StatsCommand requires the PSCore plugin instance."
            );
        }
        this.plugin = core;
        this.menu = new StatsMenuController(core);
        this.financialStats = new PlayerFinancialStatsRepository(
                core.getDatabaseManager()
        );
        Bukkit.getPluginManager().registerEvents(menu, core);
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
            // Ensure the account row exists before player_stats is created,
            // because player_stats references player_accounts by UUID.
            Money balance = context.getEconomy()
                    .getOrCreateAccount(targetId, targetName)
                    .getBalance();
            PlayerStatistics statistics = context.getStatistics()
                    .getOrCreate(targetId);
            PlayerFinancialStatsRepository.Totals totals =
                    financialStats.find(targetId);

            long playtimeSeconds = statistics.getPlaytimeSeconds();
            if (onlineTarget != null) {
                playtimeSeconds += plugin.getStatisticsManager()
                        .getPlaytimeTracker()
                        .getCurrentSessionSeconds(targetId);
            }

            menu.open(
                    viewer,
                    targetName,
                    balance,
                    statistics,
                    playtimeSeconds,
                    totals.sellRevenue(),
                    totals.shopSpending()
            );
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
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
