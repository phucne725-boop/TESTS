
package vn.phuc.pscore.auction;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.escrow.AuctionListingEscrowStore;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseHistoryRepository;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseLockManager;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseService;
import vn.phuc.pscore.auction.purchase.SqliteAuctionPurchaseHistoryRepository;
import vn.phuc.pscore.auction.purchase.BukkitAuctionPurchaseGateway;
import vn.phuc.pscore.role.RoleLimitService;
import vn.phuc.pscore.role.RoleService;

import java.util.Objects;

public final class AuctionFeatureModule implements PSCore.FeatureModule {

    private AuctionMenuController menuController;
    private BukkitAuctionPurchaseGateway purchaseGateway;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        SqliteAuctionListingRepository listingRepository =
                new SqliteAuctionListingRepository(
                        plugin.getDatabaseManager()
                );

        RoleLimitService roleLimits = new RoleLimitService(
                plugin.requireFeature(RoleService.class)
        );

        AuctionListingService listingService =
                new AuctionListingService(
                        listingRepository,
                        roleLimits
                );

        AuctionListingEscrowStore escrowStore =
                new AuctionListingEscrowStore(
                        plugin.getDatabaseManager()
                );

        purchaseGateway = new BukkitAuctionPurchaseGateway(
                plugin,
                listingRepository
        );
        purchaseGateway.initialize();

        AuctionPurchaseHistoryRepository purchaseHistory =
                new SqliteAuctionPurchaseHistoryRepository(
                        plugin.getDatabaseManager()::getConnection
                );
        purchaseHistory.initialize();

        AuctionPurchaseService purchaseService =
                new AuctionPurchaseService(
                        purchaseGateway,
                        purchaseHistory,
                        new AuctionPurchaseLockManager()
                );

        menuController = new AuctionMenuController(
                plugin,
                listingService,
                escrowStore,
                purchaseService
        );

        Bukkit.getPluginManager().registerEvents(
                menuController,
                plugin
        );

        PluginCommand command = plugin.getCommand("ah");

        if (command == null) {
            throw new IllegalStateException(
                    "Command 'ah' is missing from plugin.yml."
            );
        }

        command.setExecutor(
                new AuctionCommand(menuController)
        );

        plugin.getLogger().info(
                "Auction House listing, escrow and purchase modules enabled."
        );
    }

    @Override
    public void disable() {
        if (menuController != null) {
            menuController.shutdown();
            menuController = null;
        }

        purchaseGateway = null;
    }
}
