package vn.phuc.pscore.tool;

import vn.phuc.pscore.economy.Money;

public record ChestSellResult(
        boolean successful,
        int itemStacks,
        int itemAmount,
        Money earned,
        String message
) {

    public static ChestSellResult failure(String message) {
        return new ChestSellResult(
                false,
                0,
                0,
                Money.ZERO,
                message
        );
    }

    public static ChestSellResult success(
            int itemStacks,
            int itemAmount,
            Money earned
    ) {
        return new ChestSellResult(
                true,
                itemStacks,
                itemAmount,
                earned,
                "Đã bán vật phẩm trong rương."
        );
    }
}
