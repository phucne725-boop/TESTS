package vn.phuc.pscore.economy.command;

import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;

public final class EconomyCommandFormatter {

    private EconomyCommandFormatter() {
    }

    public static String money(Money money) {
        return MoneyFormatter.format(money);
    }

    public static String fullMoney(Money money) {
        return MoneyFormatter.formatFull(money);
    }

    public static String playtime(long seconds) {
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long remainingMinutes = minutes % 60;

        if (hours > 0) {
            return hours + " giờ " + remainingMinutes + " phút";
        }

        return remainingMinutes + " phút";
    }
}
