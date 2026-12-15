package vn.phuc.pscore.moderation;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Additional conservative Bukkit-level checks.
 * These checks only create evidence and never ban players.
 */
public final class AdvancedAntiCheatListener implements Listener {

    private static final long WINDOW_MILLIS = 5_000L;

    private final SuspectService suspects;

    private final Map<UUID, Deque<Long>> swings = new HashMap<>();
    private final Map<UUID, Deque<Long>> scaffoldPlaces = new HashMap<>();
    private final Map<UUID, OreWindow> oreWindows = new HashMap<>();

    private final Map<UUID, Long> lastClickReport = new HashMap<>();
    private final Map<UUID, Long> lastScaffoldReport = new HashMap<>();
    private final Map<UUID, Long> lastXrayReport = new HashMap<>();

    public AdvancedAntiCheatListener(SuspectService suspects) {
        this.suspects = suspects;
    }

    /**
     * Counts arm swings.
     * Sustained extreme CPS is sent to /sus for review.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAnimation(PlayerAnimationEvent event) {
        Player player = event.getPlayer();

        if (suspects.isExempt(player) || !isSurvival(player)) {
            return;
        }

        long now = System.currentTimeMillis();

        Deque<Long> samples = swings.computeIfAbsent(
                player.getUniqueId(),
                ignored -> new ArrayDeque<>()
        );

        samples.addLast(now);
        prune(samples, now, 1_000L);

        int threshold = suspects.getInt(
                "sus.detection.autoclicker.swings-per-second",
                24
        );

        if (samples.size() >= threshold
                && now - lastClickReport.getOrDefault(
                        player.getUniqueId(), 0L
                ) >= 10_000L) {

            suspects.report(
                    player,
                    "Tốc độ click bất thường",
                    "Ghi nhận " + samples.size()
                            + " lần vung tay trong 1 giây; cần Staff kiểm tra thêm.",
                    3
            );

            lastClickReport.put(player.getUniqueId(), now);
        }
    }

    /**
     * Detects repeated block placement directly below
     * an airborne player.
     */
    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();

        if (suspects.isExempt(player)
                || !isSurvival(player)
                || player.isFlying()
                || player.isGliding()
                || player.isInsideVehicle()
                || player.isSwimming()
                || player.isInWater()
                || player.isInLava()) {
            return;
        }

        Block placed = event.getBlockPlaced();

        int feetY = player.getLocation().getBlockY();

        boolean underFeet =
                placed.getWorld().equals(player.getWorld())
                        && placed.getY() <= feetY - 1
                        && placed.getY() >= feetY - 2
                        && Math.abs(
                                placed.getX()
                                        - player.getLocation().getBlockX()
                        ) <= 1
                        && Math.abs(
                                placed.getZ()
                                        - player.getLocation().getBlockZ()
                        ) <= 1;

        if (!underFeet || player.isOnGround()) {
            return;
        }

        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();

        Deque<Long> samples = scaffoldPlaces.computeIfAbsent(
                id,
                ignored -> new ArrayDeque<>()
        );

        samples.addLast(now);
        prune(samples, now, WINDOW_MILLIS);

        int threshold = suspects.getInt(
                "sus.detection.scaffold.placements-per-window",
                7
        );

        if (samples.size() >= threshold
                && now - lastScaffoldReport.getOrDefault(id, 0L)
                >= 15_000L) {

            suspects.report(
                    player,
                    "Đặt block dưới chân bất thường",
                    samples.size()
                            + " lần đặt block gần vị trí chân khi đang ở trên không trong 5 giây.",
                    3
            );

            lastScaffoldReport.put(id, now);
            samples.clear();
        }
    }

    /**
     * Tracks ore mining patterns.
     *
     * Hidden-ore ratios are only a suspicion signal.
     * Legitimate branch mining and cave layouts can produce
     * similar patterns.
     */
    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onOreBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();

        if (suspects.isExempt(player) || !isSurvival(player)) {
            return;
        }

        Material type = event.getBlock().getType();

        if (!isOre(type)) {
            return;
        }

        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();

        OreWindow window = oreWindows.computeIfAbsent(
                id,
                ignored -> new OreWindow(now)
        );

        if (now - window.startedAt > 10L * 60L * 1_000L) {
            window.reset(now);
        }

        window.totalOres++;

        if (isMostlyHidden(event.getBlock())) {
            window.hiddenOres++;
        }

        int minimum = suspects.getInt(
                "sus.detection.xray.minimum-ores",
                10
        );

        double ratio = suspects.getDouble(
                "sus.detection.xray.hidden-ratio",
                0.85
        );

        long lastReport = lastXrayReport.getOrDefault(id, 0L);

        if (window.totalOres >= minimum
                && (double) window.hiddenOres / window.totalOres >= ratio
                && now - lastReport >= 10L * 60L * 1_000L) {

            suspects.report(
                    player,
                    "Mẫu hình khai thác quặng đáng ngờ",
                    window.hiddenOres + "/" + window.totalOres
                            + " quặng được đào khi phần lớn mặt xung quanh bị che khuất; đây không phải kết luận X-ray.",
                    4
            );

            lastXrayReport.put(id, now);
            window.reset(now);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();

        swings.remove(id);
        scaffoldPlaces.remove(id);
        oreWindows.remove(id);

        lastClickReport.remove(id);
        lastScaffoldReport.remove(id);
        lastXrayReport.remove(id);
    }

    public void resetSamples() {
        swings.clear();
        scaffoldPlaces.clear();
        oreWindows.clear();

        lastClickReport.clear();
        lastScaffoldReport.clear();
        lastXrayReport.clear();
    }

    private boolean isSurvival(Player player) {
        return player.getGameMode()
                == org.bukkit.GameMode.SURVIVAL
                || player.getGameMode()
                == org.bukkit.GameMode.ADVENTURE;
    }

    private boolean isOre(Material material) {
        String name = material.name();

        return name.endsWith("_ORE")
                || material == Material.ANCIENT_DEBRIS;
    }

    private boolean isMostlyHidden(Block ore) {
        int blocked = 0;

        Block[] neighbors = {
                ore.getRelative(1, 0, 0),
                ore.getRelative(-1, 0, 0),
                ore.getRelative(0, 1, 0),
                ore.getRelative(0, -1, 0),
                ore.getRelative(0, 0, 1),
                ore.getRelative(0, 0, -1)
        };

        for (Block neighbor : neighbors) {
            if (!neighbor.isPassable()) {
                blocked++;
            }
        }

        return blocked >= 5;
    }

    private void prune(
            Deque<Long> samples,
            long now,
            long windowMillis
    ) {
        while (!samples.isEmpty()
                && now - samples.peekFirst() > windowMillis) {
            samples.removeFirst();
        }
    }

    private static final class OreWindow {

        private long startedAt;
        private int totalOres;
        private int hiddenOres;

        private OreWindow(long startedAt) {
            reset(startedAt);
        }

        private void reset(long now) {
            startedAt = now;
            totalOres = 0;
            hiddenOres = 0;
        }
    }
              }
