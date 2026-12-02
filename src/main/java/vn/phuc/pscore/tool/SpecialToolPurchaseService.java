package vn.phuc.pscore.tool;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.TransactionType;

import java.util.Map;

public final class SpecialToolPurchaseService {

    private final EconomyService economy;
    private final SpecialToolFactory factory;

    public SpecialToolPurchaseService(
            EconomyService economy,
            SpecialToolFactory factory
    ) {
        this.economy = economy;
        this.factory = factory;
    }

    public boolean purchase(Player player, SpecialToolType type) {
        Money price = Money.of(type.getPrice());

        try {
            economy.withdraw(
                    player.getUniqueId(),
                    player.getName(),
                    price,
                    TransactionType.SHOP_PURCHASE,
                    "Mua công cụ đặc biệt: " + type.getId()
            );
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cBạn không đủ tiền hoặc giao dịch không thành công."
            );
            return false;
        }

        ItemStack tool = factory.create(type);
        Map<Integer, ItemStack> overflow =
                player.getInventory().addItem(tool);

        for (ItemStack item : overflow.values()) {
            player.getWorld().dropItemNaturally(
                    player.getLocation(),
                    item
            );
        }

        player.sendMessage(
                "§aBạn đã mua §e"
                        + type.getDisplayName()
                        + " §avới giá §6"
                        + price
                        + "§a. Thời hạn sử dụng: §e12 giờ."
        );

        return true;
    }
}
