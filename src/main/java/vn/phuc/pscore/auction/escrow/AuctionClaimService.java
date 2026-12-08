package vn.phuc.pscore.auction.escrow;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.AuctionListing;
import vn.phuc.pscore.auction.AuctionListingRepository;
import vn.phuc.pscore.auction.AuctionListingStatus;
import vn.phuc.pscore.tool.SpecialToolExpiryGuard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class AuctionClaimService implements Listener {

    private final PSCore plugin;
    private final AuctionListingRepository listings;
    private final AuctionEscrowRepository escrows;
    private final NamespacedKey claimKey;

    public AuctionClaimService(
            PSCore plugin,
            AuctionListingRepository listings,
            AuctionEscrowRepository escrows
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.listings = Objects.requireNonNull(listings, "listings");
        this.escrows = Objects.requireNonNull(escrows, "escrows");

        this.claimKey = new NamespacedKey(
                plugin,
                "auction_claim_escrow"
        );
    }

    public List<AuctionListing> getClaimableListings(UUID ownerUuid) {
        Objects.requireNonNull(ownerUuid, "ownerUuid");

        List<AuctionListing> result = new ArrayList<>();

        for (AuctionEscrowRecord escrow : escrows.findByOwner(
                ownerUuid,
                AuctionEscrowState.CLAIMABLE
        )) {
            AuctionListing listing = listings.findById(
                    escrow.getTransactionId()
            ).orElse(null);

            if (listing == null
                    || !ownerUuid.equals(listing.getSellerUuid())
                    || !isClaimableStatus(listing.getStatus())) {
                continue;
            }

            if (!Arrays.equals(
                    escrow.getItemData(),
                    listing.getItemData().getSerializedItem()
            )) {
                continue;
            }

            if (SpecialToolExpiryGuard.isExpired(listing.getItemData().toItemStack())) {
                escrows.transition(
                        escrow.getEscrowId(),
                        AuctionEscrowState.CLAIMABLE,
                        AuctionEscrowState.RELEASED,
                        System.currentTimeMillis()
                );
                continue;
            }

            result.add(listing);
        }

        return List.copyOf(result);
    }

    /**
     * Adds an escrow item to the player's inventory.
     *
     * The temporary PDC marker makes a delivery recoverable if the server
     * stops between saving the inventory and changing the escrow state.
     */
    public boolean claim(Player player, UUID listingId) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(listingId, "listingId");

        if (!player.isOnline()) {
            return false;
        }

        UUID ownerUuid = player.getUniqueId();

        AuctionListing listing = listings.findById(listingId)
                .orElse(null);

        if (listing == null
                || !ownerUuid.equals(listing.getSellerUuid())
                || !isClaimableStatus(listing.getStatus())) {
            return false;
        }

        AuctionEscrowRecord escrow = escrows.findByTransactionId(listingId)
                .filter(record -> ownerUuid.equals(record.getOwnerUuid()))
                .filter(record ->
                        record.getState() == AuctionEscrowState.CLAIMABLE)
                .filter(record -> Arrays.equals(
                        record.getItemData(),
                        listing.getItemData().getSerializedItem()
                ))
                .orElse(null);

        if (escrow == null) {
            return false;
        }

        UUID escrowId = escrow.getEscrowId();

        // A Special Tool expires even while held in AH escrow. Release its
        // claim without delivering an already-expired item to the seller.
        if (SpecialToolExpiryGuard.isExpired(listing.getItemData().toItemStack())) {
            boolean released = escrows.transition(
                    escrowId,
                    AuctionEscrowState.CLAIMABLE,
                    AuctionEscrowState.RELEASED,
                    System.currentTimeMillis()
            );
            if (!released) {
                AuctionEscrowRecord current = escrows.findById(escrowId).orElse(null);
                if (current == null || current.getState() != AuctionEscrowState.RELEASED) {
                    return false;
                }
            }
            player.sendMessage("§cCông cụ đặc biệt trong AH đã hết hạn và bị xóa, không thể nhận lại.");
            return true;
        }

        /*
         * A previous attempt may already have saved the marked item.
         * Reconcile it instead of adding another copy.
         */
        if (containsClaimMarker(player, escrowId)) {
            reconcilePlayer(player);
            return !containsClaimMarker(player, escrowId);
        }

        ItemStack item;

        try {
            item = tagClaimItem(
                    listing.getItemData().toItemStack(),
                    escrowId
            );
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not tag auction claim item "
                            + escrowId + ": " + exception.getMessage()
            );
            return false;
        }

        PlayerInventory inventory = player.getInventory();

        if (!canFitTaggedItem(inventory, item)) {
            return false;
        }

        var leftovers = inventory.addItem(item);

        if (!leftovers.isEmpty()
                || !containsClaimMarker(player, escrowId)) {
            removeClaimItems(player, escrowId);
            player.saveData();
            return false;
        }

        /*
         * Save the tagged item before changing the escrow state.
         */
        player.saveData();

        boolean released;

        try {
            released = escrows.transition(
                    escrowId,
                    AuctionEscrowState.CLAIMABLE,
                    AuctionEscrowState.RELEASED,
                    System.currentTimeMillis()
            );
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Auction claim transition deferred for "
                            + escrowId + ": " + exception.getMessage()
            );

            /*
             * Keep the marker. A later login will reconcile it.
             */
            return false;
        }

        if (!released) {
            AuctionEscrowRecord current;

            try {
                current = escrows.findById(escrowId).orElse(null);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning(
                        "Could not verify auction claim "
                                + escrowId + ": " + exception.getMessage()
                );
                return false;
            }

            if (current == null
                    || current.getState() != AuctionEscrowState.RELEASED) {
                return false;
            }
        }

        removeClaimMarkers(player, escrowId);
        player.saveData();

        return true;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                reconcilePlayer(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClaimItemClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        boolean marked =
                hasClaimMarker(event.getCurrentItem())
                        || hasClaimMarker(event.getCursor())
                        || hasClaimMarker(
                                player.getInventory().getItemInOffHand()
                        );

        int hotbarButton = event.getHotbarButton();

        if (hotbarButton >= 0) {
            marked |= hasClaimMarker(
                    player.getInventory().getItem(hotbarButton)
            );
        }

        if (marked) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClaimItemDrag(InventoryDragEvent event) {
        if (hasClaimMarker(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClaimItemDrop(PlayerDropItemEvent event) {
        if (hasClaimMarker(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClaimItemInteract(PlayerInteractEvent event) {
        if (hasClaimMarker(event.getItem())
                || hasClaimMarker(
                        event.getPlayer().getInventory().getItemInOffHand()
                )) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClaimItemConsume(PlayerItemConsumeEvent event) {
        if (hasClaimMarker(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClaimItemSwap(PlayerSwapHandItemsEvent event) {
        if (hasClaimMarker(event.getMainHandItem())
                || hasClaimMarker(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    /**
     * Reconciles tagged claim items after a player rejoins.
     */
    public void reconcilePlayer(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }

        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();

        boolean changed = false;

        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            UUID escrowId = getClaimMarker(item);

            if (escrowId == null) {
                continue;
            }

            AuctionEscrowRecord escrow;

            try {
                escrow = escrows.findById(escrowId).orElse(null);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning(
                        "Could not load claim escrow "
                                + escrowId + ": " + exception.getMessage()
                );
                continue;
            }

            if (escrow == null
                    || !player.getUniqueId().equals(escrow.getOwnerUuid())) {
                continue;
            }

            AuctionEscrowState state = escrow.getState();

            if (state == AuctionEscrowState.CLAIMABLE) {
                try {
                    boolean transitioned = escrows.transition(
                            escrowId,
                            AuctionEscrowState.CLAIMABLE,
                            AuctionEscrowState.RELEASED,
                            System.currentTimeMillis()
                    );

                    if (!transitioned) {
                        state = escrows.findById(escrowId)
                                .map(AuctionEscrowRecord::getState)
                                .orElse(state);
                    } else {
                        state = AuctionEscrowState.RELEASED;
                    }

                } catch (RuntimeException exception) {
                    plugin.getLogger().warning(
                            "Could not reconcile claim escrow "
                                    + escrowId + ": " + exception.getMessage()
                    );
                    continue;
                }
            }

            if (state == AuctionEscrowState.RELEASED) {
                contents[slot] = stripClaimMarker(item);
                changed = true;
            }
        }

        if (changed) {
            inventory.setStorageContents(contents);
            player.saveData();
        }
    }

    private ItemStack tagClaimItem(
            ItemStack source,
            UUID escrowId
    ) {
        ItemStack tagged = source.clone();
        ItemMeta meta = tagged.getItemMeta();

        if (meta == null) {
            throw new IllegalStateException(
                    "Could not create claim item metadata."
            );
        }

        meta.getPersistentDataContainer().set(
                claimKey,
                PersistentDataType.STRING,
                escrowId.toString()
        );

        tagged.setItemMeta(meta);
        return tagged;
    }

    private UUID getClaimMarker(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }

        String value = item.getItemMeta()
                .getPersistentDataContainer()
                .get(claimKey, PersistentDataType.STRING);

        if (value == null) {
            return null;
        }

        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private boolean hasClaimMarker(ItemStack item) {
        return getClaimMarker(item) != null;
    }

    private boolean containsClaimMarker(
            Player player,
            UUID escrowId
    ) {
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (escrowId.equals(getClaimMarker(item))) {
                return true;
            }
        }

        return false;
    }

    private void removeClaimItems(
            Player player,
            UUID escrowId
    ) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();

        boolean changed = false;

        for (int slot = 0; slot < contents.length; slot++) {
            if (escrowId.equals(getClaimMarker(contents[slot]))) {
                contents[slot] = null;
                changed = true;
            }
        }

        if (changed) {
            inventory.setStorageContents(contents);
        }
    }

    private void removeClaimMarkers(
            Player player,
            UUID escrowId
    ) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();

        boolean changed = false;

        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];

            if (!escrowId.equals(getClaimMarker(item))) {
                continue;
            }

            contents[slot] = stripClaimMarker(item);
            changed = true;
        }

        if (changed) {
            inventory.setStorageContents(contents);
        }
    }

    private ItemStack stripClaimMarker(ItemStack source) {
        if (source == null || !source.hasItemMeta()) {
            return source;
        }

        ItemStack clean = source.clone();
        ItemMeta meta = clean.getItemMeta();

        meta.getPersistentDataContainer().remove(claimKey);
        clean.setItemMeta(meta);

        return clean;
    }

    private static boolean isClaimableStatus(
            AuctionListingStatus status
    ) {
        return status == AuctionListingStatus.CANCELLED
                || status == AuctionListingStatus.EXPIRED;
    }

    /**
     * Tagged claim items do not merge with ordinary untagged stacks.
     * This preflight therefore checks space for the tagged stack itself.
     */
    private boolean canFitTaggedItem(
            PlayerInventory inventory,
            ItemStack incoming
    ) {
        ItemStack[] contents = inventory.getStorageContents();

        int remaining = incoming.getAmount();
        int maxStack = Math.min(
                incoming.getMaxStackSize(),
                inventory.getMaxStackSize()
        );

        for (ItemStack existing : contents) {
            if (existing == null
                    || existing.getType().isAir()
                    || !existing.isSimilar(incoming)) {
                continue;
            }

            int limit = Math.min(
                    existing.getMaxStackSize(),
                    maxStack
            );

            int available = Math.max(
                    0,
                    limit - existing.getAmount()
            );

            remaining -= Math.min(remaining, available);

            if (remaining <= 0) {
                return true;
            }
        }

        for (ItemStack existing : contents) {
            if (existing != null && !existing.getType().isAir()) {
                continue;
            }

            remaining -= Math.min(remaining, maxStack);

            if (remaining <= 0) {
                return true;
            }
        }

        return remaining <= 0;
    }
            }
