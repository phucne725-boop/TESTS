package vn.phuc.pscore.teleport;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class RtpService {

    private final PSCore plugin;
    private final RtpWorldResolver worldResolver;
    private final RtpLocationFinder locationFinder;
    private final TeleportCountdownService countdownService;

    private final Map<UUID, Long> cooldownUntil = new HashMap<>();

    public RtpService(
            PSCore plugin,
            RtpWorldResolver worldResolver,
            RtpLocationFinder locationFinder,
            TeleportCountdownService countdownService
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.worldResolver = Objects.requireNonNull(worldResolver);
        this.locationFinder = Objects.requireNonNull(locationFinder);
        this.countdownService = Objects.requireNonNull(countdownService);
    }

    public boolean startRandomTeleport(Player player) {
        Objects.requireNonNull(player);

        UUID playerId = player.getUniqueId();
        long now = System.currentTimeMillis();

        Long expiry = cooldownUntil.get(playerId);

        if (expiry != null && expiry > now) {
            long remainingSeconds = (expiry - now + 999L) / 1000L;

            player.sendMessage(
                    "§cBạn cần chờ thêm §f"
                            + remainingSeconds
                            + " giây §ctrước khi dùng RTP."
            );
            return false;
        }

        cooldownUntil.remove(playerId);

        List<World> worlds = new ArrayList<>(
                worldResolver.resolve()
        );

        if (worlds.isEmpty()) {
            player.sendMessage(
                    "§cKhông tìm thấy thế giới RTP nào đang được tải."
            );
            player.sendMessage(
                    "§7Hãy kiểm tra cấu hình teleport.rtp-worlds."
            );
            return false;
        }

        Collections.shuffle(
                worlds,
                ThreadLocalRandom.current()
        );

        for (World world : worlds) {
            Optional<Location> destination =
                    locationFinder.findSafeLocation(world);

            if (destination.isEmpty()) {
                continue;
            }

            boolean started = countdownService.start(
                    player,
                    destination.get(),
                    "khu vực ngẫu nhiên tại " + world.getName()
            );

            if (!started) {
                return false;
            }

            int cooldownSeconds = Math.max(
                    0,
                    plugin.getConfigManager().getRtpCooldownSeconds()
            );

            if (cooldownSeconds > 0) {
                cooldownUntil.put(
                        playerId,
                        System.currentTimeMillis()
                                + cooldownSeconds * 1000L
                );
            }

            return true;
        }

        player.sendMessage(
                "§cKhông tìm được vị trí an toàn. "
                        + "Vui lòng thử lại sau."
        );
        return false;
    }

    public long getRemainingCooldownSeconds(UUID playerId) {
        Objects.requireNonNull(playerId);

        Long expiry = cooldownUntil.get(playerId);

        if (expiry == null) {
            return 0L;
        }

        long remainingMillis = expiry - System.currentTimeMillis();

        if (remainingMillis <= 0L) {
            cooldownUntil.remove(playerId);
            return 0L;
        }

        return (remainingMillis + 999L) / 1000L;
    }

    public void clearCooldown(UUID playerId) {
        cooldownUntil.remove(
                Objects.requireNonNull(playerId)
        );
    }

    public void shutdown() {
        cooldownUntil.clear();
    }
                                        }
