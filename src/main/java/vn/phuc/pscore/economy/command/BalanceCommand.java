package vn.phuc.pscore.economy.command;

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
        if (!(sender instanceof Player player)) {
            error(sender, "Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        try {
            Money balance = context.getEconomy()
                    .getOrCreateAccount(
                            player.getUniqueId(),
                            player.getName()
                    )
                    .getBalance();

            message(
                    player,
                    "Số dư của bạn: &a"
                            + EconomyCommandFormatter.money(balance)
            );
        } catch (RuntimeException exception) {
            context.getPlugin().getLogger().severe(
                    "Could not load balance for " + player.getName()
                            + ": " + exception.getMessage()
            );
            error(player, "Không thể tải số dư. Vui lòng thử lại.");
        }

        return true;
    }
}
