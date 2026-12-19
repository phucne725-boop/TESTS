package vn.phuc.pscore.teleport;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Random teleport operations constrained to the player's active cluster. */
public final class RtpService {

    private final PSCore plugin;
    private final RtpWorldResolver worldResolver;
    private final RtpLocationFinder locationFinder;
    private final TeleportCountdownService countdownService;

    private final Map<UUID, Long> cooldownUntil =
            new HashMap<>();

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

    public boolean isWorldAvailable(
            Player player,
            World.Environment environment
    ) {
        return worldResolver.resolve(
                player,
                environment
        ).isPresent();
    }

    /** Compatibility overload; checks worlds currently available to online players. */
    public boolean isWorldAvailable(
            World.Environment environment
    ) {
        for (Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (isWorldAvailable(player, environment)) {
                return true;
            }
        }

        return false;
    }

    public boolean startTeleport(
            Player player,
            World.Environment environment
    ) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(environment);

        if (!player.isOnline() || player.isDead()) {
            return false;
        }

        if (isInCombat(player)) {
            player.sendMessage(
                    "§cBạn không thể dùng RTP khi đang trong combat."
            );
            playFailure(player);
            return false;
        }

        if (!checkCooldown(player)) {
            playFailure(player);
            return false;
        }

        if (countdownService.isPending(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn đã có một lượt dịch chuyển đang chờ."
            );
            playFailure(player);
            return false;
        }

        Optional<World> selectedWorld =
                worldResolver.resolve(player, environment);

        if (selectedWorld.isEmpty()) {
            player.sendMessage(
                    "§cThế giới bạn chọn đang tắt hoặc chưa sẵn sàng trong cụm này."
            );
            playFailure(player);
            return false;
        }

        World world = selectedWorld.get();

        Optional<Location> destination =
                locationFinder.findSafeLocation(
                        world,
                        worldResolver.getSearchRadius(world)
                );

        if (destination.isEmpty()) {
            player.sendMessage(
                    "§cKhông tìm được vị trí an toàn trong thế giới đã chọn."
            );
            playFailure(player);
            return false;
        }

        return startCountdown(
                player,
                destination.get(),
                world.getName()
        );
    }

    public boolean startRandomTeleport(Player player) {
        Objects.requireNonNull(player);

        if (!player.isOnline() || player.isDead()) {
            return false;
        }

        if (isInCombat(player) || !checkCooldown(player)) {
            playFailure(player);
            return false;
        }

        if (countdownService.isPending(player.getUniqueId())) {
            player.sendMessage(
                    "§cBạn đã có một lượt dịch chuyển đang chờ."
            );
            return false;
        }

        for (World world : worldResolver.resolve(player)) {
            Optional<Location> destination =
                    locationFinder.findSafeLocation(
                            world,
                            worldResolver.getSearchRadius(world)
                    );

            if (destination.isPresent()) {
                return startCountdown(
                        player,
                        destination.get(),
                        world.getName()
                );
            }
        }

        player.sendMessage(
                "§cKhông tìm được vị trí RTP an toàn trong cụm của bạn."
        );

        playFailure(player);
        return false;
    }

    private boolean startCountdown(
            Player player,
            Location destination,
            String worldName
    ) {
        int cooldownSeconds = Math.max(
                0,
                plugin.getConfigManager().getRtpCooldownSeconds()
        );

        Runnable applyCooldown = cooldownSeconds == 0
                ? null
                : () -> cooldownUntil.put(
                        player.getUniqueId(),
                        System.currentTimeMillis()
                                + cooldownSeconds * 1_000L
                );

        return countdownService.start(
                player,
                destination,
                "khu vực ngẫu nhiên tại " + worldName,
                applyCooldown
        );
    }

    public Optional<Location> findDeathDestination(
            Player player,
            World.Environment respawnEnvironment,
            boolean sameEnvironment,
            Location deathLocation
    ) {
        Optional<World> targetWorld =
                worldResolver.resolveDeathWorld(
                        player,
                        respawnEnvironment,
                        sameEnvironment
                );

        if (targetWorld.isEmpty()) {
            return Optional.empty();
        }

        World world = targetWorld.get();

        return locationFinder.findSafeLocation(
                world,
                worldResolver.getSearchRadius(world),
                deathLocation
        );
    }

    private boolean checkCooldown(Player player) {
        long remaining = getRemainingCooldownSeconds(
                player.getUniqueId()
        );

        if (remaining <= 0L) {
            return true;
        }

        player.sendMessage(
                "§cBạn cần chờ thêm §f"
                        + remaining
                        + " giây §ctrước khi dùng RTP."
        );

        return false;
    }

    private boolean isInCombat(Player player) {
        CombatTagListener combat =
                plugin.getFeature(CombatTagListener.class);

        return combat != null
                && combat.getCombatTagService().isTagged(
                        player.getUniqueId()
                );
    }

    private void playFailure(Player player) {
        plugin.getSoundService().play(
                player,
                SoundCue.FAILURE
        );
    }

    public long getRemainingCooldownSeconds(UUID playerId) {
        Objects.requireNonNull(playerId);

        Long expiry = cooldownUntil.get(playerId);

        if (expiry == null) {
            return 0L;
        }

        long remainingMillis =
                expiry - System.currentTimeMillis();

        if (remainingMillis <= 0L) {
            cooldownUntil.remove(playerId);
            return 0L;
        }

        return (remainingMillis + 999L) / 1_000L;
    }

    public void clearCooldown(UUID playerId) {
        cooldownUntil.remove(Objects.requireNonNull(playerId));
    }

    public void shutdown() {
        cooldownUntil.clear();
    }
}
