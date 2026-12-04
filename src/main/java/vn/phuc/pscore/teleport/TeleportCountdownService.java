package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class TeleportCountdownService {

    private final PSCore plugin;

    private final Map<UUID, PendingTeleport> pending =
            new HashMap<>();

    private final Map<UUID, BukkitTask> tasks =
            new HashMap<>();

    public TeleportCountdownService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
    }

    public boolean start(
            Player player,
            Location destination,
            String destinationName
    ) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(destination);
        Objects.requireNonNull(destinationName);

        if (!player.isOnline() || player.isDead()) {
            return false;
        }

        UUID playerId = player.getUniqueId();

        if (pending.containsKey(playerId)) {
            player.sendMessage(
                    "§cBạn đã có một lượt dịch chuyển đang chờ."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return false;
        }

        World world = destination.getWorld();

        if (world == null
                || Bukkit.getWorld(world.getUID()) == null) {
            player.sendMessage(
                    "§cKhông tìm thấy thế giới đích."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return false;
        }

        if (isInCombat(player)) {
            player.sendMessage(
                    "§cBạn không thể bắt đầu dịch chuyển khi đang combat."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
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
            return performTeleport(
                    player,
                    destination.clone(),
                    destinationName
            );
        }

        PendingTeleport state = new PendingTeleport(
                playerId,
                destination.clone(),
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

        plugin.getSoundService().play(
                player,
                SoundCue.GUI_CLICK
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

        if (isInCombat(player)) {
            cancel(
                    player,
                    "Bạn đã vào trạng thái chiến đấu."
            );
            return;
        }

        int remaining = state.tick();

        if (remaining <= 0) {
            Location destination = state.destination();
            String destinationName = state.destinationName();

            pending.remove(playerId);
            cancelTask(playerId);

            performTeleport(
                    player,
                    destination,
                    destinationName
            );
            return;
        }

        player.sendMessage(
                "§eDịch chuyển sau §f"
                        + remaining
                        + " giây§e..."
        );
    }

    private boolean performTeleport(
            Player player,
            Location destination,
            String destinationName
    ) {
        if (!player.isOnline() || player.isDead()) {
            return false;
        }

        World destinationWorld = destination.getWorld();

        if (destinationWorld == null
                || Bukkit.getWorld(destinationWorld.getUID()) == null) {
            player.sendMessage(
                    "§cKhông thể dịch chuyển: thế giới đích không tồn tại."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return false;
        }

        if (isInCombat(player)) {
            player.sendMessage(
                    "§cDịch chuyển đã bị hủy vì bạn đang combat."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return false;
        }

        boolean success = player.teleport(
                destination,
                PlayerTeleportEvent.TeleportCause.PLUGIN
        );

        if (!success) {
            player.sendMessage(
                    "§cDịch chuyển thất bại."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return false;
        }

        player.sendMessage(
                "§aDịch chuyển thành công!"
        );

        plugin.getSoundService().play(
                player,
                resolveSuccessCue(destinationName)
        );

        return true;
    }

    private SoundCue resolveSuccessCue(String destinationName) {
        String normalized = destinationName.toLowerCase(
                Locale.ROOT
        );

        if (normalized.contains("ngẫu nhiên")) {
            return SoundCue.RTP;
        }

        if (normalized.contains("nhà")) {
            return SoundCue.HOME;
        }

        return SoundCue.TELEPORT;
    }

    private boolean isInCombat(Player player) {
        CombatTagListener combat = plugin.getFeature(
                CombatTagListener.class
        );

        return combat != null
                && combat.getCombatTagService().isTagged(
                        player.getUniqueId()
                );
    }

    public boolean cancel(
            Player player,
            String reason
    ) {
        Objects.requireNonNull(player);

        boolean cancelled = cancel(player.getUniqueId());

        if (cancelled && reason != null && !reason.isBlank()) {
            player.sendMessage(
                    "§cĐã hủy dịch chuyển. " + reason
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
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
