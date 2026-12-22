package vn.phuc.pscore.discord;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Objects;

/** Consumes the five-minute one-time code created from the Discord account menu. */
public final class DiscordLinkCommand implements CommandExecutor {

    private final DiscordBridgeFeatureModule bridge;

    public DiscordLinkCommand(DiscordBridgeFeatureModule bridge) {
        this.bridge = Objects.requireNonNull(bridge, "bridge");
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi trong game.");
            return true;
        }
        if (args.length != 1) {
            player.sendMessage("§eSử dụng: /link <mã nhận từ Discord>");
            return true;
        }

        try {
            var linked = bridge.getRepository().consumeLinkCode(
                    player.getUniqueId(),
                    player.getName(),
                    args[0]
            );
            if (linked.isEmpty()) {
                player.sendMessage("§cMã liên kết không đúng, đã hết hạn hoặc đã được sử dụng.");
                return true;
            }
            player.sendMessage("§aĐã liên kết tài khoản Minecraft với Discord thành công.");
            player.sendMessage("§7Bạn có thể mở lại menu Tài khoản trên Discord để kiểm tra trạng thái.");
        } catch (IllegalStateException exception) {
            player.sendMessage("§c" + safeMessage(exception));
        } catch (RuntimeException exception) {
            player.sendMessage("§cKhông thể liên kết lúc này. Vui lòng thử lại sau.");
        }
        return true;
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "Tài khoản đã được liên kết."
                : message;
    }
}
