package vn.phuc.pscore.auction;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.escrow.AuctionClaimService;
import vn.phuc.pscore.auction.escrow.AuctionEscrowRepository;
import vn.phuc.pscore.auction.escrow.AuctionListingEscrowStore;
import vn.phuc.pscore.auction.escrow.AuctionListingExpiryService;
import vn.phuc.pscore.auction.escrow.AuctionShulkerPreviewListener;
import vn.phuc.pscore.auction.escrow.SqliteAuctionEscrowRepository;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseHistoryRepository;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseHistoryService;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseLockManager;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseRecoveryListener;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseService;
import vn.phuc.pscore.auction.purchase.BukkitAuctionPurchaseGateway;
import vn.phuc.pscore.auction.purchase.SqliteAuctionPurchaseHistoryRepository;
import vn.phuc.pscore.role.RoleLimitService;
import vn.phuc.pscore.role.RoleService;

import java.util.Objects;

public final class AuctionFeatureModule implements PSCore.FeatureModule {

    private AuctionMenuController menuController;
    private AuctionListingExpiryService expiryService;
    private BukkitAuctionPurchaseGateway purchaseGateway;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        /*
         * Listing repository and role limits.
         */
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

        /*
         * Listing escrow.
         */
        AuctionListingEscrowStore escrowStore =
                new AuctionListingEscrowStore(
                        plugin.getDatabaseManager()
                );

        AuctionEscrowRepository escrowRepository =
                new SqliteAuctionEscrowRepository(
                        plugin.getDatabaseManager()
                );

        /*
         * Claim service.
         */
        AuctionClaimService claimService =
                new AuctionClaimService(
                        plugin,
                        listingRepository,
                        escrowRepository
                );

        Bukkit.getPluginManager().registerEvents(
                claimService,
                plugin
        );

        /*
         * Expire listings after two real-time days.
         */
        expiryService = new AuctionListingExpiryService(
                plugin,
                listingRepository,
                escrowStore
        );

        expiryService.start();

        /*
         * Shulker preview.
         */
        AuctionShulkerPreviewListener shulkerPreviewListener =
                new AuctionShulkerPreviewListener(
                        plugin,
                        listingRepository
                );

        Bukkit.getPluginManager().registerEvents(
                shulkerPreviewListener,
                plugin
        );

        /*
         * Purchase gateway.
         */
        purchaseGateway = new BukkitAuctionPurchaseGateway(
                plugin,
                listingRepository
        );

        purchaseGateway.initialize();

        /*
         * Purchase history.
         */
        AuctionPurchaseHistoryRepository purchaseHistory =
                new SqliteAuctionPurchaseHistoryRepository(
                        plugin.getDatabaseManager()::getConnection
                );

        purchaseHistory.initialize();

        AuctionPurchaseHistoryService purchaseHistoryService =
                new AuctionPurchaseHistoryService(
                        purchaseHistory
                );

        /*
         * Purchase transaction service.
         */
        AuctionPurchaseService purchaseService =
                new AuctionPurchaseService(
                        purchaseGateway,
                        purchaseHistory,
                        new AuctionPurchaseLockManager()
                );

        /*
         * Warn players when an interrupted purchase requires review.
         */
        Bukkit.getPluginManager().registerEvents(
                new AuctionPurchaseRecoveryListener(
                        plugin,
                        purchaseHistoryService
                ),
                plugin
        );

        /*
         * Main AH menu.
         */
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

        /*
         * Claim GUI.
         *
         * This controller adds a button to the existing /ah inventory.
         * It does not register an /ah claim command.
         */
        AuctionClaimMenuController claimMenuController =
                new AuctionClaimMenuController(
                        plugin,
                        claimService,
                        menuController
                );

        Bukkit.getPluginManager().registerEvents(
                claimMenuController,
                plugin
        );

        /*
         * /ah command.
         */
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
                "Auction House listing, escrow, claim, expiry, "
                        + "shulker preview and purchase modules enabled."
        );
    }

    @Override
    public void disable() {
        if (expiryService != null) {
            expiryService.stop();
            expiryService = null;
        }

        if (menuController != null) {
            menuController.shutdown();
            menuController = null;
        }

        purchaseGateway = null;
    }
}
