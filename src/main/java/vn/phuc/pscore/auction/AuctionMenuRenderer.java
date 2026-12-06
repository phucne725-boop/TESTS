package vn.phuc.pscore.auction;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.List;

public final class AuctionMenuRenderer {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private final AuctionListingService listingService;

    public AuctionMenuRenderer(AuctionListingService listingService) {
        this.listingService = listingService;
    }

    public Inventory render(
            Player player,
            AuctionMenuSession session
    ) {
        AuctionMenuHolder holder = new AuctionMenuHolder(
                player.getUniqueId(),
                session.getMenuType()
        );

        String title = session.getMenuType()
                == AuctionMenuType.OWN_LISTINGS
                ? "§8Tin đăng của tôi"
                : AuctionMenuSettings.MENU_TITLE;

        Inventory inventory = Bukkit.createInventory(
                holder,
                AuctionMenuSettings.INVENTORY_SIZE,
                LEGACY.deserialize(title)
        );

        holder.bindInventory(inventory);

        if (session.getMenuType()
                == AuctionMenuType.PUBLIC_LISTINGS) {
            renderPublicListings(
                    inventory,
                    holder,
                    session
            );
        } else {
            renderOwnListings(
                    inventory,
                    holder,
                    player
            );
        }

        renderControls(
                inventory,
                holder,
                session
        );

        return inventory;
    }

    private void renderPublicListings(
            Inventory inventory,
            AuctionMenuHolder holder,
            AuctionMenuSession session
    ) {
        AuctionListingPage page = listingService.getActivePage(
                session.getFilter(),
                session.getSortOrder(),
                new AuctionListingSearch(
                        session.getSearchQuery()
                ),
                session.getPageIndex(),
                AuctionMenuSettings.PAGE_SIZE
        );

        List<AuctionListing> listings = page.getListings();
        List<Integer> slots = AuctionMenuLayout.getListingSlots();

        for (int index = 0;
             index < listings.size() && index < slots.size();
             index++) {

            AuctionListing listing = listings.get(index);
            int slot = slots.get(index);

            inventory.setItem(
                    slot,
                    AuctionMenuItemFactory.listing(
                            listing,
                            session.isQuickBuyEnabled()
                    )
            );

            holder.setListing(
                    slot,
                    listing.getListingId()
            );
        }

        inventory.setItem(
                4,
                AuctionMenuItemFactory.button(
                        Material.GOLD_INGOT,
                        "§6Chợ đấu giá",
                        List.of(
                                "§7Trang: §f"
                                        + (page.getPageIndex() + 1)
                                        + "§7/§f"
                                        + page.getTotalPages(),
                                "§7Tin đăng: §f"
                                        + page.getTotalItems(),
                                session.getSearchQuery().isBlank()
                                        ? "§7Tìm kiếm: §fKhông có"
                                        : "§7Tìm kiếm: §f"
                                                + session.getSearchQuery(),
                                "§7Bộ lọc: §f"
                                        + AuctionMenuText.filterName(
                                                session.getFilter()
                                        ),
                                "§7Sắp xếp: §f"
                                        + AuctionMenuText.sortName(
                                                session.getSortOrder()
                                        )
                        )
                )
        );
    }

    private void renderOwnListings(
            Inventory inventory,
            AuctionMenuHolder holder,
            Player player
    ) {
        List<AuctionListing> listings =
                listingService.getActiveListingsBySeller(
                        player.getUniqueId()
                );

        List<Integer> slots = AuctionMenuLayout.getListingSlots();

        for (int index = 0;
             index < listings.size() && index < slots.size();
             index++) {

            AuctionListing listing = listings.get(index);
            int slot = slots.get(index);

            inventory.setItem(
                    slot,
                    AuctionMenuItemFactory.listing(
                            listing,
                            false
                    )
            );

            holder.setListing(
                    slot,
                    listing.getListingId()
            );
        }

        inventory.setItem(
                4,
                AuctionMenuItemFactory.button(
                        Material.CHEST,
                        "§6Tin đăng của tôi",
                        List.of(
                                "§7Đang bán: §f" + listings.size(),
                                "§eNhấn cùng một tin 2 lần trong 5 giây",
                                "§eđể hủy đăng và chuyển vật phẩm vào kho claim"
                        )
                )
        );
    }

