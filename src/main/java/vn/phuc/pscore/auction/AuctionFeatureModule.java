package vn.phuc.pscore.auction;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.escrow.AuctionListingEscrowStore;

import java.util.Objects;

/** Boots the Auction House listing and escrow flow. */
public final class AuctionFeatureModule implements PSCore.FeatureModule {

    private AuctionMenuController menuController;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        AuctionListingService listingService = new AuctionListingService(
                new SqliteAuctionListingRepository(plugin.getDatabaseManager())
        );

        AuctionListingEscrowStore escrowStore =
                new AuctionListingEscrowStore(plugin.getDatabaseManager());

        menuController = new AuctionMenuController(
                plugin,
                listingService,
                escrowStore
        );

        Bukkit.getPluginManager().registerEvents(menuController, plugin);

        PluginCommand command = plugin.getCommand("ah");

        if (command == null) {
            throw new IllegalStateException(
                    "Command 'ah' is missing from plugin.yml."
            );
        }

        command.setExecutor(new AuctionCommand(menuController));

        plugin.getLogger().info(
                "Auction House listing and escrow module enabled."
        );
    }

    @Override
    public void disable() {
        if (menuController != null) {
            menuController.shutdown();
            menuController = null;
        }
    }
}
