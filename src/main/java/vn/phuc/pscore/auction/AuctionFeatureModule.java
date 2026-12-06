package vn.phuc.pscore.auction;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.escrow.AuctionClaimMenuController;
import vn.phuc.pscore.auction.escrow.AuctionClaimService;
import vn.phuc.pscore.auction.escrow.AuctionEscrowRepository;
import vn.phuc.pscore.auction.escrow.AuctionListingEscrowStore;
import vn.phuc.pscore.auction.escrow.AuctionListingExpiryService;
import vn.phuc.pscore.auction.escrow.AuctionShulkerPreviewListener;
import vn.phuc.pscore.auction.escrow.SqliteAuctionEscrowRepository;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseDeliveryGuard;
import vn.phuc.pscore.auction.purchase.AuctionPurchaseHistoryRepository;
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

        SqliteAuctionListingRepository listingRepository =
                new SqliteAuctionListingRepository(
                        plugin.getDatabaseManager()
                );

        RoleLimitService roleLimits = new RoleLimitService(
                plugin.requireFeature(RoleService.class)
        );

        AuctionListingService listingService = new AuctionListingService(
                listingRepository,
                roleLimits
        );

        AuctionListingEscrowStore escrowStore =
                new AuctionListingEscrowStore(plugin.getDatabaseManager());

        AuctionEscrowRepository escrowRepository =
                new SqliteAuctionEscrowRepository(
                        plugin.getDatabaseManager()
                );

        AuctionClaimService claimService = new AuctionClaimService(
                plugin,
                listingRepository,
                escrowRepository
        );
        Bukkit.getPluginManager().registerEvents(claimService, plugin);

        expiryService = new AuctionListingExpiryService(
                plugin,
                listingRepository,
                escrowStore
        );
        expiryService.start();

        AuctionShulkerPreviewListener shulkerPreviewListener =
                new AuctionShulkerPreviewListener(plugin, listingRepository);
        Bukkit.getPluginManager().registerEvents(
                shulkerPreviewListener,
                plugin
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

        Bukkit.getPluginManager().registerEvents(
                new AuctionPurchaseDeliveryGuard(plugin, purchaseHistory),
                plugin
        );

        AuctionPurchaseService purchaseService = new AuctionPurchaseService(
                purchaseGateway,
                purchaseHistory,
                new AuctionPurchaseLockManager()
        );

        Bukkit.getPluginManager().registerEvents(
                new AuctionPurchaseRecoveryListener(plugin, purchaseService),
                plugin
        );

        menuController = new AuctionMenuController(
                plugin,
                listingService,
                escrowStore,
                purchaseService
        );
        Bukkit.getPluginManager().registerEvents(menuController, plugin);

        // Claim GUI is integrated into /ah. There is no /ah claim subcommand.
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

        PluginCommand command = plugin.getCommand("ah");
        if (command == null) {
            throw new IllegalStateException(
                    "Command 'ah' is missing from plugin.yml."
            );
        }
        command.setExecutor(new AuctionCommand(menuController));

        plugin.getLogger().info(
                "Auction House listing, escrow, claim, expiry, shulker "
                        + "preview and durable purchase recovery enabled."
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
