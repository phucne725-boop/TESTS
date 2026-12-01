package vn.phuc.pscore.sell.menu;

import java.util.ArrayList;
import java.util.List;

public final class SellMenuLayout {

    private SellMenuLayout() {
    }

    public static List<Integer> itemSlots() {
        List<Integer> slots = new ArrayList<>();

        for (int slot = 0; slot < SellMenuSettings.PAGE_SIZE; slot++) {
            slots.add(slot);
        }

        return List.copyOf(slots);
    }
}
