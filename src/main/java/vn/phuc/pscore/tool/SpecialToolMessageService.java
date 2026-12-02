package vn.phuc.pscore.tool;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

public final class SpecialToolMessageService {

    private static final String PREFIX =
            ChatColor.DARK_GRAY + "["
                    + ChatColor.GREEN + "PS-SMP"
                    + ChatColor.DARK_GRAY + "] ";

    public void send(
            CommandSender sender,
            String message
    ) {
        sender.sendMessage(
                PREFIX + ChatColor.translateAlternateColorCodes('&', message)
        );
    }

    public void purchaseSuccess(
            CommandSender sender,
            SpecialToolType type
    ) {
        send(
                sender,
                "&aĐã mua &e" + type.getDisplayName()
                        + " &avới giá &610.000.000$"
                        + " &a. Thời hạn: &e12 giờ."
        );
    }

    public void expired(CommandSender sender) {
        send(sender, "&cCông cụ đặc biệt này đã hết hạn.");
    }

    public void insufficientFunds(CommandSender sender) {
        send(sender, "&cBạn không đủ tiền để mua công cụ này.");
    }
}
