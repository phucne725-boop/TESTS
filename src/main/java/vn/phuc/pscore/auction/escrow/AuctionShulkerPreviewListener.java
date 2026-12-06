package vn.phuc.pscore.auction.escrow;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.AuctionListing;
import vn.phuc.pscore.auction.AuctionListingRepository;
import vn.phuc.pscore.auction.AuctionMenuHolder;
import vn.phuc.pscore.auction.AuctionMenuText;

import java.util.Objects;
import java.util.UUID;

public final class AuctionShulkerPreviewListener implements Listener {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private final PSCore plugin;
    private final AuctionListingRepository listings;

    public AuctionShulkerPreviewListener(
            PSCore plugin,
            AuctionListingRepository listings
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.listings = Objects.requireNonNull(listings, "listings");
    }

    /**
     * Right-click a Shulker listing to preview its contents.
     *
     * The preview is opened on the next tick because the main AH menu
     * also handles the original click event.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onListingRightClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!event.getClick().isRightClick()) {
            return;
        }

        Inventory top = event.getView().getTopInventory();

        if (event.getClickedInventory() != top
                || !(top.getHolder() instanceof AuctionMenuHolder holder)
                || !holder.getPlayerUuid().equals(player.getUniqueId())) {
            return;
        }

        UUID listingId = holder.getListingId(
                event.getRawSlot()
        ).orElse(null);

        if (listingId == null) {
            return;
        }

        AuctionListing listing = listings.findById(listingId)
                .orElse(null);

        if (listing == null || !listing.getItemData().isShulker()) {
            return;
        }

        event.setCancelled(true);

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                open(player, listing);
            }
        });
    }

    public boolean open(
            Player player,
            AuctionListing listing
    ) {
        if (player == null
                || !player.isOnline()
                || listing == null
                || !listing.getItemData().isShulker()) {
            return false;
        }

        ItemStack shulkerItem =
                listing.getItemData().toItemStack();

        if (!(shulkerItem.getItemMeta() instanceof BlockStateMeta meta)
                || !(meta.getBlockState() instanceof ShulkerBox shulker)) {
            return false;
        }

        AuctionShulkerPreviewHolder holder =
                new AuctionShulkerPreviewHolder();

        String title = "§8Shulker: "
                + AuctionMenuText.materialName(
                        listing.getItemData().getMaterialKey()
                );

        Inventory preview = Bukkit.createInventory(
                holder,
                27,
                LEGACY.deserialize(title)
        );

        holder.bind(preview);

        ItemStack[] contents = shulker.getInventory().getContents();

        for (int slot = 0; slot < Math.min(contents.length, 27); slot++) {
            ItemStack content = contents[slot];

            if (content != null && !content.getType().isAir()) {
                preview.setItem(slot, content.clone());
            }
        }

        player.openInventory(preview);
        return true;
    }

    @EventHandler
    public void onPreviewClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof AuctionShulkerPreviewHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPreviewDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof AuctionShulkerPreviewHolder) {
            event.setCancelled(true);
        }
    }
    }
