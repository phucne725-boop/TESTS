package vn.phuc.pscore.tool;

import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.TransactionType;
import vn.phuc.pscore.sell.SellPriceCatalog;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class ChestSellService {

    private final SellPriceCatalog prices;
    private final EconomyService economy;
    private final SpecialToolItemService specialTools;

    public ChestSellService(
            SellPriceCatalog prices,
            EconomyService economy,
            SpecialToolItemService specialTools
    ) {
        this.prices = prices;
        this.economy = economy;
        this.specialTools = specialTools;
    }

    public ChestSellResult sell(
            Player player,
            Container container
    ) {
        Inventory inventory = container.getInventory();
        ItemStack[] original = cloneContents(inventory);
        Map<Integer, ItemStack> remaining = new HashMap<>();

        long total = 0L;
        int stacks = 0;
        int amount = 0;

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);

            if (item == null || item.getType().isAir()) {
                continue;
            }

            if (specialTools.isSpecialTool(item)) {
                continue;
            }

            Optional<Money> unitPrice =
                    prices.getSellPrice(item.getType());

            if (unitPrice.isEmpty() || unitPrice.get().isZero()) {
                continue;
            }

            try {
                long lineValue = Math.multiplyExact(
                        unitPrice.get().getAmount(),
                        item.getAmount()
                );

                total = Math.addExact(total, lineValue);
            } catch (ArithmeticException exception) {
                return ChestSellResult.failure(
                        "Tổng giá trị vật phẩm vượt giới hạn giao dịch."
                );
            }

            stacks++;
            amount += item.getAmount();
            remaining.put(slot, null);
        }

        if (total <= 0L) {
            return ChestSellResult.failure(
                    "Không có vật phẩm nào trong rương có thể bán."
            );
        }

        try {
            economy.deposit(
                    player.getUniqueId(),
                    player.getName(),
                    Money.of(total),
                    TransactionType.SERVER_SELL,
                    "Bán vật phẩm bằng rìu bán rương"
            );

            for (Integer slot : remaining.keySet()) {
                inventory.setItem(slot, null);
            }

            return ChestSellResult.success(
                    stacks,
                    amount,
                    Money.of(total)
            );

        } catch (RuntimeException exception) {
            inventory.setContents(original);

            return ChestSellResult.failure(
                    "Giao dịch thất bại. Vật phẩm đã được giữ lại trong rương."
            );
        }
    }

    private ItemStack[] cloneContents(Inventory inventory) {
        ItemStack[] source = inventory.getContents();
        ItemStack[] copy = new ItemStack[source.length];

        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] == null ? null : source[i].clone();
        }

        return copy;
    }
}