    private void renderControls(
            Inventory inventory,
            AuctionMenuHolder holder,
            AuctionMenuSession session
    ) {
        setButton(
                inventory,
                holder,
                AuctionMenuSettings.PREVIOUS_PAGE_SLOT,
                AuctionMenuAction.PREVIOUS_PAGE,
                Material.ARROW,
                "§eTrang trước",
                List.of("§7Quay lại trang trước")
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.QUICK_BUY_SLOT,
                AuctionMenuAction.TOGGLE_QUICK_BUY,
                session.isQuickBuyEnabled()
                        ? Material.LIME_DYE
                        : Material.GRAY_DYE,
                session.isQuickBuyEnabled()
                        ? "§a☑ Quick Buy"
                        : "§c☐ Quick Buy",
                List.of(
                        "§7Khi bật: nhấn tin đăng để mua ngay",
                        "§7Khi tắt: nhấn 2 lần để xác nhận",
                        session.isQuickBuyEnabled()
                                ? "§aTrạng thái: Đang bật"
                                : "§cTrạng thái: Đang tắt"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.FILTER_SLOT,
                AuctionMenuAction.CHANGE_FILTER,
                Material.COMPARATOR,
                "§bBộ lọc",
                List.of(
                        "§7Hiện tại: §f"
                                + AuctionMenuText.filterName(
                                        session.getFilter()
                                ),
                        "§eNhấn để đổi bộ lọc"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.SORT_SLOT,
                AuctionMenuAction.CHANGE_SORT,
                Material.HOPPER,
                "§bSắp xếp",
                List.of(
                        "§7Hiện tại: §f"
                                + AuctionMenuText.sortName(
                                        session.getSortOrder()
                                ),
                        "§eNhấn để đổi cách sắp xếp"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.SEARCH_SLOT,
                AuctionMenuAction.SEARCH,
                Material.OAK_SIGN,
                "§eTìm kiếm",
                List.of(
                        "§7Từ khóa: §f"
                                + (session.getSearchQuery().isBlank()
                                ? "Chưa có"
                                : session.getSearchQuery()),
                        "§eNhấn để nhập từ khóa"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.OWN_LISTINGS_SLOT,
                AuctionMenuAction.OWN_LISTINGS,
                Material.CHEST,
                "§6Tin đăng của tôi",
                List.of("§7Mở phần quản lý tin đăng")
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.SELL_SLOT,
                AuctionMenuAction.SELL_LISTING,
                Material.EMERALD,
                "§aĐăng bán (6 ô)",
                List.of(
                        "§7Mở giao diện đăng tối đa 6 stack riêng biệt",
                        "§7Xác nhận rồi nhập giá cho từng stack",
                        "§7Mỗi stack tạo một tin đăng độc lập",
                        "§eLệnh riêng: /ah sell <giá> để bán vật phẩm đang cầm"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.CLOSE_SLOT,
                AuctionMenuAction.CLOSE,
                Material.BARRIER,
                "§cĐóng",
                List.of("§7Đóng giao diện")
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.NEXT_PAGE_SLOT,
                AuctionMenuAction.NEXT_PAGE,
                Material.ARROW,
                "§eTrang tiếp",
                List.of("§7Đi tới trang tiếp theo")
        );
    }

    private void setButton(
            Inventory inventory,
            AuctionMenuHolder holder,
            int slot,
            AuctionMenuAction action,
            Material material,
            String name,
            List<String> lore
    ) {
        inventory.setItem(
                slot,
                AuctionMenuItemFactory.button(
                        material,
                        name,
                        lore
                )
        );

        holder.setAction(slot, action);
    }
                        }
package vn.phuc.pscore.auction;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.List;

public final class AuctionMenuRenderer {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private final AuctionListingService listingService;

    public AuctionMenuRenderer(AuctionListingService listingService) {
        this.listingService = listingService;
    }

    public Inventory render(
            Player player,
            AuctionMenuSession session
    ) {
        AuctionMenuHolder holder = new AuctionMenuHolder(
                player.getUniqueId(),
                session.getMenuType()
        );

        String title = session.getMenuType()
                == AuctionMenuType.OWN_LISTINGS
                ? "§8Tin đăng của tôi"
                : AuctionMenuSettings.MENU_TITLE;

        Inventory inventory = Bukkit.createInventory(
                holder,
                AuctionMenuSettings.INVENTORY_SIZE,
                LEGACY.deserialize(title)
        );

        holder.bindInventory(inventory);

        if (session.getMenuType()
                == AuctionMenuType.PUBLIC_LISTINGS) {
            renderPublicListings(
                    inventory,
                    holder,
                    session
            );
        } else {
            renderOwnListings(
                    inventory,
                    holder,
                    player
            );
        }

        renderControls(
                inventory,
                holder,
                session
        );

        return inventory;
    }

    private void renderPublicListings(
            Inventory inventory,
            AuctionMenuHolder holder,
            AuctionMenuSession session
    ) {
        AuctionListingPage page = listingService.getActivePage(
                session.getFilter(),
                session.getSortOrder(),
                new AuctionListingSearch(
                        session.getSearchQuery()
                ),
                session.getPageIndex(),
                AuctionMenuSettings.PAGE_SIZE
        );

        List<AuctionListing> listings = page.getListings();
        List<Integer> slots = AuctionMenuLayout.getListingSlots();

        for (int index = 0;
             index < listings.size() && index < slots.size();
             index++) {

            AuctionListing listing = listings.get(index);
            int slot = slots.get(index);

            inventory.setItem(
                    slot,
                    AuctionMenuItemFactory.listing(
                            listing,
                            session.isQuickBuyEnabled()
                    )
            );

            holder.setListing(
                    slot,
                    listing.getListingId()
            );
        }

        inventory.setItem(
                4,
                AuctionMenuItemFactory.button(
                        Material.GOLD_INGOT,
                        "§6Chợ đấu giá",
                        List.of(
                                "§7Trang: §f"
                                        + (page.getPageIndex() + 1)
                                        + "§7/§f"
                                        + page.getTotalPages(),
                                "§7Tin đăng: §f"
                                        + page.getTotalItems(),
                                session.getSearchQuery().isBlank()
                                        ? "§7Tìm kiếm: §fKhông có"
                                        : "§7Tìm kiếm: §f"
                                                + session.getSearchQuery(),
                                "§7Bộ lọc: §f"
                                        + AuctionMenuText.filterName(
                                                session.getFilter()
                                        ),
                                "§7Sắp xếp: §f"
                                        + AuctionMenuText.sortName(
                                                session.getSortOrder()
                                        )
                        )
                )
        );
    }

    private void renderOwnListings(
            Inventory inventory,
            AuctionMenuHolder holder,
            Player player
    ) {
        List<AuctionListing> listings =
                listingService.getActiveListingsBySeller(
                        player.getUniqueId()
                );

        List<Integer> slots = AuctionMenuLayout.getListingSlots();

        for (int index = 0;
             index < listings.size() && index < slots.size();
             index++) {

            AuctionListing listing = listings.get(index);
            int slot = slots.get(index);

            inventory.setItem(
                    slot,
                    AuctionMenuItemFactory.listing(
                            listing,
                            false
                    )
            );

            holder.setListing(
                    slot,
                    listing.getListingId()
            );
        }

        inventory.setItem(
                4,
                AuctionMenuItemFactory.button(
                        Material.CHEST,
                        "§6Tin đăng của tôi",
                        List.of(
                                "§7Đang bán: §f" + listings.size(),
                                "§eNhấn cùng một tin 2 lần trong 5 giây",
                                "§eđể hủy đăng và chuyển vật phẩm vào kho claim"
                        )
                )
        );
    }

    private void renderControls(
            Inventory inventory,
            AuctionMenuHolder holder,
            AuctionMenuSession session
    ) {
        setButton(
                inventory,
                holder,
                AuctionMenuSettings.PREVIOUS_PAGE_SLOT,
                AuctionMenuAction.PREVIOUS_PAGE,
                Material.ARROW,
                "§eTrang trước",
                List.of("§7Quay lại trang trước")
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.QUICK_BUY_SLOT,
                AuctionMenuAction.TOGGLE_QUICK_BUY,
                session.isQuickBuyEnabled()
                        ? Material.LIME_DYE
                        : Material.GRAY_DYE,
                session.isQuickBuyEnabled()
                        ? "§a☑ Quick Buy"
                        : "§c☐ Quick Buy",
                List.of(
                        "§7Khi bật: nhấn tin đăng để mua ngay",
                        "§7Khi tắt: nhấn 2 lần để xác nhận",
                        session.isQuickBuyEnabled()
                                ? "§aTrạng thái: Đang bật"
                                : "§cTrạng thái: Đang tắt"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.FILTER_SLOT,
                AuctionMenuAction.CHANGE_FILTER,
                Material.COMPARATOR,
                "§bBộ lọc",
                List.of(
                        "§7Hiện tại: §f"
                                + AuctionMenuText.filterName(
                                        session.getFilter()
                                ),
                        "§eNhấn để đổi bộ lọc"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.SORT_SLOT,
                AuctionMenuAction.CHANGE_SORT,
                Material.HOPPER,
                "§bSắp xếp",
                List.of(
                        "§7Hiện tại: §f"
                                + AuctionMenuText.sortName(
                                        session.getSortOrder()
                                ),
                        "§eNhấn để đổi cách sắp xếp"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.SEARCH_SLOT,
                AuctionMenuAction.SEARCH,
                Material.OAK_SIGN,
                "§eTìm kiếm",
                List.of(
                        "§7Từ khóa: §f"
                                + (session.getSearchQuery().isBlank()
                                ? "Chưa có"
                                : session.getSearchQuery()),
                        "§eNhấn để nhập từ khóa"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.OWN_LISTINGS_SLOT,
                AuctionMenuAction.OWN_LISTINGS,
                Material.CHEST,
                "§6Tin đăng của tôi",
                List.of("§7Mở phần quản lý tin đăng")
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.SELL_SLOT,
                AuctionMenuAction.SELL_LISTING,
                Material.EMERALD,
                "§aĐăng bán vật phẩm",
                List.of(
                        "§7Cầm vật phẩm muốn bán ở tay chính",
                        "§eNhấn rồi nhập giá vào chat",
                        "§7Hỗ trợ: 1k, 1m, 1b"
                )
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.CLOSE_SLOT,
                AuctionMenuAction.CLOSE,
                Material.BARRIER,
                "§cĐóng",
                List.of("§7Đóng giao diện")
        );

        setButton(
                inventory,
                holder,
                AuctionMenuSettings.NEXT_PAGE_SLOT,
                AuctionMenuAction.NEXT_PAGE,
                Material.ARROW,
                "§eTrang tiếp",
                List.of("§7Đi tới trang tiếp theo")
        );
    }

    private void setButton(
            Inventory inventory,
            AuctionMenuHolder holder,
            int slot,
            AuctionMenuAction action,
            Material material,
            String name,
            List<String> lore
    ) {
        inventory.setItem(
                slot,
                AuctionMenuItemFactory.button(
                        material,
                        name,
                        lore
                )
        );

        holder.setAction(slot, action);
    }
}
