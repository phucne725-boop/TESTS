package vn.phuc.pscore.staff;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.Objects;

/** Handles Owner-only /staffon and /staffoff. */
public final class StaffModeCommand implements CommandExecutor {

    private final PSCore plugin;
    private final StaffModeService service;
    private final StaffDamageService damageService;
    private final GhostStateService ghostStateService;
    private final boolean enable;

    public StaffModeCommand(
            PSCore plugin,
            StaffModeService service,
            StaffDamageService damageService,
            GhostStateService ghostStateService,
            boolean enable
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.service = Objects.requireNonNull(service, "service");
        this.damageService = Objects.requireNonNull(
                damageService,
                "damageService"
        );
        this.ghostStateService = Objects.requireNonNull(
                ghostStateService,
                "ghostStateService"
        );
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
                    "§cLệnh này chỉ dành cho Owner đang chơi trong server."
            );
            return true;
        }

        if (!service.isEligible(player)) {
            player.sendMessage(
                    "§cChỉ Owner (OP duy nhất) mới được dùng /staffon và /staffoff."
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

        if (!enable) {
            // Staff-only effects must not survive the Owner's Staff Mode session.
            damageService.clearAll();
            ghostStateService.restoreAll();
        }

        player.sendMessage(
                enable
                        ? "§aStaff Mode đã bật."
                        : "§eStaff Mode đã tắt; Ghost và sát thương đặc biệt đã được hủy, role Owner vẫn được giữ nguyên."
        );

        plugin.getSoundService().play(
                player,
                enable
                        ? SoundCue.SUCCESS
                        : SoundCue.GUI_CLICK
        );

        return true;
    }
}
