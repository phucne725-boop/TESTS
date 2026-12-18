package vn.phuc.pscore.moderation;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import vn.phuc.pscore.tool.SpecialToolExpiryGuard;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Conservative heuristics for movement, flight, mining and melee reach.
 */
public final class SuspectDetectionListener implements Listener {

    private final SuspectService suspects;

    private final Map<UUID, MovementSample> movement =
            new HashMap<>();

    private final Map<UUID, Deque<Long>> mining =
            new HashMap<>();

    private final Map<UUID, Integer> reachViolations =
            new HashMap<>();

    private final Map<UUID, Long> hoverSince =
            new HashMap<>();

    private final Map<UUID, Long> lastHoverReport =
            new HashMap<>();

    /** Grace period after server/plugin teleports so teleport displacement is never scored as movement. */
    private final Map<UUID, Long> trustedTeleportUntil =
            new HashMap<>();

    private static final long TRUSTED_TELEPORT_GRACE_MILLIS = 2_000L;

    public SuspectDetectionListener(SuspectService suspects) {
        this.suspects = suspects;
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();

        if (suspects.isExempt(player)) {
            resetMovement(player.getUniqueId());
            return;
        }

        Location from = event.getFrom();
        Location to = event.getTo();

        UUID playerId = player.getUniqueId();
        if (event instanceof PlayerTeleportEvent) {
            // Bukkit reports a plugin teleport as a PlayerMoveEvent subtype.
            // Reset all short-window samples and grant a brief post-teleport grace.
            trustedTeleportUntil.put(
                    playerId,
                    System.currentTimeMillis() + TRUSTED_TELEPORT_GRACE_MILLIS
            );
            resetMovement(playerId);
            mining.remove(playerId);
            reachViolations.remove(playerId);
            return;
        }

        if (to == null || !from.getWorld().equals(to.getWorld())) {
            resetMovement(playerId);
            return;
        }

        long graceUntil = trustedTeleportUntil.getOrDefault(playerId, 0L);
        if (System.currentTimeMillis() < graceUntil) {
            movement.put(
                    playerId,
                    new MovementSample(to.clone(), System.nanoTime())
            );
            hoverSince.remove(playerId);
            return;
        }
        if (graceUntil != 0L) {
            trustedTeleportUntil.remove(playerId);
            movement.put(
                    playerId,
                    new MovementSample(to.clone(), System.nanoTime())
            );
            hoverSince.remove(playerId);
            return;
        }

        if (!isMovementEligible(player)) {
            resetMovement(player.getUniqueId());
            return;
        }

        long now = System.nanoTime();

        MovementSample previous =
                movement.get(player.getUniqueId());

        if (previous == null) {
            movement.put(
                    player.getUniqueId(),
                    new MovementSample(to.clone(), now)
            );
            return;
        }

        long elapsedNanos =
                now - previous.sampledAtNanos;

        if (elapsedNanos >= 100_000_000L) {
            double distance =
                    horizontalDistance(previous.location, to);

            double seconds =
                    elapsedNanos / 1_000_000_000.0;

            double speed =
                    seconds <= 0 ? 0 : distance / seconds;

            double threshold =
                    adjustedSpeedThreshold(player);

            if (speed > threshold) {
                previous.speedViolations++;
            } else {
                previous.speedViolations =
                        Math.max(
                                0,
                                previous.speedViolations - 1
                        );
            }

            int required = Math.max(
                    2,
                    suspects.getInt(
                            "sus.detection.speed.violations-to-flag",
                            4
                    )
            );

            if (previous.speedViolations >= required) {
                suspects.report(
                        player,
                        "Di chuyển nhanh bất thường",
                        String.format(
                                java.util.Locale.ROOT,
                                "Tốc độ đo được %.1f block/giây",
                                speed
                        ),
                        3
                );

                previous.speedViolations = required / 2;
            }

            previous.location = to.clone();
            previous.sampledAtNanos = now;
        }

        detectHover(player, from, to);
    }

    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onIllegalFlight(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();

        if (suspects.isExempt(player)) {
            return;
        }

        if (event.isFlying()
                && player.getGameMode() != GameMode.CREATIVE
                && player.getGameMode() != GameMode.SPECTATOR
                && !player.getAllowFlight()) {

            event.setCancelled(true);

            suspects.report(
                    player,
                    "Bật bay trái phép",
                    "Yêu cầu chuyển sang trạng thái bay khi không có quyền bay",
                    5
            );
        }
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();

        if (suspects.isExempt(player)) {
            return;
        }

        if (player.getGameMode() != GameMode.SURVIVAL
                && player.getGameMode() != GameMode.ADVENTURE) {
            return;
        }

        if (SpecialToolExpiryGuard.isSpecialTool(
                player.getInventory().getItemInMainHand()
        )) {
            // PS-SMP special pickaxes can legitimately break several blocks.
            return;
        }

        Material material = event.getBlock().getType();

        double hardness;

        try {
            hardness = material.getHardness();
        } catch (RuntimeException ignored) {
            return;
        }

        if (hardness < suspects.getDouble(
                "sus.detection.mining.minimum-hardness",
                1.5
        )) {
            return;
        }

        long now = System.currentTimeMillis();

        Deque<Long> times = mining.computeIfAbsent(
                player.getUniqueId(),
                ignored -> new ArrayDeque<>()
        );

        times.addLast(now);

        while (!times.isEmpty()
                && now - times.peekFirst() > 2_000L) {
            times.removeFirst();
        }

        int threshold = Math.max(
                4,
                suspects.getInt(
                        "sus.detection.mining.blocks-per-two-seconds",
                        42
                )
        );

        if (times.size() >= threshold) {
            suspects.report(
                    player,
                    "Đào block quá nhanh",
                    times.size()
                            + " block có độ cứng cao trong 2 giây",
                    4
            );

            times.clear();
        }
    }

