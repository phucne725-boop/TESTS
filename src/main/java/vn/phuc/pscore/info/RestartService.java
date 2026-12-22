package vn.phuc.pscore.info;

import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.discord.DiscordBridgeFeatureModule;

import java.util.Objects;

/** Announces a five-minute warning and invokes the host restart command. */
public final class RestartService {

    private static final int COUNTDOWN_SECONDS = 300;

    private final PSCore plugin;

    private BukkitTask task;
    private int remainingSeconds;

    public RestartService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    public boolean startCountdown() {
        if (task != null) {
            return false;
        }

        remainingSeconds = COUNTDOWN_SECONDS;

        DiscordBridgeFeatureModule discord = plugin.getFeature(DiscordBridgeFeatureModule.class);
        if (discord != null) {
            discord.notifyMaintenanceScheduled();
        }

        Bukkit.broadcastMessage(
                "§c§lPS-SMP §8» §eMáy chủ sẽ khởi động lại sau 5 phút."
        );

        task = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::tick,
                20L,
                20L
        );

        return true;
    }

    public boolean isScheduled() {
        return task != null;
    }

    public int getRemainingSeconds() {
        return remainingSeconds;
    }

    private void tick() {
        if (remainingSeconds <= 0) {
            finishRestart();
            return;
        }

        remainingSeconds--;

        if (remainingSeconds == 0) {
            Bukkit.broadcastMessage(
                    "§cMáy chủ đang khởi động lại..."
            );

            finishRestart();
            return;
        }

        if (remainingSeconds <= 10 || remainingSeconds % 60 == 0) {
            Bukkit.broadcastMessage(
                    "§c§lPS-SMP §8» §eKhởi động lại sau §f"
                            + formatTime(remainingSeconds)
                            + "§e."
            );
        }
    }

    private String formatTime(int seconds) {
        if (seconds >= 60 && seconds % 60 == 0) {
            return (seconds / 60) + " phút";
        }

        return seconds + " giây";
    }

    private void finishRestart() {
        if (task != null) {
            task.cancel();
            task = null;
        }

        boolean dispatched = Bukkit.dispatchCommand(
                Bukkit.getConsoleSender(),
                "restart"
        );

        if (!dispatched) {
            Bukkit.shutdown();
        }
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
