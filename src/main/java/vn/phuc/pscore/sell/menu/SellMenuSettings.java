package vn.phuc.pscore.sell.menu;

public final class SellMenuSettings {

    public static final int INVENTORY_SIZE = 27;
    public static final int DEPOSIT_SLOT_COUNT = 18;

    public static final int RETURN_SLOT = 18;
    public static final int PREVIEW_SLOT = 22;
    public static final int CLOSE_SLOT = 26;

    public static final int CONFIRM_SLOT = 11;
    public static final int CANCEL_SLOT = 15;

    public static final int MAX_SELL_SLOTS = DEPOSIT_SLOT_COUNT;

    private SellMenuSettings() {
    }

    public static boolean isDepositSlot(int slot) {
        return slot >= 0
                && slot < DEPOSIT_SLOT_COUNT;
    }
}
