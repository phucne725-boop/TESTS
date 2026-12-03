package vn.phuc.pscore.auction.order;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Objects;

/**
 * /order mở bảng đơn mua.
 * /order <item> mở bảng đơn với từ khóa tìm kiếm.
 */
public final class OrderCommand implements CommandExecutor {

    private final OrderMenuController controller;

    public OrderCommand(OrderMenuController controller) {
        this.controller = Objects.requireNonNull(
                controller,
                "controller"
        );
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        String query = args.length == 0
                ? ""
                : String.join(" ", args);

        controller.open(player, query);
        return true;
    }
}
