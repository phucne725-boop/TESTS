package vn.phuc.pscore.tool;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.TransactionType;
import vn.phuc.pscore.role.RoleDisplayService;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Performs a rank check again at the actual purchase boundary. */
public final class SpecialToolPurchaseService {

    private final EconomyService economy;
    private final SpecialToolFactory factory;
    private final RoleDisplayService roles;

    public SpecialToolPurchaseService(
            EconomyService economy,
            SpecialToolFactory factory,
            RoleDisplayService roles
    ) {
        this.economy = Objects.requireNonNull(economy, "economy");
        this.factory = Objects.requireNonNull(factory, "factory");
        this.roles = Objects.requireNonNull(roles, "roles");
    }

    public boolean purchase(Player player, SpecialToolType type) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(type, "type");

        if (!player.isOnline()) {
            return false;
        }
        if (!roles.hasAnyRole(player)) {
            player.sendMessage("§cBạn cần có rank còn hiệu lực để mua công cụ đặc biệt.");
            return false;
        }

        Money price = Money.of(type.getPrice());
        final ItemStack tool;
        try {
            tool = factory.create(type);
        } catch (RuntimeException exception) {
            player.sendMessage("§cKhông thể tạo công cụ. Bạn chưa bị trừ tiền.");
            return false;
        }

        try {
            economy.withdraw(
                    player.getUniqueId(),
                    player.getName(),
                    price,
                    TransactionType.SHOP_PURCHASE,
                    "Mua công cụ đặc biệt: " + type.getId()
            );
        } catch (RuntimeException exception) {
            player.sendMessage("§cBạn không đủ tiền hoặc giao dịch không thành công.");
            return false;
        }

        Map<Integer, ItemStack> overflow = player.getInventory().addItem(tool);
        for (ItemStack item : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), item);
        }

        String formattedPrice = NumberFormat.getIntegerInstance(
                Locale.forLanguageTag("vi-VN")
        ).format(type.getPrice());
        player.sendMessage("§aBạn đã mua §e" + type.getDisplayName()
                + " §avới giá §6" + formattedPrice + "$"
                + "§a. Thời hạn sử dụng: §e12 giờ.");
        return true;
    }
}
