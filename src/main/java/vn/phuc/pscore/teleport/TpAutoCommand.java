package vn.phuc.pscore.teleport;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.sound.SoundService;

public final class TpAutoCommand implements CommandExecutor {

    private final TeleportRequestManager requestManager;
    private final SoundService soundService;

    public TpAutoCommand(
            TeleportRequestManager requestManager,
            SoundService soundService
    ) {
        this.requestManager = requestManager;
        this.soundService = soundService;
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

        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /tpauto");
            return true;
        }

        boolean enabled = requestManager.toggleAutoAccept(player);

        player.sendMessage(
                enabled
                        ? "§aĐã bật TP Auto. Trạng thái hiện gần thanh đồ."
                        : "§eĐã tắt TP Auto. Trạng thái đã được ẩn."
        );

        soundService.play(
                player,
                enabled ? SoundCue.SUCCESS : SoundCue.GUI_CLICK
        );

        return true;
    }
}
