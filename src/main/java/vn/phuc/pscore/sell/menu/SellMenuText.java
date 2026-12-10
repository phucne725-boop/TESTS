package vn.phuc.pscore.sell.menu;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;

import java.util.Locale;

public final class SellMenuText {

    private SellMenuText() {
    }

    public static String title(SellMenuType type) {
        return type == SellMenuType.CONFIRM
                ? "§8PS-Smp » Xác nhận bán"
                : "§8PS-Smp » Bỏ vật phẩm để bán";
    }

    public static String materialName(Material material) {
        String name = material.name()
                .toLowerCase(Locale.ROOT)
                .replace('_', ' ');

        StringBuilder result = new StringBuilder();

        for (String word : name.split(" ")) {
            if (!result.isEmpty()) {
                result.append(' ');
            }

            if (!word.isEmpty()) {
                result.append(
                        Character.toUpperCase(word.charAt(0))
                ).append(word.substring(1));
            }
        }

        return result.toString();
    }

    public static String money(Money money) {
        return MoneyFormatter.format(money);
    }
}
