package vn.phuc.pscore.auction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class AuctionMenuLayout {

    private static final List<Integer> LISTING_SLOTS;

    static {
        List<Integer> slots = new ArrayList<>();

        for (int row = 1; row <= 4; row++) {
            for (int column = 1; column <= 7; column++) {
                slots.add(row * 9 + column);
            }
        }

        LISTING_SLOTS = Collections.unmodifiableList(slots);
    }

    private AuctionMenuLayout() {
    }

    public static List<Integer> getListingSlots() {
        return LISTING_SLOTS;
    }
}
