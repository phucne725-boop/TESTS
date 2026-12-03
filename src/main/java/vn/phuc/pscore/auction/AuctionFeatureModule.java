package vn.phuc.pscore.auction;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import vn.phuc.pscore.PSCore;

import java.util.Objects;

/**
 * Khởi tạo và quản lý toàn bộ phần giao diện AH cơ bản.
 * Phần thanh toán/mua tự động được nối ở đợt hoàn thiện AH sau.
 */
public final class AuctionFeatureModule implements PSCore.FeatureModule {

    private AuctionMenuController menuController;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        AuctionListingService listingService =
                new AuctionListingService(
                        new SqliteAuctionListingRepository(
                                plugin.getDatabaseManager()
                        )
                );

        menuController = new AuctionMenuController(listingService);
        Bukkit.getPluginManager().registerEvents(menuController, plugin);

        PluginCommand command = plugin.getCommand("ah");
        if (command == null) {
            throw new IllegalStateException(
                    "Command 'ah' is missing from plugin.yml."
            );
        }

        command.setExecutor(new AuctionCommand(menuController));
        plugin.getLogger().info("Auction House module enabled.");
    }

    @Override
    public void disable() {
        if (menuController != null) {
            menuController.shutdown();
            menuController = null;
        }
    }
}
