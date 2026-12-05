
package vn.phuc.pscore.auction;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Objects;

public final class AuctionCommand implements CommandExecutor {

    private static final int MAX_SEARCH_LENGTH = 64;

    private final AuctionMenuController menuController;

    public AuctionCommand(AuctionMenuController menuController) {
        this.menuController = Objects.requireNonNull(
                menuController,
                "menuController"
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
            sender.sendMessage(
                    "Lệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        String query = args == null || args.length == 0
                ? ""
                : String.join(" ", args).trim();

        if (query.length() > MAX_SEARCH_LENGTH) {
            player.sendMessage(
                    "§cTừ khóa tìm kiếm không được dài quá "
                            + MAX_SEARCH_LENGTH + " ký tự."
            );
            return true;
        }

        menuController.open(player, query);
        return true;
    }
}
