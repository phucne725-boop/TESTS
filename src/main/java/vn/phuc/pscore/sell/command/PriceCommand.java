package vn.phuc.pscore.sell.command;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.economy.MoneyParser;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sell.SellMaterialResolver;
import vn.phuc.pscore.sell.SellPriceAdminService;
import vn.phuc.pscore.sell.SellPriceChangeResult;
import vn.phuc.pscore.sell.SellPriceMaterialPolicy;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/** /price supports material names with spaces, such as /price mossy cobblestone 250. */
public final class PriceCommand implements CommandExecutor {

    private final SellPriceAdminService adminService;
    private final SellPriceMaterialPolicy materialPolicy;

    public PriceCommand(
            SellPriceAdminService adminService,
            SellPriceMaterialPolicy materialPolicy
    ) {
        this.adminService = Objects.requireNonNull(adminService, "adminService");
        this.materialPolicy = Objects.requireNonNull(materialPolicy, "materialPolicy");
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (sender instanceof Player && !RoleDisplayService.canEditPricesFor(sender)) {
            sender.sendMessage(
                    "§cLệnh /price chỉ dành cho Owner, Admin, System hoặc người được cấp quyền riêng."
            );
            return true;
        }

        if (args.length < 2) {
            sendUsage(sender);
            return true;
        }

        String priceInput = args[args.length - 1];
        String materialInput = String.join(
                " ",
                Arrays.copyOf(args, args.length - 1)
        );

        if (materialInput.isBlank()) {
            sendUsage(sender);
            return true;
        }

        Material material = SellMaterialResolver.resolve(materialInput)
                .orElse(null);
        if (material == null) {
            sender.sendMessage("§cKhông tìm thấy vật phẩm: §f" + materialInput);
            sender.sendMessage("§7Ví dụ: §f/price mossy cobblestone 250");
            return true;
        }

        SellPriceMaterialPolicy.Validation validation = materialPolicy.validate(material);
        if (!validation.allowed()) {
            sender.sendMessage("§c" + validation.reason());
            return true;
        }

        final long amount;
        try {
            amount = parsePrice(priceInput);
        } catch (IllegalArgumentException exception) {
            sender.sendMessage("§cGiá không hợp lệ: " + exception.getMessage());
            return true;
        }

        try {
            UUID actorId = sender instanceof Player player
                    ? player.getUniqueId()
                    : null;

            SellPriceChangeResult result = adminService.setPrice(
                    material,
                    Money.of(amount),
                    actorId,
                    sender.getName()
            );

            if (!result.isChanged()) {
                sender.sendMessage("§c" + result.getMessage());
                return true;
            }

            String displayName = SellMaterialResolver.displayName(material);
            if (amount == 0L) {
                sender.sendMessage("§aĐã tắt giá bán của §f" + displayName + "§a.");
            } else {
                sender.sendMessage(
                        "§aĐã đặt giá bán của §f" + displayName
                                + " §alà §e" + MoneyFormatter.format(Money.of(amount))
                );
            }

            if (!result.isAuditSaved()) {
                sender.sendMessage("§cCảnh báo: Không lưu được nhật ký thay đổi giá.");
            }
        } catch (RuntimeException exception) {
            Bukkit.getLogger().warning(
                    "[PSCore] Price command failed for " + sender.getName()
                            + ": " + exception.getMessage()
            );
            sender.sendMessage(
                    "§cKhông thể cập nhật giá vật phẩm. Vui lòng kiểm tra console."
            );
        }
        return true;
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage("§cCách dùng: /price <tên vật phẩm> <giá>");
        sender.sendMessage("§7Ví dụ: §f/price diamond 220");
        sender.sendMessage("§7Ví dụ: §f/price mossy cobblestone 250");
        sender.sendMessage("§7Có thể dùng tên có khoảng trắng hoặc dấu gạch dưới.");
        sender.sendMessage("§7Nhập 0 để ngừng bán vật phẩm.");
    }

    private static long parsePrice(String input) {
        if (input != null && "0".equals(input.trim())) {
            return 0L;
        }
        return MoneyParser.parsePositive(input).getAmount();
    }
                    }
