package vn.phuc.pscore.economy.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import vn.phuc.pscore.economy.BalanceTopEntry;

import java.util.List;

public final class BalanceTopCommand extends EconomyCommandBase {

    private static final int DISPLAY_LIMIT = 10;

    public BalanceTopCommand(EconomyCommandContext context) {
        super(context);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        try {
            List<BalanceTopEntry> entries =
                    context.getEconomy().getTopBalances(DISPLAY_LIMIT);

            message(sender, "&6&lBẢNG XẾP HẠNG TÀI SẢN");

            if (entries.isEmpty()) {
                message(sender, "&7Chưa có dữ liệu xếp hạng.");
                return true;
            }

            for (int i = 0; i < entries.size(); i++) {
                BalanceTopEntry entry = entries.get(i);

                message(
                        sender,
                        "&e#" + (i + 1)
                                + " &f" + entry.getPlayerName()
                                + " &7- &a"
                                + EconomyCommandFormatter.money(
                                        entry.getBalance()
                                )
                );
            }
        } catch (RuntimeException exception) {
            context.getPlugin().getLogger().warning(
                    "Could not load balance leaderboard: "
                            + exception.getMessage()
            );
            error(sender, "Không thể tải bảng xếp hạng.");
        }

        return true;
    }
}
