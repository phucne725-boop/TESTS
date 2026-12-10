package vn.phuc.pscore.sell.menu;

import java.util.ArrayList;
import java.util.List;

public final class SellMenuLayout {

    private SellMenuLayout() {
    }

    public static List<Integer> depositSlots() {
        List<Integer> slots = new ArrayList<>(
                SellMenuSettings.DEPOSIT_SLOT_COUNT
        );

        for (int slot = 0;
             slot < SellMenuSettings.DEPOSIT_SLOT_COUNT;
             slot++) {
            slots.add(slot);
        }

        return List.copyOf(slots);
    }

    public static boolean isDepositSlot(int slot) {
        return SellMenuSettings.isDepositSlot(slot);
    }
}
