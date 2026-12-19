package vn.phuc.pscore.auction.order;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.auth.AuthFormDefinition;
import vn.phuc.pscore.auth.AuthFormField;
import vn.phuc.pscore.auth.AuthFormProvider;
import vn.phuc.pscore.auth.AuthFormType;
import vn.phuc.pscore.auth.AuthFormSubmission;
import vn.phuc.pscore.auth.FloodgateFormProvider;
import vn.phuc.pscore.auth.FloodgateFormProviderFactory;
import vn.phuc.pscore.auth.PaperDialogFormProvider;
import vn.phuc.pscore.auth.PaperDialogFormProviderFactory;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyParser;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Private Java/Bedrock forms used for Order quantity and unit-price input. */
public final class OrderInputFormService {

    private static final String QUANTITY_FIELD = "order_quantity";
    private static final String PRICE_FIELD = "order_unit_price";

    private final Plugin plugin;
    private final PaperDialogFormProvider paperProvider;
    private final FloodgateFormProvider floodgateProvider;
    private final Map<UUID, AuthFormProvider> activeProviders =
            new ConcurrentHashMap<>();

    public OrderInputFormService(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.paperProvider = PaperDialogFormProviderFactory.create(plugin);
        this.floodgateProvider = new FloodgateFormProviderFactory()
                .create(plugin)
                .orElse(null);
    }

    public boolean openQuantity(
            Player player,
            Consumer<Integer> accepted,
            Runnable cancelled
    ) {
        Objects.requireNonNull(accepted, "accepted");
        Objects.requireNonNull(cancelled, "cancelled");

        AuthFormDefinition definition = new AuthFormDefinition(
                AuthFormType.ORDER_INPUT,
                "Tạo đơn mua - Số lượng",
                "Chọn vật phẩm trước đó. Nhập số lượng nguyên dương cần mua.",
                List.of(new AuthFormField(
                        QUANTITY_FIELD,
                        "Số lượng",
                        "Ví dụ: 64",
                        true,
                        false,
                        10
                )),
                "Tiếp tục",
                "Hủy"
        );

        return open(player, definition, QUANTITY_FIELD, raw -> {
            final int quantity;
            try {
                quantity = Integer.parseInt(raw.trim());
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Số lượng phải là số nguyên.");
            }
            if (quantity <= 0) {
                throw new IllegalArgumentException("Số lượng phải lớn hơn 0.");
            }
            return quantity;
        }, accepted, cancelled);
    }

    public boolean openUnitPrice(
            Player player,
            int quantity,
            Consumer<Money> accepted,
            Runnable cancelled
    ) {
        Objects.requireNonNull(accepted, "accepted");
        Objects.requireNonNull(cancelled, "cancelled");
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive.");
        }

        AuthFormDefinition definition = new AuthFormDefinition(
                AuthFormType.ORDER_INPUT,
                "Tạo đơn mua - Giá",
                "Số lượng: " + quantity
                        + ". Nhập giá cho mỗi vật phẩm, ví dụ 2k, 1.5m hoặc 250.",
                List.of(new AuthFormField(
                        PRICE_FIELD,
                        "Giá mỗi vật phẩm",
                        "Ví dụ: 2k",
                        true,
                        false,
                        32
                )),
                "Xác nhận giá",
                "Hủy"
        );

