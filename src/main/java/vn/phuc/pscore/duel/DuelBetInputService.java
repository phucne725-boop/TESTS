package vn.phuc.pscore.duel;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import vn.phuc.pscore.auth.AuthFormDefinition;
import vn.phuc.pscore.auth.AuthFormField;
import vn.phuc.pscore.auth.AuthFormProvider;
import vn.phuc.pscore.auth.AuthFormSubmission;
import vn.phuc.pscore.auth.AuthFormType;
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

/** Private Java/Bedrock input form for the custom Duel wager. */
public final class DuelBetInputService {

    private static final String BET_FIELD = "duel_bet_amount";

    private final Plugin plugin;
    private final PaperDialogFormProvider paperProvider;
    private final FloodgateFormProvider floodgateProvider;
    private final Map<UUID, AuthFormProvider> activeProviders =
            new ConcurrentHashMap<>();

    public DuelBetInputService(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.paperProvider = PaperDialogFormProviderFactory.create(plugin);
        this.floodgateProvider = new FloodgateFormProviderFactory()
                .create(plugin)
                .orElse(null);
    }

    public boolean open(
            Player player,
            Consumer<Money> accepted,
            Runnable cancelled
    ) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(accepted, "accepted");
        Objects.requireNonNull(cancelled, "cancelled");

        if (!player.isOnline()) {
            return false;
        }

        UUID playerId = player.getUniqueId();
        if (activeProviders.containsKey(playerId)) {
            player.sendMessage("§cBạn đang có một biểu mẫu khác mở.");
            return false;
        }

        AuthFormProvider provider = findProvider(player);
        if (provider == null) {
            player.sendMessage("§cKhông tìm thấy biểu mẫu nhập tiền cược cho thiết bị của bạn.");
            return false;
        }

        AuthFormDefinition definition = new AuthFormDefinition(
                AuthFormType.ORDER_INPUT,
                "Duel - Nhập tiền cược",
                "Nhập số tiền cược cho MỖI người. Có thể dùng 1000, 10k, 1.5m hoặc 2b.",
                List.of(new AuthFormField(
                        BET_FIELD,
                        "Tiền cược mỗi người",
                        "Ví dụ: 100k",
                        true,
                        false,
                        32
                )),
                "Xác nhận số tiền",
                "Hủy"
        );

        player.closeInventory();
        activeProviders.put(playerId, provider);
        try {
            provider.open(
                    player,
                    definition,
                    submission -> handleSubmission(
                            player, provider, definition, accepted, cancelled, submission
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
                    "Could not open Duel bet form for " + player.getName()
                            + ": " + exception.getClass().getSimpleName()
            );
            player.sendMessage("§cKhông thể mở biểu mẫu tiền cược. Hãy thử lại.");
            return false;
        }
    }

    private void handleSubmission(
            Player player,
            AuthFormProvider provider,
            AuthFormDefinition definition,
            Consumer<Money> accepted,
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

            input = submission.getSecret(BET_FIELD);
            Money amount = MoneyParser.parsePositive(new String(input));
            try {
                Math.multiplyExact(amount.getAmount(), 2L);
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException("Tổng quỹ cược vượt giới hạn số tiền.");
            }
            accepted.accept(amount);
        } catch (IllegalArgumentException exception) {
            if (player.isOnline()) {
                String message = exception.getMessage();
                player.sendMessage("§c" + (message == null || message.isBlank()
                        ? "Số tiền cược không hợp lệ."
                        : message));
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        open(player, accepted, cancelled);
                    }
                });
            }
        } finally {
            if (input != null) {
                Arrays.fill(input, '\0');
            }
        }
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
            if (player != null && player.isOnline()) {
                entry.getValue().close(player);
            }
        }
        activeProviders.clear();
        paperProvider.shutdown();
        if (floodgateProvider != null) {
            floodgateProvider.shutdown();
        }
    }
}
