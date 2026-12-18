package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.chat.ChatBlockAccess;
import vn.phuc.pscore.settings.SettingsAccess;
import vn.phuc.pscore.sound.SoundCue;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class TeleportRequestManager implements Listener {

    private final PSCore plugin;
    private final TeleportCountdownService countdownService;

    private final Map<UUID, TeleportRequest> incoming =
            new HashMap<>();

    private final Map<UUID, Set<UUID>> outgoing =
            new HashMap<>();

    private final Set<UUID> incomingHereRequests =
            new HashSet<>();

    private BukkitTask expiryTask;

    public TeleportRequestManager(
            PSCore plugin,
            TeleportCountdownService countdownService
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.countdownService = Objects.requireNonNull(countdownService);
    }

    public void start() {
        if (expiryTask != null) {
            return;
        }

        expiryTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::removeExpiredRequests,
                20L,
                20L
        );
    }

    public boolean sendRequest(
            Player requester,
            Player target
    ) {
        return send(requester, target, false, false);
    }

    /**
     * Requests that the target teleport to the player who issued /tpahere.
     */
    public boolean sendHereRequest(
            Player requester,
            Player target
    ) {
        return send(requester, target, true, false);
    }

    /** Sends independent manual /tpahere requests to several team members. */
    public int sendTeamHereRequests(Player requester, Collection<Player> targets) {
        Objects.requireNonNull(requester, "requester");
        Objects.requireNonNull(targets, "targets");
        if (outgoing.containsKey(requester.getUniqueId())) {
            requester.sendMessage("§cBạn đã có lời mời dịch chuyển đang chờ xử lý.");
            return 0;
        }
        int sent = 0;
        for (Player target : targets) {
            if (target != null && send(requester, target, true, true)) {
                sent++;
            }
        }
        return sent;
    }

    private boolean send(
            Player requester,
            Player target,
            boolean hereRequest,
            boolean allowMultipleOutgoing
    ) {
        Objects.requireNonNull(requester);
        Objects.requireNonNull(target);

        UUID requesterId = requester.getUniqueId();
        UUID targetId = target.getUniqueId();

        if (requesterId.equals(targetId)) {
            requester.sendMessage(
                    "§cBạn không thể gửi yêu cầu dịch chuyển cho chính mình."
            );
            return false;
        }

        if (!requester.isOnline() || !target.isOnline()) {
            requester.sendMessage(
                    "§cNgười chơi hiện không trực tuyến."
            );
            return false;
        }

        if (ChatBlockAccess.isBlockedEitherWay(requesterId, targetId)) {
            requester.sendMessage(
                    "§cBạn không thể gửi yêu cầu dịch chuyển cho người chơi đã chặn hoặc bị bạn chặn."
            );
            return false;
        }

        boolean canReceive = hereRequest
                ? SettingsAccess.isReceiveTpahereRequestsEnabled(targetId)
                : SettingsAccess.isReceiveTpaRequestsEnabled(targetId);

        if (!canReceive) {
            requester.sendMessage(
                    hereRequest
                            ? "§c" + target.getName()
                                    + " đã tắt nhận lời mời TPAHere."
                            : "§c" + target.getName()
                                    + " đã tắt nhận yêu cầu TPA."
            );
            return false;
        }

        if (isInCombat(requester) || isInCombat(target)) {
            requester.sendMessage(
                    "§cKhông thể gửi hoặc nhận yêu cầu dịch chuyển "
                            + "khi một trong hai người đang combat."
            );
            return false;
        }

        if (countdownService.isPending(requesterId)
                || (hereRequest
                && countdownService.isPending(targetId))) {
            requester.sendMessage(
                    "§cMột trong hai người đang có lượt dịch chuyển chờ xử lý."
            );
            return false;
        }

        if (!allowMultipleOutgoing && outgoing.containsKey(requesterId)) {
            requester.sendMessage(
                    "§cBạn đã gửi một yêu cầu dịch chuyển khác."
            );
            return false;
        }

        if (incoming.containsKey(targetId)) {
            requester.sendMessage(
                    "§cNgười chơi này đang có một yêu cầu "
                            + "dịch chuyển chờ xử lý."
            );
            return false;
        }

        /*
         * TPAuto only applies to incoming /tpa requests.
         * /tpahere always requires manual acceptance.
         */
        if (!hereRequest && SettingsAccess.isTpAutoEnabled(targetId)) {
            Player movingPlayer = requester;

            org.bukkit.Location destination = target.getLocation();

            String destinationName =
                    "người chơi " + target.getName();

            boolean started = countdownService.start(
                    movingPlayer,
                    destination,
                    destinationName
            );

            if (started) {
                plugin.getSoundService().play(
                        requester,
                        SoundCue.TELEPORT_REQUEST
                );

                plugin.getSoundService().play(
                        target,
                        SoundCue.TELEPORT_REQUEST
                );

                requester.sendMessage(
                        "§a" + target.getName()
                                + " đã tự động chấp nhận yêu cầu TPA của bạn."
                );

                target.sendMessage(
                        "§aĐã tự động chấp nhận yêu cầu TPA từ "
                                + requester.getName() + "."
                );
            }

            return started;
        }

        long expirySeconds = Math.max(
                5L,
                Math.min(
                        600L,
                        plugin.getConfig().getLong(
                                "teleport.tpa-expiry-seconds",
                                60L
                        )
                )
        );

        Instant now = Instant.now();

        TeleportRequest request = new TeleportRequest(
                requesterId,
                requester.getName(),
                targetId,
                target.getName(),
                now,
                now.plusSeconds(expirySeconds)
        );

        incoming.put(targetId, request);
        outgoing.computeIfAbsent(requesterId, ignored -> new HashSet<>()).add(targetId);

        if (hereRequest) {
            incomingHereRequests.add(targetId);
        }

        plugin.getSoundService().play(
                requester,
                SoundCue.TELEPORT_REQUEST
        );

        plugin.getSoundService().play(
                target,
                SoundCue.TELEPORT_REQUEST
        );

        requester.sendMessage(
                hereRequest
                        ? "§aĐã gửi lời mời để " + target.getName()
                                + " dịch chuyển đến chỗ bạn."
                        : "§aĐã gửi yêu cầu TPA đến "
                                + target.getName() + "."
        );

        target.sendMessage("§e§lYêu cầu dịch chuyển");

        target.sendMessage(
                hereRequest
                        ? "§f" + requester.getName()
                                + " §emuốn bạn dịch chuyển đến chỗ họ."
                        : "§f" + requester.getName()
                                + " §emuốn dịch chuyển đến bạn."
        );

        target.sendMessage(
                "§aDùng §f/tpaccept [người chơi] §ađể chấp nhận."
        );

        target.sendMessage(
                "§cDùng §f/tpdeny §cđể từ chối."
        );

        target.sendMessage(
                "§7Yêu cầu hết hạn sau " + expirySeconds + " giây."
        );

        return true;
    }

    public boolean accept(Player target) {
        return accept(target, null);
    }

    public boolean accept(
            Player target,
            String requesterName
    ) {
        Objects.requireNonNull(target);

        UUID targetId = target.getUniqueId();

        TeleportRequest request = incoming.get(targetId);

        if (request == null) {
            target.sendMessage(
                    "§cBạn không có yêu cầu dịch chuyển nào đang chờ."
            );
            return false;
        }

        if (requesterName != null
                && !request.requesterName()
                        .equalsIgnoreCase(requesterName)) {
            target.sendMessage(
                    "§cYêu cầu đang chờ không phải từ người chơi "
                            + requesterName + "."
            );
            return false;
        }

        if (request.isExpired(Instant.now())) {
            removeRequest(request);

            target.sendMessage(
                    "§cYêu cầu dịch chuyển đã hết hạn."
            );

            Player requester = Bukkit.getPlayer(
                    request.requesterId()
            );

            if (requester != null) {
                requester.sendMessage(
                        "§cYêu cầu dịch chuyển của bạn đã hết hạn."
                );
            }

            return false;
        }

        Player requester = Bukkit.getPlayer(
                request.requesterId()
        );

        if (requester == null || !requester.isOnline()) {
            removeRequest(request);

            target.sendMessage(
                    "§cNgười gửi yêu cầu hiện không trực tuyến."
            );

            return false;
        }

        if (ChatBlockAccess.isBlockedEitherWay(
                target.getUniqueId(),
                requester.getUniqueId()
        )) {
            removeRequest(request);

            target.sendMessage(
                    "§cKhông thể chấp nhận: hai người đang chặn nhau."
            );

            requester.sendMessage(
                    "§cYêu cầu dịch chuyển đã bị hủy vì quan hệ chặn giữa hai người chơi."
            );

            return false;
        }

        if (isInCombat(target) || isInCombat(requester)) {
            target.sendMessage(
                    "§cKhông thể chấp nhận khi một trong hai người đang combat."
            );
            return false;
        }

        boolean hereRequest = incomingHereRequests.contains(targetId);

        Player movingPlayer = hereRequest ? target : requester;

        org.bukkit.Location destination = hereRequest
                ? requester.getLocation()
                : target.getLocation();

        String destinationName = hereRequest
                ? "người chơi " + requester.getName()
                : "người chơi " + target.getName();

        boolean started = countdownService.start(
                movingPlayer,
                destination,
                destinationName
        );

        if (!started) {
            target.sendMessage(
                    "§cKhông thể bắt đầu dịch chuyển cho yêu cầu này."
            );
            return false;
        }

        removeRequest(request);

        if (hereRequest) {
            target.sendMessage(
                    "§aBạn đã chấp nhận lời mời đến chỗ "
                            + requester.getName() + "."
            );

            requester.sendMessage(
                    "§a" + target.getName()
                            + " đã chấp nhận lời mời dịch chuyển đến chỗ bạn."
            );
        } else {
            target.sendMessage(
                    "§aBạn đã chấp nhận yêu cầu TPA của "
                            + requester.getName() + "."
            );

            requester.sendMessage(
                    "§a" + target.getName()
                            + " đã chấp nhận yêu cầu TPA của bạn."
            );
        }

        return true;
    }

    public boolean deny(Player target) {
        Objects.requireNonNull(target);

        TeleportRequest request = incoming.get(
                target.getUniqueId()
        );

        if (request == null) {
            target.sendMessage(
                    "§cBạn không có yêu cầu dịch chuyển nào đang chờ."
            );
            return false;
        }

        boolean hereRequest = incomingHereRequests.contains(
                target.getUniqueId()
        );

        removeRequest(request);

        target.sendMessage(
                "§eBạn đã từ chối yêu cầu dịch chuyển của "
                        + request.requesterName() + "."
        );

        Player requester = Bukkit.getPlayer(
                request.requesterId()
        );

        if (requester != null) {
            requester.sendMessage(
                    hereRequest
                            ? "§c" + target.getName()
                                    + " đã từ chối lời mời đến chỗ bạn."
                            : "§c" + target.getName()
                                    + " đã từ chối yêu cầu TPA của bạn."
            );
        }

        return true;
    }

    public boolean toggleAutoAccept(Player player) {
        Objects.requireNonNull(player);

        return SettingsAccess.toggleTpAutoEnabled(
                player.getUniqueId()
        );
    }

    public boolean isAutoAcceptEnabled(UUID playerId) {
        return SettingsAccess.isTpAutoEnabled(
                Objects.requireNonNull(playerId)
        );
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

    private void removeExpiredRequests() {
        Instant now = Instant.now();

        Iterator<Map.Entry<UUID, TeleportRequest>> iterator =
                incoming.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, TeleportRequest> entry =
                    iterator.next();

            TeleportRequest request = entry.getValue();

            if (!request.isExpired(now)) {
                continue;
            }

            iterator.remove();
            incomingHereRequests.remove(request.targetId());

            removeOutgoingTarget(request.requesterId(), request.targetId());

            Player target = Bukkit.getPlayer(
                    request.targetId()
            );

            if (target != null) {
                target.sendMessage(
                        "§cYêu cầu dịch chuyển từ "
                                + request.requesterName()
                                + " đã hết hạn."
                );
            }

            Player requester = Bukkit.getPlayer(
                    request.requesterId()
            );

            if (requester != null) {
                requester.sendMessage(
                        "§cYêu cầu dịch chuyển đến "
                                + request.targetName()
                                + " đã hết hạn."
                );
            }
        }
    }

    private void removeRequest(TeleportRequest request) {
        incoming.remove(
                request.targetId(),
                request
        );

        removeOutgoingTarget(request.requesterId(), request.targetId());

        incomingHereRequests.remove(request.targetId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();

        Set<UUID> targetIds = outgoing.remove(playerId);
        if (targetIds != null) {
            for (UUID targetId : new HashSet<>(targetIds)) {
                TeleportRequest request = incoming.remove(targetId);
                incomingHereRequests.remove(targetId);
                Player target = Bukkit.getPlayer(targetId);
                if (target != null) {
                    target.sendMessage(
                            "§cYêu cầu dịch chuyển đã bị hủy "
                                    + "vì người gửi đã thoát."
                    );
                }
            }
        }

        TeleportRequest received = incoming.remove(playerId);
        incomingHereRequests.remove(playerId);

        if (received != null) {
            removeOutgoingTarget(received.requesterId(), received.targetId());

            Player requester = Bukkit.getPlayer(
                    received.requesterId()
            );

            if (requester != null) {
                requester.sendMessage(
                        "§cYêu cầu dịch chuyển đã bị hủy "
                                + "vì người nhận đã thoát."
                );
            }
        }
    }

    private void removeOutgoingTarget(UUID requesterId, UUID targetId) {
        Set<UUID> targets = outgoing.get(requesterId);
        if (targets == null) {
            return;
        }
        targets.remove(targetId);
        if (targets.isEmpty()) {
            outgoing.remove(requesterId);
        }
    }

    public void shutdown() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }

        incoming.clear();
        outgoing.clear();
        incomingHereRequests.clear();
    }
    }
