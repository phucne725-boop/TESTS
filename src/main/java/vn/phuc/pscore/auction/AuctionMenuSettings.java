package vn.phuc.pscore.auction;

import java.util.List;

public final class AuctionMenuSettings {

    public static final int INVENTORY_SIZE = 54;
    public static final int PAGE_SIZE = 28;

    public static final String MENU_TITLE = "§8Đấu giá";

    public static final int PREVIOUS_PAGE_SLOT = 45;
    public static final int QUICK_BUY_SLOT = 46;
    public static final int FILTER_SLOT = 47;
    public static final int SORT_SLOT = 48;
    public static final int SEARCH_SLOT = 49;
    public static final int OWN_LISTINGS_SLOT = 50;
    public static final int SELL_SLOT = 51;
    public static final int CLOSE_SLOT = 52;
    public static final int NEXT_PAGE_SLOT = 53;

    public static final int SELL_MENU_SIZE = 27;
    public static final String SELL_MENU_TITLE = "§8Đăng bán AH";

    public static final List<Integer> SELL_ITEM_SLOTS = List.of(
            10, 11, 12, 14, 15, 16
    );

    public static final int SELL_CANCEL_SLOT = 18;
    public static final int SELL_CONFIRM_SLOT = 22;
    public static final int SELL_INFO_SLOT = 4;

    private AuctionMenuSettings() {
    }
}
