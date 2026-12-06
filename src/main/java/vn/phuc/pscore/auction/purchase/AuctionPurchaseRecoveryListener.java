package vn.phuc.pscore.auction.purchase;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import vn.phuc.pscore.PSCore;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class AuctionPurchaseRecoveryListener implements Listener {

    private final PSCore plugin;
    private final AuctionPurchaseHistoryService historyService;

    public AuctionPurchaseRecoveryListener(
            PSCore plugin,
            AuctionPurchaseHistoryService historyService
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.historyService = Objects.requireNonNull(
                historyService,
                "historyService"
        );
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }

            notifyUnresolvedPurchases(player);
        });
    }

    private void notifyUnresolvedPurchases(Player player) {
        UUID playerId = player.getUniqueId();

        final List<AuctionPurchaseRecord> records;

        try {
            records = historyService.getRecent(
                    playerId,
                    100
            );
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not check auction purchase recovery for "
                            + playerId + ": " + exception.getMessage()
            );
            return;
        }

        int pending = 0;
        int needsReview = 0;

        for (AuctionPurchaseRecord record : records) {
            /*
             * This listener reports purchases made by this player.
             * Seller-side records do not require buyer recovery notices.
             */
            if (!playerId.equals(record.buyerId())) {
                continue;
            }

            if (record.status() == AuctionPurchaseStatus.PENDING) {
                pending++;
            } else if (record.status()
                    == AuctionPurchaseStatus.NEEDS_REVIEW) {
                needsReview++;
            }
        }

        if (pending == 0 && needsReview == 0) {
            return;
        }

        player.sendMessage("§6===== Đối soát giao dịch AH =====");

        if (pending > 0) {
            player.sendMessage(
                    "§eCó " + pending
                            + " giao dịch đang ở trạng thái chờ đối soát."
            );
        }

        if (needsReview > 0) {
            player.sendMessage(
                    "§cCó " + needsReview
                            + " giao dịch cần Admin/Helper kiểm tra."
            );
        }

        player.sendMessage(
                "§7Không thử mua lại các tin liên quan cho đến khi được kiểm tra."
        );
    }
}
