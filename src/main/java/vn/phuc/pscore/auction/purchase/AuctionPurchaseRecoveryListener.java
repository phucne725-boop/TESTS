package vn.phuc.pscore.auction.purchase;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auth.AuthFormCompletedEvent;
import vn.phuc.pscore.auth.AuthFormType;

import java.util.Objects;

/** Retries durable AH purchase checkpoints only after successful authentication. */
public final class AuctionPurchaseRecoveryListener implements Listener {

    private final PSCore plugin;
    private final AuctionPurchaseService purchaseService;

    public AuctionPurchaseRecoveryListener(
            PSCore plugin,
            AuctionPurchaseService purchaseService
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.purchaseService = Objects.requireNonNull(
                purchaseService,
                "purchaseService"
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthenticated(AuthFormCompletedEvent event) {
        if (!event.isSuccessful()
                || event.getFormType() == AuthFormType.CHANGE_PASSWORD) {
            return;
        }

        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                recoverPurchases(player);
            }
        }, 2L);
    }

    private void recoverPurchases(Player player) {
        try {
            AuctionPurchaseService.RecoverySummary summary =
                    purchaseService.recoverFor(player.getUniqueId());

            if (summary.completed() > 0) {
                player.sendMessage(
                        "§aĐã khôi phục " + summary.completed()
                                + " giao dịch AH thành công."
                );
            }
            if (summary.refunded() > 0) {
                player.sendMessage(
                        "§eĐã hoàn tiền " + summary.refunded()
                                + " giao dịch AH bị gián đoạn."
                );
            }
            if (summary.failed() > 0) {
                player.sendMessage(
                        "§cCó " + summary.failed()
                                + " giao dịch AH không thể hoàn tất."
                );
            }
            if (summary.pending() > 0) {
                player.sendMessage(
                        "§eCòn " + summary.pending()
                                + " giao dịch AH đang chờ đối soát."
                );
            }
            if (summary.needsReview() > 0) {
                player.sendMessage(
                        "§cCó " + summary.needsReview()
                                + " giao dịch AH cần Admin/Helper kiểm tra."
                );
            }
        } catch (Exception exception) {
            plugin.getLogger().warning(
                    "Could not recover auction purchases for "
                            + player.getUniqueId() + ": "
                            + exception.getMessage()
            );
            player.sendMessage(
                    "§cKhông thể tự đối soát giao dịch AH lúc này. "
                            + "Vui lòng báo Admin/Helper."
            );
        }
    }
}
