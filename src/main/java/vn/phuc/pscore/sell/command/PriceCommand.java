package vn.phuc.pscore.sell.command;

import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.sell.SellMaterialResolver;
import vn.phuc.pscore.sell.SellPriceAdminService;
import vn.phuc.pscore.sell.SellPriceChangeResult;
import vn.phuc.pscore.sell.SellPriceMaterialPolicy;
import vn.phuc.pscore.staff.StaffModeAccess;

import java.util.Objects;
import java.util.Optional;

public final class PriceCommand implements CommandExecutor {

    private final SellPriceAdminService adminService;
    private final SellPriceMaterialPolicy materialPolicy;

    public PriceCommand(
            SellPriceAdminService adminService,
            SellPriceMaterialPolicy materialPolicy
    ) {
        this.adminService = Objects.requireNonNull(adminService);
        this.materialPolicy = Objects.requireNonNull(materialPolicy);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!sender.isOp()
                && !sender.hasPermission("pscore.admin")) {
            sender.sendMessage(
                    "§cBạn không có quyền sử dụng lệnh này."
            );
            return true;
        }

        if (!StaffModeAccess.hasActiveMode(sender)) {
            sender.sendMessage(
                    "§cBạn cần bật Staff Mode bằng /staffon trước khi dùng /price."
            );
            return true;
        }

        if (args.length != 2) {
            sender.sendMessage(
                    "§cCách dùng: /price <item> <giá>"
            );
            sender.sendMessage(
                    "§7Ví dụ: /price DIAMOND 220"
            );
            sender.sendMessage(
                    "§7Nhập 0 để ngừng bán vật phẩm."
            );
            return true;
        }

        Optional<Material> resolved =
                SellMaterialResolver.resolve(args[0]);

        if (resolved.isEmpty()) {
            sender.sendMessage(
                    "§cVật phẩm không hợp lệ."
            );
            return true;
        }

        Material material = resolved.get();

        SellPriceMaterialPolicy.Validation validation =
                materialPolicy.validate(material);

        if (!validation.allowed()) {
            sender.sendMessage(
                    "§c" + validation.reason()
            );
            return true;
        }

        final long amount;

        try {
            amount = parsePrice(args[1]);
        } catch (IllegalArgumentException exception) {
            sender.sendMessage(
                    "§cGiá không hợp lệ: " + exception.getMessage()
            );
            return true;
        }

        try {
            UUIDHolder actor = new UUIDHolder(
                    sender instanceof Player player
                            ? player.getUniqueId()
                            : null,
                    sender.getName()
            );

            SellPriceChangeResult result = adminService.setPrice(
                    material,
                    Money.of(amount),
                    actor.uuid(),
                    actor.name()
            );

            if (!result.isChanged()) {
                sender.sendMessage(
                        "§c" + result.getMessage()
                );
                return true;
            }

            if (amount == 0) {
                sender.sendMessage(
                        "§aĐã tắt giá bán của §f"
                                + material.name()
                );
            } else {
                sender.sendMessage(
                        "§aĐã đặt giá §f"
                                + material.name()
                                + " §alà §e"
                                + MoneyFormatter.format(Money.of(amount))
                );
            }

            if (!result.isAuditSaved()) {
                sender.sendMessage(
                        "§cCảnh báo: Không lưu được nhật ký thay đổi giá."
                );
            }

        } catch (RuntimeException exception) {
            sender.sendMessage(
                    "§cKhông thể cập nhật giá vật phẩm."
            );
        }

        return true;
    }

    private static long parsePrice(String input) {
        if ("0".equals(input.trim())) {
            return 0L;
        }

        return vn.phuc.pscore.economy.MoneyParser
                .parsePositive(input)
                .getAmount();
    }

    private record UUIDHolder(
            java.util.UUID uuid,
            String name
    ) {
    }
}
