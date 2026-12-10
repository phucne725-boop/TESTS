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

/** Shows the configured unit price only; it never calculates a stack total. */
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

        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cConsole cần chỉ định vật phẩm.");
                return true;
            }

            ItemStack hand = player.getInventory().getItemInMainHand();

            if (hand.getType().isAir()) {
                sender.sendMessage(
                        "§cBạn cần cầm vật phẩm muốn xem giá."
                );
                return true;
            }

            material = hand.getType();

        } else {
            if (args.length != 1) {
                sender.sendMessage("§cCách dùng: /worth [item]");
                return true;
            }

            Optional<Material> resolved =
                    SellMaterialResolver.resolve(args[0]);

            if (resolved.isEmpty()) {
                sender.sendMessage("§cVật phẩm không hợp lệ.");
                return true;
            }

            material = resolved.get();
        }

        Optional<Money> price = catalog.getSellPrice(material);

        if (price.isEmpty()) {
            sender.sendMessage(
                    "§cVật phẩm này hiện không thể bán."
            );
            return true;
        }

        sender.sendMessage(
                "§8[§aPS-SMP§8] §f"
                        + material.name()
                        + " §7| Giá: §a"
                        + MoneyFormatter.format(price.get())
        );

        return true;
    }
}
