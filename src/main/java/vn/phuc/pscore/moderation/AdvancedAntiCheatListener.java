package vn.phuc.pscore.moderation;

import org.bukkit.Material;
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

/** Additional conservative Bukkit-level checks. These checks only create evidence. */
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

        if (samples.size() >= suspects.getInt(
                "sus.detection.autoclicker.swings-per-second",
                24
        ) && now - lastClickReport.getOrDefault(
                player.getUniqueId(),
                0L
        ) >= 10_000L) {

            suspects.report(
                    player,
                    "Tốc độ click bất thường",
                    "Ghi nhận " + samples.size()
                            + " lần vung tay trong 1 giây; "
                            + "cần Staff kiểm tra thêm.",
                    3
            );

            lastClickReport.put(
                    player.getUniqueId(),
                    now
            );
        }
    }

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

        var placed = event.getBlockPlaced();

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

        if (samples.size() >= suspects.getInt(
                "sus.detection.scaffold.placements-per-window",
                7
        ) && now - lastScaffoldReport.getOrDefault(
                id,
                0L
        ) >= 15_000L) {

            suspects.report(
                    player,
                    "Đặt block dưới chân bất thường",
                    samples.size()
                            + " lần đặt block gần vị trí chân "
                            + "khi đang ở trên không trong 5 giây.",
                    3
            );

            lastScaffoldReport.put(id, now);
            samples.clear();
        }
    }

    /**
     * Uses ore-to-terrain mining ratio, not adjacent solid blocks
     * (which are normal underground).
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

        if (!isMiningTerrain(type) && !isOre(type)) {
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

        if (isOre(type)) {
            window.ores++;
        } else {
            window.terrainBlocks++;
        }

        int minimumOres = suspects.getInt(
                "sus.detection.xray.minimum-ores",
                8
        );

        int minimumBlocks = suspects.getInt(
                "sus.detection.xray.minimum-blocks",
                40
        );

        double minimumRatio = suspects.getDouble(
                "sus.detection.xray.ore-ratio",
                0.18
        );

        int total = window.ores + window.terrainBlocks;

        double ratio = total == 0
                ? 0.0
                : (double) window.ores / total;

        if (window.ores >= minimumOres
                && window.terrainBlocks >= minimumBlocks
                && ratio >= minimumRatio
                && now - lastXrayReport.getOrDefault(id, 0L)
                >= 10L * 60L * 1_000L) {

            suspects.report(
                    player,
                    "Tỷ lệ khai thác quặng bất thường",
                    window.ores + " quặng / " + window.terrainBlocks
                            + " block địa hình trong 10 phút ("
                            + String.format(
                                    java.util.Locale.ROOT,
                                    "%.1f%%",
                                    ratio * 100
                            )
                            + "). Đây chỉ là dấu hiệu cần kiểm tra, "
                            + "không kết luận X-ray.",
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
        return material.name().endsWith("_ORE")
                || material == Material.ANCIENT_DEBRIS;
    }

    private boolean isMiningTerrain(Material material) {
        return switch (material) {
            case STONE, DEEPSLATE, TUFF, GRANITE, DIORITE, ANDESITE,
                    CALCITE, NETHERRACK, END_STONE, BLACKSTONE,
                    BASALT, SOUL_SAND, SOUL_SOIL -> true;

            default -> false;
        };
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
        private int ores;
        private int terrainBlocks;

        private OreWindow(long startedAt) {
            reset(startedAt);
        }

        private void reset(long now) {
            startedAt = now;
            ores = 0;
            terrainBlocks = 0;
        }
    }
            }
