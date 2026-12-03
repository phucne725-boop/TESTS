package vn.phuc.pscore.help;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.Optional;

public final class HelpCommand implements CommandExecutor {

    private final HelpMenuController controller;

    public HelpCommand(HelpMenuController controller) {
        this.controller = Objects.requireNonNull(controller);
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
                    "§cLệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        if (args.length > 1) {
            player.sendMessage("§eSử dụng: /huongdan [chủ đề]");
            return true;
        }

        if (args.length == 0) {
            controller.open(player);
            return true;
        }

        Optional<HelpTopic> topic =
                HelpTopic.fromInput(args[0]);

        if (topic.isEmpty()) {
            player.sendMessage(
                    "§cKhông tìm thấy chủ đề hướng dẫn: §f" + args[0]
            );
            player.sendMessage(
                    "§7Các chủ đề: general, economy, shop, auction,"
                            + " teleport, settings, chat, history, staff."
            );
            return true;
        }

        controller.open(player, topic.get());
        return true;
    }
}
