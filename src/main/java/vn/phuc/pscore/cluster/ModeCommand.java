package vn.phuc.pscore.cluster;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.teleport.CombatTagListener;
import vn.phuc.pscore.teleport.TeleportListener;

import java.util.Objects;

/** Switches an authenticated player between isolated clusters from that cluster's Spawn only. */
public final class ModeCommand implements CommandExecutor {

    private static final double SPAWN_RADIUS_SQUARED = 100.0;
    private static final double MAX_SPAWN_VERTICAL_DISTANCE = 6.0;

    private final PSCore plugin;
    private final ClusterFeatureModule clusters;

    public ModeCommand(PSCore plugin, ClusterFeatureModule clusters) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.clusters = Objects.requireNonNull(clusters, "clusters");
        Bukkit.getPluginManager().registerEvents(
                new ClusterCommandPolicy(plugin, clusters),
                plugin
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

        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /mode");
            return true;
        }

        ClusterId current = clusters.getCluster(player).orElse(null);
        if (current == null) {
            player.sendMessage("§cBạn cần đăng nhập và chọn cụm trước khi dùng /mode.");
            return true;
        }

        if (!isAtCurrentSpawn(player, current)) {
            player.sendMessage(
                    "§cBạn phải về đúng Spawn của cụm §f" + current.serverName()
                            + " §ctrước khi dùng /mode."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        CombatTagListener combat = plugin.getFeature(CombatTagListener.class);
        if (combat != null
                && combat.getCombatTagService().isTagged(player.getUniqueId())) {
            player.sendMessage("§cBạn không thể chuyển cụm khi đang Combat.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        TeleportListener teleport = plugin.getFeature(TeleportListener.class);
        if (teleport == null) {
            player.sendMessage("§cHệ thống đếm ngược dịch chuyển chưa sẵn sàng.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        if (teleport.getCountdownService().isPending(player.getUniqueId())) {
            player.sendMessage("§cBạn đang có một lượt dịch chuyển chờ xử lý.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        ClusterId destination = current == ClusterId.ECO
                ? ClusterId.SURVIVAL
                : ClusterId.ECO;
        Location origin = player.getLocation().clone();

        boolean started = teleport.getCountdownService().start(
                player,
                origin,
                "chuyển sang " + destination.serverName(),
                () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (clusters.getCluster(player).orElse(null) != current) {
                        player.sendMessage("§cCụm của bạn đã thay đổi; thao tác /mode bị hủy.");
                        return;
                    }
                    if (!isAtCurrentSpawn(player, current)) {
                        player.sendMessage("§cBạn phải đứng tại Spawn hiện tại để chuyển cụm.");
                        plugin.getSoundService().play(player, SoundCue.FAILURE);
                        return;
                    }
                    if (!clusters.switchCluster(player, destination)) {
                        plugin.getSoundService().play(player, SoundCue.FAILURE);
                    }
                }
        );

        if (!started) {
            plugin.getSoundService().play(player, SoundCue.FAILURE);
        }
        return true;
    }

    private boolean isAtCurrentSpawn(Player player, ClusterId cluster) {
        World spawnWorld = clusters.getSpawnWorld(cluster);
        Location spawn = clusters.getSpawnLocation(cluster);
        Location current = player.getLocation();

        if (spawnWorld == null || spawn.getWorld() == null
                || !player.getWorld().getUID().equals(spawnWorld.getUID())
                || !current.getWorld().getUID().equals(spawn.getWorld().getUID())) {
            return false;
        }

        double dx = current.getX() - spawn.getX();
        double dz = current.getZ() - spawn.getZ();
        double dy = Math.abs(current.getY() - spawn.getY());
        return dx * dx + dz * dz <= SPAWN_RADIUS_SQUARED
                && dy <= MAX_SPAWN_VERTICAL_DISTANCE;
    }
}
