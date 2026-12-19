package vn.phuc.pscore.cluster;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.teleport.CombatTagListener;
import vn.phuc.pscore.teleport.TeleportListener;
import vn.phuc.pscore.sound.SoundCue;

import java.util.Objects;

/** Safely switches between the isolated ECO and SURVIVAL player states. */
public final class ModeCommand implements CommandExecutor {

    private final PSCore plugin;
    private final ClusterFeatureModule clusters;

    public ModeCommand(PSCore plugin, ClusterFeatureModule clusters) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.clusters = Objects.requireNonNull(clusters, "clusters");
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
            player.sendMessage("§eSử dụng: /mode");
            return true;
        }

        ClusterId current = clusters.getCluster(player).orElse(null);

        if (current == null) {
            player.sendMessage(
                    "§cBạn cần đăng nhập và chọn cụm trước khi dùng /mode."
            );
            return true;
        }

        ClusterId destination = current == ClusterId.ECO
                ? ClusterId.SURVIVAL
                : ClusterId.ECO;

        CombatTagListener combat =
                plugin.getFeature(CombatTagListener.class);

        if (combat != null
                && combat.getCombatTagService().isTagged(player.getUniqueId())) {

            player.sendMessage(
                    "§cBạn không thể chuyển cụm khi đang Combat."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );

            return true;
        }

        TeleportListener teleport =
                plugin.getFeature(TeleportListener.class);

        if (teleport == null) {
            player.sendMessage(
                    "§cHệ thống đếm ngược dịch chuyển chưa sẵn sàng."
            );
            return true;
        }

        if (teleport.getCountdownService().isPending(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn đang có một lượt dịch chuyển chờ xử lý."
            );
            return true;
        }

        Location holdLocation = player.getLocation().clone();

        boolean started = teleport.getCountdownService().start(
                player,
                holdLocation,
                "chuyển sang " + destination.serverName(),
                () -> {
                    if (!player.isOnline()) {
                        return;
                    }

                    if (clusters.getCluster(player).orElse(null) != current) {
                        player.sendMessage(
                                "§cCụm của bạn đã thay đổi; thao tác /mode đã bị hủy."
                        );
                        return;
                    }

                    if (!clusters.switchCluster(player, destination)) {
                        player.sendMessage(
                                "§cChuyển cụm không thành công."
                        );
                    }
                }
        );

        if (!started) {
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }

        return true;
    }
}
