package vn.phuc.pscore.auction;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Objects;

/** Lệnh /ah và tìm kiếm nhanh bằng /ah <từ khóa>. */
public final class AuctionCommand implements CommandExecutor {

    private final AuctionMenuController menuController;

    public AuctionCommand(AuctionMenuController menuController) {
        this.menuController = Objects.requireNonNull(menuController);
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

        String query = args.length == 0 ? "" : String.join(" ", args);
        menuController.open(player, query);
        return true;
    }
}
