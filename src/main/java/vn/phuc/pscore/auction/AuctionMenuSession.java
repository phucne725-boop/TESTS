package vn.phuc.pscore.auction;

import vn.phuc.pscore.settings.SettingsAccess;

import java.util.Objects;
import java.util.UUID;

public final class AuctionMenuSession {

    private final UUID playerUuid;

    private AuctionMenuType menuType;
    private AuctionListingFilter filter;
    private AuctionSortOrder sortOrder;
    private String searchQuery;
    private int pageIndex;
    private boolean quickBuyEnabled;

    public AuctionMenuSession(UUID playerUuid) {
        this(playerUuid, "");
    }

    public AuctionMenuSession(
            UUID playerUuid,
            String initialSearchQuery
    ) {
        this.playerUuid = Objects.requireNonNull(
                playerUuid,
                "playerUuid"
        );

        this.menuType = AuctionMenuType.PUBLIC_LISTINGS;
        this.filter = AuctionListingFilter.ALL;
        this.sortOrder = AuctionSortOrder.CHEAPEST;
        this.searchQuery = "";
        this.pageIndex = 0;

        this.quickBuyEnabled =
                SettingsAccess.isQuickBuyEnabled(playerUuid);

        setSearchQuery(initialSearchQuery);
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public AuctionMenuType getMenuType() {
        return menuType;
    }

    public void setMenuType(AuctionMenuType menuType) {
        this.menuType = Objects.requireNonNull(
                menuType,
                "menuType"
        );

        this.pageIndex = 0;
    }

    public AuctionListingFilter getFilter() {
        return filter;
    }

    public void nextFilter() {
        filter = filter.next();
        pageIndex = 0;
    }

    public AuctionSortOrder getSortOrder() {
        return sortOrder;
    }

    public void nextSortOrder() {
        sortOrder = sortOrder.next();
        pageIndex = 0;
    }

    public String getSearchQuery() {
        return searchQuery;
    }

    public void setSearchQuery(String searchQuery) {
        this.searchQuery = searchQuery == null
                ? ""
                : searchQuery.trim();

        pageIndex = 0;
    }

    public boolean isQuickBuyEnabled() {
        return quickBuyEnabled;
    }

    public void setQuickBuyEnabled(boolean enabled) {
        this.quickBuyEnabled = enabled;

        SettingsAccess.setQuickBuyEnabled(
                playerUuid,
                enabled
        );
    }

    public void toggleQuickBuy() {
        setQuickBuyEnabled(!quickBuyEnabled);
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public void previousPage() {
        pageIndex = Math.max(
                0,
                pageIndex - 1
        );
    }

    public void nextPage(int totalPages) {
        if (pageIndex + 1 < Math.max(1, totalPages)) {
            pageIndex++;
        }
    }
}
