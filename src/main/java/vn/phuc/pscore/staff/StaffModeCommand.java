package vn.phuc.pscore.staff;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.Objects;

/** Handles /staffon and /staffoff without changing the player's assigned role. */
public final class StaffModeCommand implements CommandExecutor {

    private final PSCore plugin;
    private final StaffModeService service;
    private final boolean enable;

    public StaffModeCommand(
            PSCore plugin,
            StaffModeService service,
            boolean enable
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.service = Objects.requireNonNull(service, "service");
        this.enable = enable;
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

        if (args.length != 0) {
            player.sendMessage(
                    enable
                            ? "§eSử dụng: /staffon"
                            : "§eSử dụng: /staffoff"
            );
            return true;
        }

        if (enable && !service.isEligible(player)) {
            player.sendMessage(
                    "§cBạn không có role hoặc quyền Staff để bật Staff Mode."
            );
            return true;
        }

        // A player who lost their role while online may still turn the mode off.
        if (!enable
                && !service.isEligible(player)
                && !service.isEnabled(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn không có quyền sử dụng Staff Mode."
            );
            return true;
        }

        boolean changed = enable
                ? service.enable(player)
                : service.disable(player);

        if (!changed) {
            player.sendMessage(
                    enable
                            ? "§eStaff Mode của bạn đang bật."
                            : "§eStaff Mode của bạn đang tắt."
            );
            return true;
        }

        player.sendMessage(
                enable
                        ? "§aStaff Mode đã bật. Các quyền Staff được mở theo role và permission của bạn."
                        : "§eStaff Mode đã tắt. Quyền Staff trong game đã bị khóa; role vẫn được giữ nguyên."
        );

        plugin.getSoundService().play(
                player,
                enable ? SoundCue.SUCCESS : SoundCue.GUI_CLICK
        );

        return true;
    }
}