    @EventHandler(
            priority = EventPriority.MONITOR,
            ignoreCancelled = true
    )
    public void onMeleeReach(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)
                || suspects.isExempt(attacker)) {
            return;
        }

        Entity target = event.getEntity();

        if (!(target instanceof Player)) {
            return;
        }

        if (attacker.getGameMode() != GameMode.SURVIVAL
                && attacker.getGameMode() != GameMode.ADVENTURE) {
            return;
        }

        double distance;

        try {
            distance = attacker.getEyeLocation().distance(
                    target.getLocation().add(
                            0,
                            Math.min(
                                    1.0,
                                    target.getHeight() * 0.5
                            ),
                            0
                    )
            );
        } catch (IllegalArgumentException ignored) {
            return;
        }

        double maxDistance = suspects.getDouble(
                "sus.detection.reach.maximum-distance",
                5.0
        );

        if (distance > maxDistance) {
            int count = reachViolations.merge(
                    attacker.getUniqueId(),
                    1,
                    Integer::sum
            );

            int required = Math.max(
                    2,
                    suspects.getInt(
                            "sus.detection.reach.violations-to-flag",
                            2
                    )
            );

            if (count >= required) {
                suspects.report(
                        attacker,
                        "Tầm đánh bất thường",
                        String.format(
                                java.util.Locale.ROOT,
                                "Khoảng cách đánh %.2f block",
                                distance
                        ),
                        4
                );

                reachViolations.put(
                        attacker.getUniqueId(),
                        0
                );
            }
        } else {
            reachViolations.computeIfPresent(
                    attacker.getUniqueId(),
                    (ignored, count) -> Math.max(0, count - 1)
            );
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();

        resetMovement(id);
        mining.remove(id);
        reachViolations.remove(id);
        hoverSince.remove(id);
        lastHoverReport.remove(id);
        trustedTeleportUntil.remove(id);
    }

    public void resetSamples() {
        movement.clear();
        mining.clear();
        reachViolations.clear();
        hoverSince.clear();
        lastHoverReport.clear();
        trustedTeleportUntil.clear();
    }

    private boolean isMovementEligible(Player player) {
        if (player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR
                || player.isFlying()
                || player.isGliding()
                || player.isInsideVehicle()
                || player.isSwimming()
                || player.isInWater()
                || player.isInLava()
                || player.hasPotionEffect(PotionEffectType.LEVITATION)
                || player.hasPotionEffect(PotionEffectType.SLOW_FALLING)) {
            return false;
        }

        Material feet =
                player.getLocation().getBlock().getType();

        return !isClimbable(feet);
    }

    private boolean isClimbable(Material material) {
        String name = material.name();

        return name.contains("LADDER")
                || name.contains("VINE")
                || name.contains("SCAFFOLDING")
                || name.contains("COBWEB");
    }

    private double adjustedSpeedThreshold(Player player) {
        double threshold = suspects.getDouble(
                "sus.detection.speed.maximum-blocks-per-second",
                12.0
        );

        org.bukkit.potion.PotionEffect speed =
                player.getPotionEffect(PotionEffectType.SPEED);

        if (speed != null) {
            threshold += (speed.getAmplifier() + 1) * 1.5;
        }

        return threshold;
    }

    private void detectHover(
            Player player,
            Location from,
            Location to
    ) {
        if (player.getGameMode() != GameMode.SURVIVAL
                && player.getGameMode() != GameMode.ADVENTURE) {
            hoverSince.remove(player.getUniqueId());
            return;
        }

        Vector velocity = player.getVelocity();

        boolean hovering =
                !player.isOnGround()
                        && !player.isFlying()
                        && !player.isGliding()
                        && !player.isInsideVehicle()
                        && !player.isSwimming()
                        && !player.isInWater()
                        && !player.hasPotionEffect(
                                PotionEffectType.LEVITATION
                        )
                        && !player.hasPotionEffect(
                                PotionEffectType.SLOW_FALLING
                        )
                        && !player.isInLava()
                        && !isClimbable(
                                player.getLocation().getBlock().getType()
                        )
                        && Math.abs(velocity.getY()) < 0.025
                        && Math.abs(to.getY() - from.getY()) < 0.03;

        UUID id = player.getUniqueId();

        if (!hovering) {
            hoverSince.remove(id);
            return;
        }

        long now = System.currentTimeMillis();

        long started = hoverSince.computeIfAbsent(
                id,
                ignored -> now
        );

        long requiredMillis = (long) (
                suspects.getDouble(
                        "sus.detection.hover.seconds",
                        3.5
                ) * 1_000.0
        );

        long lastReport =
                lastHoverReport.getOrDefault(id, 0L);

        if (now - started >= requiredMillis
                && now - lastReport >= 10_000L) {

            suspects.report(
                    player,
                    "Bay/lơ lửng bất thường",
                    "Giữ trạng thái trên không với vận tốc đứng gần 0",
                    5
            );

            lastHoverReport.put(id, now);
            hoverSince.put(id, now);
        }
    }

    private double horizontalDistance(
            Location first,
            Location second
    ) {
        double dx = first.getX() - second.getX();
        double dz = first.getZ() - second.getZ();

        return Math.sqrt(dx * dx + dz * dz);
    }

    private void resetMovement(UUID playerId) {
        movement.remove(playerId);
        hoverSince.remove(playerId);
    }

    private static final class MovementSample {

        private Location location;
        private long sampledAtNanos;
        private int speedViolations;

        private MovementSample(
                Location location,
                long sampledAtNanos
        ) {
            this.location = location;
            this.sampledAtNanos = sampledAtNanos;
        }
    }
                }
