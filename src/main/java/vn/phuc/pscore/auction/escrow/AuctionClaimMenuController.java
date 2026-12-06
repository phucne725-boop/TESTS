package vn.phuc.pscore.auction.escrow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.AuctionListing;
import vn.phuc.pscore.auction.AuctionMenuController;
import vn.phuc.pscore.auction.AuctionMenuHolder;
import vn.phuc.pscore.auction.AuctionMenuItemFactory;
import vn.phuc.pscore.auction.AuctionMenuLayout;
import vn.phuc.pscore.auction.AuctionMenuText;
import vn.phuc.pscore.auction.AuctionMenuSettings;
import vn.phuc.pscore.sound.SoundCue;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class AuctionClaimMenuController implements Listener {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private static final int MAIN_MENU_CLAIM_SLOT = 8;

    private static final int INVENTORY_SIZE = 54;
    private static final int PAGE_SIZE = AuctionMenuSettings.PAGE_SIZE;

    private static final int PREVIOUS_SLOT = 45;
    private static final int BACK_SLOT = 49;
    private static final int NEXT_SLOT = 53;

    private final PSCore plugin;
    private final AuctionClaimService claimService;
    private final AuctionMenuController mainMenuController;

    public AuctionClaimMenuController(
            PSCore plugin,
            AuctionClaimService claimService,
            AuctionMenuController mainMenuController
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.claimService = Objects.requireNonNull(
                claimService,
                "claimService"
        );
        this.mainMenuController = Objects.requireNonNull(
                mainMenuController,
                "mainMenuController"
        );
    }

    /**
     * Adds the claim button to the existing /ah inventory.
     *
     * Slot 8 is outside the existing listing grid and control row.
     */
    @EventHandler
    public void onMainMenuOpen(InventoryOpenEvent event) {
        Inventory inventory = event.getInventory();

        if (!(inventory.getHolder() instanceof AuctionMenuHolder holder)) {
            return;
        }

        int amount = claimService.getClaimableListings(
                holder.getPlayerUuid()
        ).size();

        inventory.setItem(
                MAIN_MENU_CLAIM_SLOT,
                AuctionMenuItemFactory.button(
                        Material.ENDER_CHEST,
                        "§aVật phẩm chờ nhận §7(" + amount + ")",
                        List.of(
                                "§7Nhận vật phẩm từ tin đã hủy",
                                "§7hoặc tin đăng đã hết hạn",
                                "§eNhấn để mở kho nhận"
                        )
                )
        );
    }

    /**
     * Opens the claim GUI from the main AH menu.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMainMenuClaimClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof AuctionMenuHolder holder)) {
            return;
        }

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (event.getClickedInventory() != top
                || event.getRawSlot() != MAIN_MENU_CLAIM_SLOT
                || !holder.getPlayerUuid().equals(player.getUniqueId())) {
            return;
        }

        event.setCancelled(true);

        Bukkit.getScheduler().runTask(
                plugin,
                () -> {
                    if (player.isOnline()) {
                        openClaimMenu(player, 0);
                    }
                }
        );
    }

    /**
     * Handles claim GUI buttons and listing selections.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClaimMenuClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof AuctionClaimMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!holder.getPlayerUuid().equals(player.getUniqueId())
                || event.getClickedInventory() != top) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot == PREVIOUS_SLOT) {
            openClaimMenu(
                    player,
                    Math.max(0, holder.getPageIndex() - 1)
            );
            return;
        }

        if (slot == BACK_SLOT) {
            mainMenuController.refresh(player);
            return;
        }

        if (slot == NEXT_SLOT) {
            int total = claimService.getClaimableListings(
                    player.getUniqueId()
            ).size();

            int totalPages = getTotalPages(total);

            if (holder.getPageIndex() + 1 < totalPages) {
                openClaimMenu(
                        player,
                        holder.getPageIndex() + 1
                );
            }

            return;
        }

        UUID listingId = holder.getListingId(slot).orElse(null);

        if (listingId == null) {
            return;
        }

        boolean claimed;

        try {
            claimed = claimService.claim(player, listingId);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not claim auction listing "
                            + listingId + ": " + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể nhận vật phẩm lúc này. "
                            + "Hãy thử lại sau."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );

            openClaimMenu(
                    player,
                    holder.getPageIndex()
            );
            return;
        }

        if (claimed) {
            player.sendMessage(
                    "§aĐã nhận vật phẩm thành công!"
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );
        } else {
            player.sendMessage(
                    "§cChưa thể nhận vật phẩm. "
                            + "Hãy kiểm tra chỗ trống trong túi đồ "
                            + "hoặc thử lại sau."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }

        int remaining = claimService.getClaimableListings(
                player.getUniqueId()
        ).size();

        int lastPage = Math.max(
                0,
                getTotalPages(remaining) - 1
        );

        openClaimMenu(
                player,
                Math.min(holder.getPageIndex(), lastPage)
        );
    }

    @EventHandler
    public void onClaimMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof AuctionClaimMenuHolder) {
            event.setCancelled(true);
        }
    }

    public void openClaimMenu(
            Player player,
            int requestedPage
    ) {
        if (player == null || !player.isOnline()) {
            return;
        }

        List<AuctionListing> listings =
                claimService.getClaimableListings(
                        player.getUniqueId()
                );

        int totalPages = getTotalPages(listings.size());

        int pageIndex = Math.max(
                0,
                Math.min(requestedPage, totalPages - 1)
        );

        AuctionClaimMenuHolder holder =
                new AuctionClaimMenuHolder(
                        player.getUniqueId(),
                        pageIndex
                );

        Inventory inventory = Bukkit.createInventory(
                holder,
                INVENTORY_SIZE,
                LEGACY.deserialize("§8Vật phẩm chờ nhận")
        );

        holder.bindInventory(inventory);

        renderListings(
                inventory,
                holder,
                listings,
                pageIndex
        );

        renderControls(
                inventory,
                pageIndex,
                totalPages,
                listings.size()
        );

        player.openInventory(inventory);
    }

    private void renderListings(
            Inventory inventory,
            AuctionClaimMenuHolder holder,
            List<AuctionListing> listings,
            int pageIndex
    ) {
        List<Integer> slots = AuctionMenuLayout.getListingSlots();

        int start = pageIndex * PAGE_SIZE;
        int end = Math.min(
                listings.size(),
                start + PAGE_SIZE
        );

        int visibleIndex = 0;

        for (int index = start; index < end; index++) {
            AuctionListing listing = listings.get(index);
            int slot = slots.get(visibleIndex++);

            inventory.setItem(
                    slot,
                    createClaimItem(listing)
            );

            holder.setListing(
                    slot,
                    listing.getListingId()
            );
        }

        if (listings.isEmpty()) {
            inventory.setItem(
                    22,
                    AuctionMenuItemFactory.button(
                            Material.BARRIER,
                            "§cKhông có vật phẩm chờ nhận",
                            List.of(
                                    "§7Tin đăng bị hủy hoặc hết hạn",
                                    "§7sẽ xuất hiện tại đây"
                            )
                    )
            );
        }
    }

    private ItemStack createClaimItem(AuctionListing listing) {
        ItemStack item = listing.getItemData().toItemStack();
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        meta.displayName(
                LEGACY.deserialize(
                        "§aChờ nhận: §f"
                                + AuctionMenuText.materialName(
                                        listing.getItemData().getMaterialKey()
                                )
                )
        );

        List<Component> lore = new ArrayList<>();

        lore.add(LEGACY.deserialize(
                "§7Số lượng: §f" + listing.getQuantity()
        ));

        lore.add(LEGACY.deserialize(
                "§7Mã tin: §f"
                        + listing.getListingId()
        ));

        lore.add(LEGACY.deserialize(
                "§7Trạng thái: §eChờ nhận"
        ));

        lore.add(LEGACY.deserialize(
                "§aNhấn để nhận vật phẩm"
        ));

        meta.lore(lore);
        item.setItemMeta(meta);

        return item;
    }

    private void renderControls(
            Inventory inventory,
            int pageIndex,
            int totalPages,
            int totalItems
    ) {
        inventory.setItem(
                4,
                AuctionMenuItemFactory.button(
                        Material.ENDER_CHEST,
                        "§aKho vật phẩm chờ nhận",
                        List.of(
                                "§7Tổng số tin: §f" + totalItems,
                                "§7Trang: §f"
                                        + (pageIndex + 1)
                                        + "§7/§f" + totalPages
                        )
                )
        );

        inventory.setItem(
                PREVIOUS_SLOT,
                AuctionMenuItemFactory.button(
                        Material.ARROW,
                        "§eTrang trước",
                        List.of("§7Quay lại trang trước")
                )
        );

        inventory.setItem(
                BACK_SLOT,
                AuctionMenuItemFactory.button(
                        Material.BARRIER,
                        "§cQuay lại AH",
                        List.of("§7Trở về giao diện đấu giá")
                )
        );

        inventory.setItem(
                NEXT_SLOT,
                AuctionMenuItemFactory.button(
                        Material.ARROW,
                        "§eTrang tiếp",
                        List.of("§7Đi tới trang tiếp theo")
                )
        );
    }

    private int getTotalPages(int totalItems) {
        return Math.max(
                1,
                (int) Math.ceil(
                        (double) totalItems / PAGE_SIZE
                )
        );
    }
            }
