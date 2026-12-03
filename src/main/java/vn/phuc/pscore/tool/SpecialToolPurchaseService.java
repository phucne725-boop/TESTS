package vn.phuc.pscore.tool;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.TransactionType;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class SpecialToolPurchaseService {

    private final EconomyService economy;
    private final SpecialToolFactory factory;

    public SpecialToolPurchaseService(
            EconomyService economy,
            SpecialToolFactory factory
    ) {
        this.economy = Objects.requireNonNull(economy);
        this.factory = Objects.requireNonNull(factory);
    }

    public boolean purchase(
            Player player,
            SpecialToolType type
    ) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(type);

        if (!player.isOnline()) {
            return false;
        }

        Money price = Money.of(type.getPrice());

        // Tạo vật phẩm trước khi trừ tiền để lỗi tạo item
        // không làm người chơi mất tiền.
        final ItemStack tool;

        try {
            tool = factory.create(type);
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tạo công cụ. Bạn chưa bị trừ tiền."
            );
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
            player.sendMessage(
                    "§cBạn không đủ tiền hoặc giao dịch không thành công."
            );
            return false;
        }

        Map<Integer, ItemStack> overflow =
                player.getInventory().addItem(tool);

        for (ItemStack item : overflow.values()) {
            player.getWorld().dropItemNaturally(
                    player.getLocation(),
                    item
            );
        }

        String formattedPrice =
                NumberFormat.getIntegerInstance(
                        Locale.forLanguageTag("vi-VN")
                ).format(type.getPrice());

        player.sendMessage(
                "§aBạn đã mua §e"
                        + type.getDisplayName()
                        + " §avới giá §6"
                        + formattedPrice
                        + "$"
                        + "§a. Thời hạn sử dụng: §e12 giờ."
        );

        return true;
    }
                }
