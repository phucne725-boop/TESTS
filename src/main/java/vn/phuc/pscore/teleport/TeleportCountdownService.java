package vn.phuc.pscore.teleport;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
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

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private final PSCore plugin;

    private final Map<UUID, PendingTeleport> pending =
            new HashMap<>();

    private final Map<UUID, BukkitTask> tasks =
            new HashMap<>();

    private final Map<UUID, Runnable> successCallbacks =
            new HashMap<>();

    public TeleportCountdownService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
    }

    public boolean start(
            Player player,
            Location destination,
            String destinationName
    ) {
        return start(player, destination, destinationName, null);
    }

    public boolean start(
            Player player,
            Location destination,
            String destinationName,
            Runnable onSuccess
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
            boolean success = performTeleport(
                    player,
                    destination.clone(),
                    destinationName
            );

            if (success) {
                runSuccessCallback(playerId, onSuccess);
            }

            return success;
        }

        PendingTeleport state = new PendingTeleport(
                playerId,
                destination.clone(),
                destinationName,
                seconds
        );

        pending.put(playerId, state);

        if (onSuccess != null) {
            successCallbacks.put(playerId, onSuccess);
        }

        player.sendMessage(
                "§eĐang dịch chuyển đến "
                        + destinationName
                        + " trong §f"
                        + seconds
                        + " giây§e. Đừng di chuyển!"
        );

        sendCountdownHud(player, seconds);

        plugin.getSoundService().play(
                player,
                SoundCue.TELEPORT_COUNTDOWN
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
            successCallbacks.remove(playerId);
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

            boolean success = performTeleport(
                    player,
                    destination,
                    destinationName
            );

            Runnable callback = successCallbacks.remove(playerId);

            if (success) {
                runSuccessCallback(playerId, callback);
            }

            return;
        }

        player.sendMessage(
                "§eDịch chuyển sau §f"
                        + remaining
                        + " giây§e..."
        );

        sendCountdownHud(player, remaining);

        plugin.getSoundService().play(
                player,
                SoundCue.TELEPORT_COUNTDOWN
        );
    }

    private void sendCountdownHud(
            Player player,
            int remainingSeconds
    ) {
        player.sendActionBar(
                LEGACY.deserialize(
                        "§eDịch chuyển sau §f"
                                + remainingSeconds
                                + "s"
                )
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
            player.sendMessage("§cDịch chuyển thất bại.");

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );

            return false;
        }

        player.sendActionBar(
                net.kyori.adventure.text.Component.empty()
        );

        player.sendMessage("§aDịch chuyển thành công!");

        plugin.getSoundService().play(
                player,
                resolveSuccessCue(destinationName)
        );

        return true;
    }

    private void runSuccessCallback(
            UUID playerId,
            Runnable callback
    ) {
        if (callback == null) {
            return;
        }

        try {
            callback.run();
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Teleport success callback failed for "
                            + playerId + ": " + exception.getMessage()
            );
        }
    }

    private SoundCue resolveSuccessCue(String destinationName) {
        String normalized = destinationName.toLowerCase(Locale.ROOT);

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

        successCallbacks.remove(playerId);
        cancelTask(playerId);

        if (removed != null) {
            Player player = Bukkit.getPlayer(playerId);

            if (player != null && player.isOnline()) {
                player.sendActionBar(
                        net.kyori.adventure.text.Component.empty()
                );
            }
        }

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
        successCallbacks.clear();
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
