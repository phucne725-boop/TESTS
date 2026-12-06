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

        if (args != null
                && args.length > 0
                && args[0].equalsIgnoreCase("sell")) {

            if (args.length != 2) {
                player.sendMessage(
                        "§eCách dùng: §f/ah sell <giá>"
                );
                player.sendMessage(
                        "§7Ví dụ: §f/ah sell 100k"
                );
                return true;
            }

            menuController.sellHeldItem(player, args[1]);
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