        return open(player, definition, PRICE_FIELD, raw -> {
            Money price = MoneyParser.parsePositive(raw);
            try {
                Math.multiplyExact((long) quantity, price.getAmount());
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException("Tổng giá trị đơn quá lớn.");
            }
            return price;
        }, accepted, cancelled);
    }

    private <T> boolean open(
            Player player,
            AuthFormDefinition definition,
            String fieldId,
            Parser<T> parser,
            Consumer<T> accepted,
            Runnable cancelled
    ) {
        Objects.requireNonNull(player, "player");
        UUID playerId = player.getUniqueId();
        if (!player.isOnline()) {
            return false;
        }
        if (activeProviders.containsKey(playerId)) {
            player.sendMessage("§cBạn đang có một biểu mẫu khác mở.");
            return false;
        }

        AuthFormProvider provider = findProvider(player);
        if (provider == null) {
            player.sendMessage("§cKhông tìm thấy giao diện nhập liệu phù hợp cho thiết bị của bạn.");
            return false;
        }

        player.closeInventory();
        activeProviders.put(playerId, provider);

        try {
            provider.open(
                    player,
                    definition,
                    submission -> handleSubmission(
                            player,
                            provider,
                            definition,
                            fieldId,
                            parser,
                            accepted,
                            cancelled,
                            submission
                    ),
                    () -> {
                        activeProviders.remove(playerId, provider);
                        if (player.isOnline()) {
                            cancelled.run();
                        }
                    }
            );
            return true;
        } catch (RuntimeException exception) {
            activeProviders.remove(playerId, provider);
            try {
                provider.close(player);
            } catch (RuntimeException closeException) {
                exception.addSuppressed(closeException);
            }
            plugin.getLogger().warning(
                    "Could not open Order input form for " + player.getName()
                            + ": " + exception.getClass().getSimpleName()
            );
            player.sendMessage("§cKhông thể mở biểu mẫu Order. Hãy thử lại.");
            return false;
        }
    }

    private <T> void handleSubmission(
            Player player,
            AuthFormProvider provider,
            AuthFormDefinition definition,
            String fieldId,
            Parser<T> parser,
            Consumer<T> accepted,
            Runnable cancelled,
            AuthFormSubmission submission
    ) {
        UUID playerId = player.getUniqueId();
        activeProviders.remove(playerId, provider);
        char[] input = null;
        try (submission) {
            if (!player.isOnline() || !playerId.equals(submission.getPlayerId())) {
                return;
            }
            input = submission.getSecret(fieldId);
            String raw = new String(input);
            T value = parser.parse(raw);
            accepted.accept(value);
        } catch (IllegalArgumentException exception) {
            if (player.isOnline()) {
                player.sendMessage("§c" + safeMessage(exception));
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        reopen(player, definition, fieldId, parser, accepted, cancelled);
                    }
                });
            }
        } finally {
            if (input != null) {
                Arrays.fill(input, '\0');
            }
        }
    }

    private <T> void reopen(
            Player player,
            AuthFormDefinition definition,
            String fieldId,
            Parser<T> parser,
            Consumer<T> accepted,
            Runnable cancelled
    ) {
        open(player, definition, fieldId, parser, accepted, cancelled);
    }

    private AuthFormProvider findProvider(Player player) {
        if (floodgateProvider != null && floodgateProvider.supports(player)) {
            return floodgateProvider;
        }
        if (paperProvider.supports(player)) {
            return paperProvider;
        }
        return null;
    }

    public void cancel(Player player) {
        if (player == null) {
            return;
        }
        UUID playerId = player.getUniqueId();
        AuthFormProvider provider = activeProviders.remove(playerId);
        if (provider != null) {
            provider.close(player);
        }
    }

    public void cancel(UUID playerId) {
        if (playerId == null) {
            return;
        }
        AuthFormProvider provider = activeProviders.remove(playerId);
        Player player = Bukkit.getPlayer(playerId);
        if (provider != null && player != null) {
            provider.close(player);
        }
    }

    public void shutdown() {
        for (Map.Entry<UUID, AuthFormProvider> entry : activeProviders.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) {
                entry.getValue().close(player);
            }
        }
        activeProviders.clear();
        paperProvider.shutdown();
        if (floodgateProvider != null) {
            floodgateProvider.shutdown();
        }
    }

    private static String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "Dữ liệu không hợp lệ. Vui lòng nhập lại."
                : message;
    }

    @FunctionalInterface
    private interface Parser<T> {
        T parse(String raw);
    }
}
