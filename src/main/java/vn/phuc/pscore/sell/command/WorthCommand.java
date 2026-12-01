package vn.phuc.pscore.sell.command;

import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.sell.SellMaterialResolver;
import vn.phuc.pscore.sell.SellPriceCatalog;

import java.util.Objects;
import java.util.Optional;

public final class WorthCommand implements CommandExecutor {

    private final SellPriceCatalog catalog;

    public WorthCommand(SellPriceCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        Material material;
        int amount = 1;

        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cConsole cần chỉ định vật phẩm.");
                return true;
            }

            ItemStack hand = player.getInventory().getItemInMainHand();

            if (hand.getType().isAir()) {
                sender.sendMessage("§cBạn cần cầm vật phẩm muốn xem giá.");
                return true;
            }

            material = hand.getType();
            amount = hand.getAmount();
        } else {
            Optional<Material> resolved =
                    SellMaterialResolver.resolve(args[0]);

            if (resolved.isEmpty()) {
                sender.sendMessage("§cVật phẩm không hợp lệ.");
                return true;
            }

            material = resolved.get();

            if (args.length >= 2) {
                try {
                    amount = Integer.parseInt(args[1]);
                } catch (NumberFormatException exception) {
                    sender.sendMessage("§cSố lượng không hợp lệ.");
                    return true;
                }
            }

            if (args.length > 2 || amount <= 0) {
                sender.sendMessage("§cCách dùng: /worth [item] [số lượng]");
                return true;
            }
        }

        Optional<Money> unitPrice = catalog.getSellPrice(material);

        if (unitPrice.isEmpty()) {
            sender.sendMessage("§cVật phẩm này hiện không thể bán.");
            return true;
        }

        try {
            Money total = Money.of(
                    Math.multiplyExact(unitPrice.get().getAmount(), amount)
            );

            sender.sendMessage("§8[§aPS-SMP§8] §f"
                    + material.name()
                    + " x" + amount
                    + " §7| Đơn giá: §a"
                    + MoneyFormatter.format(unitPrice.get())
                    + " §7| Tổng: §a"
                    + MoneyFormatter.format(total));
        } catch (ArithmeticException exception) {
            sender.sendMessage("§cGiá trị quá lớn.");
        }

        return true;
    }
}
