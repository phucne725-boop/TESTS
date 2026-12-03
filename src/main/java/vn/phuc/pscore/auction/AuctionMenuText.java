package vn.phuc.pscore.auction;

import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;

import java.util.Locale;

public final class AuctionMenuText {

    private AuctionMenuText() {
    }

    public static String formatMoney(long amount) {
        return MoneyFormatter.format(Money.of(amount));
    }

    public static String filterName(AuctionListingFilter filter) {
        return switch (filter) {
            case ALL -> "Tất cả";
            case SINGLE_ITEM -> "1 vật phẩm";
            case STACK -> "1 stack (16 hoặc 64)";
            case NON_STACKABLE -> "Không thể stack";
            case SHULKER -> "Shulker";
        };
    }

    public static String sortName(AuctionSortOrder sortOrder) {
        return switch (sortOrder) {
            case CHEAPEST -> "Giá thấp nhất";
            case HIGHEST -> "Giá cao nhất";
            case NEWEST -> "Đăng gần đây";
            case OLDEST -> "Đăng lâu nhất";
        };
    }

    public static String materialName(String materialKey) {
        if (materialKey == null || materialKey.isBlank()) {
            return "Không rõ vật phẩm";
        }

        String name = materialKey
                .replace("minecraft:", "")
                .replace('_', ' ')
                .toLowerCase(Locale.ROOT);

        StringBuilder result = new StringBuilder();

        for (String word : name.split("\\s+")) {
            if (word.isBlank()) {
                continue;
            }

            if (!result.isEmpty()) {
                result.append(' ');
            }

            result.append(Character.toUpperCase(word.charAt(0)));

            if (word.length() > 1) {
                result.append(word.substring(1));
            }
        }

        return result.toString();
    }
}
