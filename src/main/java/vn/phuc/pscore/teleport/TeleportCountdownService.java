package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class TeleportCountdownService {

    private final PSCore plugin;

    private final Map<UUID, PendingTeleport> pending = new HashMap<>();
    private final Map<UUID, BukkitTask> tasks = new HashMap<>();

    public TeleportCountdownService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
    }

    /**
     * Starts a configurable delayed teleport.
     *
     * @return false when the player already has a pending teleport.
     */
    public boolean start(
            Player player,
            Location destination,
            String destinationName
    ) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(destination);
        Objects.requireNonNull(destinationName);

        UUID playerId = player.getUniqueId();

        if (pending.containsKey(playerId)) {
            player.sendMessage(
                    "§cBạn đã có một lượt dịch chuyển đang chờ."
            );
            return false;
        }

        World world = destination.getWorld();
        if (world == null) {
            player.sendMessage(
                    "§cKhông tìm thấy thế giới đích."
            );
            return false;
        }

        int seconds = Math.max(
                0,
                plugin.getConfig().getInt(
                        "teleport.countdown-seconds",
                        5
                )
        );

        if (seconds == 0) {
            performTeleport(player, destination);
            return true;
        }

        PendingTeleport state = new PendingTeleport(
                playerId,
                destination,
                destinationName,
                seconds
        );

        pending.put(playerId, state);

        player.sendMessage(
                "§eĐang dịch chuyển đến "
                        + destinationName
                        + " trong §f"
                        + seconds
                        + " giây§e. Đừng di chuyển!"
        );

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> tick(playerId),
                20L,
                20L
        );

        tasks.put(playerId, task);
        return true;
    }

    private void tick(UUID playerId) {
        PendingTeleport state = pending.get(playerId);

        if (state == null) {
            cancelTask(playerId);
            return;
        }

        Player player = Bukkit.getPlayer(playerId);

        if (player == null || !player.isOnline()) {
            cancel(playerId);
            return;
        }

        int remaining = state.tick();

        if (remaining <= 0) {
            Location destination = state.destination();

            pending.remove(playerId);
            cancelTask(playerId);

            performTeleport(player, destination);
            return;
        }

        player.sendMessage(
                "§eDịch chuyển sau §f"
                        + remaining
                        + " giây§e..."
        );
    }

    private void performTeleport(
            Player player,
            Location destination
    ) {
        if (!player.isOnline()) {
            return;
        }

        if (destination.getWorld() == null) {
            player.sendMessage(
                    "§cKhông thể dịch chuyển: thế giới đích không tồn tại."
            );
            return;
        }

        boolean success = player.teleport(
                destination,
                PlayerTeleportEvent.TeleportCause.PLUGIN
        );

        if (success) {
            player.sendMessage(
                    "§aDịch chuyển thành công!"
            );
        } else {
            player.sendMessage(
                    "§cDịch chuyển thất bại."
            );
        }
    }

    public boolean cancel(Player player, String reason) {
        Objects.requireNonNull(player);

        boolean cancelled = cancel(player.getUniqueId());

        if (cancelled && reason != null && !reason.isBlank()) {
            player.sendMessage("§cĐã hủy dịch chuyển. " + reason);
        }

        return cancelled;
    }

    public boolean cancel(UUID playerId) {
        Objects.requireNonNull(playerId);

        PendingTeleport removed = pending.remove(playerId);
        cancelTask(playerId);

        return removed != null;
    }

    public boolean isPending(UUID playerId) {
        return pending.containsKey(
                Objects.requireNonNull(playerId)
        );
    }

    public void cancelAll() {
        for (BukkitTask task : tasks.values()) {
            task.cancel();
        }

        tasks.clear();
        pending.clear();
    }

    private void cancelTask(UUID playerId) {
        BukkitTask task = tasks.remove(playerId);

        if (task != null) {
            task.cancel();
        }
    }

    public void shutdown() {
        cancelAll();
    }
          }
