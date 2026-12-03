package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class TeleportRequestManager implements Listener {

    private final PSCore plugin;
    private final TeleportCountdownService countdownService;

    private final Map<UUID, TeleportRequest> incoming = new HashMap<>();
    private final Map<UUID, UUID> outgoing = new HashMap<>();
    private final Set<UUID> autoAcceptPlayers = new HashSet<>();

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

    public boolean sendRequest(Player requester, Player target) {
        Objects.requireNonNull(requester);
        Objects.requireNonNull(target);

        UUID requesterId = requester.getUniqueId();
        UUID targetId = target.getUniqueId();

        if (requesterId.equals(targetId)) {
            requester.sendMessage("§cBạn không thể gửi TPA cho chính mình.");
            return false;
        }

        if (!requester.isOnline() || !target.isOnline()) {
            requester.sendMessage("§cNgười chơi hiện không trực tuyến.");
            return false;
        }

        if (countdownService.isPending(requesterId)) {
            requester.sendMessage(
                    "§cBạn đang có một lượt dịch chuyển chờ xử lý."
            );
            return false;
        }

        if (outgoing.containsKey(requesterId)) {
            requester.sendMessage(
                    "§cBạn đã gửi một yêu cầu TPA khác. "
                            + "Hãy chờ yêu cầu đó được xử lý."
            );
            return false;
        }

        if (autoAcceptPlayers.contains(targetId)) {
            boolean started = countdownService.start(
                    requester,
                    target.getLocation(),
                    "người chơi " + target.getName()
            );

            if (started) {
                target.sendMessage(
                        "§aĐã tự động chấp nhận yêu cầu TPA từ §f"
                                + requester.getName() + "§a."
                );
            }

            return started;
        }

        if (incoming.containsKey(targetId)) {
            requester.sendMessage(
                    "§cNgười chơi này đang có một yêu cầu TPA chờ xử lý."
            );
            return false;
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
        outgoing.put(requesterId, targetId);

        requester.sendMessage(
                "§aĐã gửi yêu cầu TPA đến §f"
                        + target.getName()
                        + "§a. Yêu cầu hết hạn sau "
                        + expirySeconds
                        + " giây."
        );

        target.sendMessage(
                "§e§lYêu cầu TPA"
        );
        target.sendMessage(
                "§f" + requester.getName()
                        + " §emuốn dịch chuyển đến bạn."
        );
        target.sendMessage(
                "§aDùng §f/tpaccept §ađể chấp nhận."
        );
        target.sendMessage(
                "§cDùng §f/tpdeny §cđể từ chối."
        );

        return true;
    }

    public boolean accept(Player target) {
        Objects.requireNonNull(target);

        UUID targetId = target.getUniqueId();
        TeleportRequest request = incoming.get(targetId);

        if (request == null) {
            target.sendMessage(
                    "§cBạn không có yêu cầu TPA nào đang chờ."
            );
            return false;
        }

        if (request.isExpired(Instant.now())) {
            removeRequest(request);

            target.sendMessage("§cYêu cầu TPA đã hết hạn.");

            Player requester = Bukkit.getPlayer(request.requesterId());
            if (requester != null) {
                requester.sendMessage(
                        "§cYêu cầu TPA của bạn đã hết hạn."
                );
            }

            return false;
        }

        Player requester = Bukkit.getPlayer(request.requesterId());

        removeRequest(request);

        if (requester == null || !requester.isOnline()) {
            target.sendMessage(
                    "§cNgười gửi yêu cầu hiện không trực tuyến."
            );
            return false;
        }

        boolean started = countdownService.start(
                requester,
                target.getLocation(),
                "người chơi " + target.getName()
        );

        if (started) {
            target.sendMessage(
                    "§aBạn đã chấp nhận yêu cầu TPA của §f"
                            + requester.getName() + "§a."
            );
        } else {
            target.sendMessage(
                    "§cKhông thể bắt đầu dịch chuyển cho người chơi đó."
            );
        }

        return started;
    }

    public boolean deny(Player target) {
        Objects.requireNonNull(target);

        TeleportRequest request = incoming.get(target.getUniqueId());

        if (request == null) {
            target.sendMessage(
                    "§cBạn không có yêu cầu TPA nào đang chờ."
            );
            return false;
        }

        removeRequest(request);

        target.sendMessage(
                "§eBạn đã từ chối yêu cầu TPA của §f"
                        + request.requesterName() + "§e."
        );

        Player requester = Bukkit.getPlayer(request.requesterId());
        if (requester != null) {
            requester.sendMessage(
                    "§c" + target.getName()
                            + " đã từ chối yêu cầu TPA của bạn."
            );
        }

        return true;
    }

    public boolean toggleAutoAccept(Player player) {
        Objects.requireNonNull(player);

        UUID playerId = player.getUniqueId();

        if (autoAcceptPlayers.remove(playerId)) {
            return false;
        }

        autoAcceptPlayers.add(playerId);
        return true;
    }

    public boolean isAutoAcceptEnabled(UUID playerId) {
        return autoAcceptPlayers.contains(
                Objects.requireNonNull(playerId)
        );
    }

    private void removeExpiredRequests() {
        Instant now = Instant.now();

        Iterator<Map.Entry<UUID, TeleportRequest>> iterator =
                incoming.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, TeleportRequest> entry = iterator.next();
            TeleportRequest request = entry.getValue();

            if (!request.isExpired(now)) {
                continue;
            }

            iterator.remove();
            outgoing.remove(
                    request.requesterId(),
                    request.targetId()
            );

            Player target = Bukkit.getPlayer(request.targetId());
            if (target != null) {
                target.sendMessage(
                        "§cYêu cầu TPA từ §f"
                                + request.requesterName()
                                + " §cđã hết hạn."
                );
            }

            Player requester = Bukkit.getPlayer(request.requesterId());
            if (requester != null) {
                requester.sendMessage(
                        "§cYêu cầu TPA đến §f"
                                + request.targetName()
                                + " §cđã hết hạn."
                );
            }
        }
    }

    private void removeRequest(TeleportRequest request) {
        incoming.remove(request.targetId(), request);
        outgoing.remove(
                request.requesterId(),
                request.targetId()
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();

        UUID targetId = outgoing.remove(playerId);

        if (targetId != null) {
            TeleportRequest request = incoming.remove(targetId);

            Player target = Bukkit.getPlayer(targetId);
            if (target != null) {
                target.sendMessage(
                        "§cYêu cầu TPA đã bị hủy vì người gửi đã thoát."
                );
            }
        }

        TeleportRequest received = incoming.remove(playerId);

        if (received != null) {
            outgoing.remove(
                    received.requesterId(),
                    received.targetId()
            );

            Player requester = Bukkit.getPlayer(received.requesterId());
            if (requester != null) {
                requester.sendMessage(
                        "§cYêu cầu TPA đã bị hủy vì người nhận đã thoát."
                );
            }
        }
    }

    public void shutdown() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }

        incoming.clear();
        outgoing.clear();
        autoAcceptPlayers.clear();
    }
          }
