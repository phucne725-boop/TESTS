package vn.phuc.pscore.economy.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.chat.ChatBlockAccess;
import vn.phuc.pscore.economy.EconomyOperationResult;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyParser;
import vn.phuc.pscore.settings.PaySettingsAccess;

public final class PayCommand extends EconomyCommandBase {

    public PayCommand(EconomyCommandContext context) {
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

        if (args.length != 2) {
            usage(sender, "/pay <người chơi> <số tiền>");
            return true;
        }

        var target = EconomyPlayerResolver.findOnline(args[0]);

        if (target.isEmpty()) {
            error(player, "Không tìm thấy người chơi đang trực tuyến.");
            return true;
        }

        Player receiver = target.get();

        if (receiver.getUniqueId().equals(player.getUniqueId())) {
            error(player, "Bạn không thể chuyển tiền cho chính mình.");
            return true;
        }

        if (ChatBlockAccess.isBlockedEitherWay(
                player.getUniqueId(),
                receiver.getUniqueId()
        )) {
            error(
                    player,
                    "Bạn không thể Pay cho người chơi đã chặn hoặc bị bạn chặn."
            );
            return true;
        }

        if (!PaySettingsAccess.canSend(player.getUniqueId())) {
            error(
                    player,
                    "Bạn đã tắt quyền gửi tiền qua /pay trong /setting."
            );
            return true;
        }

        if (!PaySettingsAccess.canReceive(receiver.getUniqueId())) {
            error(
                    player,
                    "Người chơi này đã tắt quyền nhận tiền qua /pay."
            );
            return true;
        }

        final Money amount;

        try {
            amount = MoneyParser.parsePositive(args[1]);
        } catch (IllegalArgumentException exception) {
            error(
                    player,
                    "Số tiền không hợp lệ. Ví dụ: 1000, 10k, 1m."
            );
            return true;
        }

        try {
            EconomyOperationResult result =
                    context.getEconomy().transfer(
                            player.getUniqueId(),
                            player.getName(),
                            receiver.getUniqueId(),
                            receiver.getName(),
                            amount
                    );

            message(
                    player,
                    "Đã chuyển &a"
                            + EconomyCommandFormatter.money(amount)
                            + " &fcho &e" + receiver.getName()
                            + "&f. Số dư: &a"
                            + EconomyCommandFormatter.money(
                                    result.getSourceBalance()
                            )
            );

            message(
                    receiver,
                    "Bạn nhận được &a"
                            + EconomyCommandFormatter.money(amount)
                            + " &ftừ &e" + player.getName()
                            + "&f. Số dư: &a"
                            + EconomyCommandFormatter.money(
                                    result.getTargetBalance()
                            )
            );

        } catch (RuntimeException exception) {
            context.getPlugin().getLogger().warning(
                    "Transfer failed: " + exception.getMessage()
            );

            error(
                    player,
                    "Chuyển tiền thất bại: " + exception.getMessage()
            );
        }

        return true;
    }
                        }
