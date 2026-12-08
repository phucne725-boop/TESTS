package vn.phuc.pscore.auction.escrow;

import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.AuctionListing;
import vn.phuc.pscore.auction.AuctionListingRepository;
import vn.phuc.pscore.tool.SpecialToolExpiryGuard;

import java.util.Objects;

public final class AuctionListingExpiryService {

    public static final long LISTING_LIFETIME_MILLIS =
            2L * 24L * 60L * 60L * 1000L;

    private static final long CHECK_INTERVAL_TICKS = 1200L;

    private final PSCore plugin;
    private final AuctionListingRepository listings;
    private final AuctionListingEscrowStore escrowStore;

    private BukkitTask task;

    public AuctionListingExpiryService(
            PSCore plugin,
            AuctionListingRepository listings,
            AuctionListingEscrowStore escrowStore
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.listings = Objects.requireNonNull(listings, "listings");
        this.escrowStore = Objects.requireNonNull(escrowStore, "escrowStore");
    }

    public synchronized void start() {
        if (task != null) {
            return;
        }

        task = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> {
                    try {
                        int expired = expireDue(System.currentTimeMillis());

                        if (expired > 0) {
                            plugin.getLogger().info(
                                    "Expired " + expired
                                            + " auction listing(s); items moved to claim."
                            );
                        }
                    } catch (RuntimeException exception) {
                        plugin.getLogger().warning(
                                "Could not expire auction listings: "
                                        + exception.getMessage()
                        );
                    }
                },
                20L,
                CHECK_INTERVAL_TICKS
        );
    }

    public int expireDue(long now) {
        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid current timestamp."
            );
        }

        int expired = 0;

        for (AuctionListing listing : listings.findActiveListings()) {
            boolean specialToolExpired = SpecialToolExpiryGuard.isExpired(
                    listing.getItemData().toItemStack()
            );
            boolean listingLifetimeExpired = now >= listing.getCreatedAt()
                    && now - listing.getCreatedAt() >= LISTING_LIFETIME_MILLIS;
            if (!specialToolExpired && !listingLifetimeExpired) {
                continue;
            }

            if (escrowStore.expireToClaimable(
                    listing.getListingId(),
                    listing.getSellerUuid(),
                    now
            )) {
                expired++;
            }
        }

        return expired;
    }

    public synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
