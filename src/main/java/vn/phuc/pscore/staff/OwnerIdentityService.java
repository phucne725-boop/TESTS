package vn.phuc.pscore.staff;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/** One canonical Owner identity, stored separately from config.yml. */
public final class OwnerIdentityService implements PSCore.FeatureModule, Listener {

    private static final AtomicReference<OwnerIdentityService> ACTIVE =
            new AtomicReference<>();

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private PSCore plugin;
    private File ownerFile;
    private YamlConfiguration ownerConfig;

    private volatile UUID ownerUuid;
    private volatile String ownerName = "";

    private boolean ownerFileInvalid;
    private BukkitTask enforcementTask;

    private final Map<UUID, Integer> failedAttempts = new HashMap<>();
    private final Map<UUID, Long> lastAttempt = new HashMap<>();
    private final Set<UUID> awaitingBootstrapInput = ConcurrentHashMap.newKeySet();

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        this.ownerFile = new File(plugin.getDataFolder(), "owner.yml");

        loadOwnerFile();

        ACTIVE.set(this);

        Bukkit.getPluginManager().registerEvents(this, plugin);

        var codeCommand = plugin.getCommand("code");

        if (codeCommand == null) {
            throw new IllegalStateException(
                    "Command 'code' is missing from plugin.yml."
            );
        }

        codeCommand.setExecutor(new BootstrapCodeCommand());

        reconcileOperators();

        enforcementTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::reconcileOperators,
                20L,
                20L
        );

        plugin.getLogger().info(
                ownerUuid == null
                        ? "Owner chưa được thiết lập. Người được chỉ định có thể dùng /code để nhận Owner lần đầu."
                        : "Đã tải Owner PS-SMP: " + ownerName + " (" + ownerUuid + ")"
        );
    }

    public static UUID getOwnerUuid() {
        OwnerIdentityService service = ACTIVE.get();

        return service == null
                ? null
                : service.ownerUuid;
    }

    public static boolean isOwner(UUID uuid) {
        OwnerIdentityService service = ACTIVE.get();

        return service != null
                && uuid != null
                && uuid.equals(service.ownerUuid);
    }

    private void loadOwnerFile() {
        ownerConfig = new YamlConfiguration();

        if (!ownerFile.exists()) {
            String legacyUuid = plugin.getConfig()
                    .getString("owner.uuid", "")
                    .trim();
            if (!legacyUuid.isEmpty()) {
                try {
                    ownerUuid = UUID.fromString(legacyUuid);
                    OfflinePlayer legacy = Bukkit.getOfflinePlayer(ownerUuid);
                    ownerName = legacy.getName() == null ? "" : legacy.getName();
                    ownerConfig.set("owner.uuid", ownerUuid.toString());
                    ownerConfig.set("owner.name", ownerName);
                    ownerConfig.set("bootstrap.used", true);
                    ownerConfig.set("bootstrap.failed-attempts", 0);
                    ownerConfig.set("bootstrap.code-hash", "");
                    saveOwnerFile();
                    plugin.getLogger().info(
                            "Migrated legacy Owner UUID from config.yml to owner.yml.");
                    return;
                } catch (IllegalArgumentException exception) {
                    plugin.getLogger().severe(
                            "owner.uuid cũ không hợp lệ. Không tự chọn Owner.");
                    ownerFileInvalid = true;
                    return;
                }
            }

            ownerConfig.set("owner.uuid", "");
            ownerConfig.set("owner.name", "");
            ownerConfig.set("bootstrap.used", false);
            ownerConfig.set("bootstrap.failed-attempts", 0);
            saveOwnerFile();
            prepareBootstrapCode();
            return;
        }

        try {
            ownerConfig.load(ownerFile);
        } catch (IOException | InvalidConfigurationException exception) {
            ownerFileInvalid = true;
            plugin.getLogger().severe(
                    "owner.yml bị lỗi cú pháp/không đọc được. Đã khóa /code để tránh chiếm Owner; hãy sửa file rồi khởi động lại.");
            return;
        }

        String configuredUuid = ownerConfig.getString("owner.uuid", "").trim();
        ownerName = ownerConfig.getString("owner.name", "").trim();
        if (!configuredUuid.isEmpty()) {
            try {
                ownerUuid = UUID.fromString(configuredUuid);
                ownerConfig.set("bootstrap.used", true);
                ownerConfig.set("bootstrap.code-hash", "");
                saveOwnerFile();
            } catch (IllegalArgumentException exception) {
                ownerUuid = null;
                ownerFileInvalid = true;
                plugin.getLogger().severe(
                        "UUID trong plugins/PSCore/owner.yml không hợp lệ. Đã khóa /code; sửa UUID rồi khởi động lại.");
                return;
            }
        }

        if (!ownerConfig.contains("bootstrap.failed-attempts")) {
            ownerConfig.set("bootstrap.failed-attempts", 0);
            saveOwnerFile();
        }

        if (ownerUuid == null && !ownerConfig.getBoolean("bootstrap.used", false)) {
            // Never preserve a well-known or stale bootstrap secret across restarts.
            prepareBootstrapCode();
        }
    }

    /** Creates a fresh one-startup secret and prints it only to the server console. */
    private void prepareBootstrapCode() {
        if (ownerFileInvalid || ownerUuid != null
                || ownerConfig.getBoolean("bootstrap.used", false)) {
            return;
        }
        int codeNumber = 10_000_000 + SECURE_RANDOM.nextInt(90_000_000);
        String code = Integer.toString(codeNumber);
        ownerConfig.set("bootstrap.code-hash", sha256(code));
        ownerConfig.set("bootstrap.failed-attempts", 0);
        ownerConfig.set("bootstrap.generated-at", System.currentTimeMillis());
        saveOwnerFile();
        plugin.getLogger().warning("Owner bootstrap code for this startup: " + code
                + " (nhập /code rồi gửi mã trong chat; mã không được lưu dạng chữ thuần).");
    }

    private void saveOwnerFile() {
        try {
            ownerConfig.save(ownerFile);

        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Không thể lưu plugins/PSCore/owner.yml",
                    exception
            );
        }
    }

    private boolean claimOwner(
            Player player,
            String suppliedCode
    ) {
        if (ownerFileInvalid
                || ownerUuid != null
                || ownerConfig.getBoolean("bootstrap.used", false)) {

            player.sendMessage(
                    "§cMã Owner đã được sử dụng hoặc Owner đã được thiết lập."
            );

            return false;
        }

        long now = System.currentTimeMillis();

        long last = lastAttempt.getOrDefault(
                player.getUniqueId(),
                0L
        );

        if (now - last < 3_000L) {
            player.sendMessage(
                    "§cVui lòng đợi trước khi thử lại."
            );

            return false;
        }

        lastAttempt.put(player.getUniqueId(), now);

        int globalAttempts = ownerConfig.getInt(
                "bootstrap.failed-attempts",
                0
        );

        if (globalAttempts >= 20) {
            player.sendMessage(
                    "§cMã Owner đã bị khóa do nhập sai quá nhiều lần. "
                            + "Cần chỉnh owner.yml khi server tắt."
            );

            return false;
        }

        int attempts = failedAttempts.getOrDefault(
                player.getUniqueId(),
                0
        );

        if (attempts >= 5) {
            player.sendMessage(
                    "§cBạn đã nhập sai quá nhiều lần. "
                            + "Không thể thử thêm trong phiên này."
            );

            return false;
        }

        String expectedHash = ownerConfig.getString("bootstrap.code-hash", "");

        if (!constantTimeEquals(
                expectedHash,
                sha256(suppliedCode)
        )) {
            failedAttempts.put(
                    player.getUniqueId(),
                    attempts + 1
            );

            ownerConfig.set(
                    "bootstrap.failed-attempts",
                    globalAttempts + 1
            );

            saveOwnerFile();

            player.sendMessage(
                    "§cMã Owner không chính xác. Còn "
                            + (4 - attempts)
                            + " lần thử của tài khoản này."
            );

            return false;
        }

        ownerUuid = player.getUniqueId();
        ownerName = player.getName();

        ownerConfig.set(
                "owner.uuid",
                ownerUuid.toString()
        );

        ownerConfig.set("owner.name", ownerName);
        ownerConfig.set("bootstrap.used", true);
        ownerConfig.set("bootstrap.code-hash", "");

        saveOwnerFile();

        player.setOp(true);

        awaitingBootstrapInput.remove(player.getUniqueId());
        reconcileOperators();
        refreshRole(player.getUniqueId());

        plugin.getLogger().warning(
                "Owner bootstrap đã được sử dụng. Owner UUID: "
                        + ownerUuid
        );

        player.sendMessage(
                "§aBạn đã trở thành Owner duy nhất của PS-SMP và đã được cấp OP."
        );

        return true;
    }

    private void reconcileOperators() {
        if (ownerUuid == null) {
            for (OfflinePlayer operator
                    : new ArrayList<>(Bukkit.getOperators())) {

                operator.setOp(false);

                plugin.getLogger().warning(
                        "Đã gỡ OP chưa xác minh khỏi UUID "
                                + operator.getUniqueId()
                );
            }

            return;
        }

        OfflinePlayer owner =
                Bukkit.getOfflinePlayer(ownerUuid);

        if (!owner.isOp()) {
            owner.setOp(true);
            refreshRole(ownerUuid);
        }

        for (OfflinePlayer operator
                : new ArrayList<>(Bukkit.getOperators())) {

            if (!ownerUuid.equals(operator.getUniqueId())) {
                operator.setOp(false);

                refreshRole(operator.getUniqueId());

                plugin.getLogger().warning(
                        "Đã gỡ OP không phải Owner khỏi UUID "
                                + operator.getUniqueId()
                );
            }
        }
    }

    private void refreshRole(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);

        RoleDisplayService roles =
                plugin.getFeature(RoleDisplayService.class);

        if (online != null && roles != null) {
            roles.refreshPlayer(online);
        }
    }

    private boolean isOperatorCommand(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }

        String[] parts = raw.trim()
                .replaceFirst("^/", "")
                .split("\\s+");

        if (parts.length == 0) {
            return false;
        }

        String name = parts[0].toLowerCase(Locale.ROOT);

        int colon = name.lastIndexOf(':');

        if (colon >= 0) {
            name = name.substring(colon + 1);
        }

        return name.equals("op")
                || name.equals("deop");
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(plugin, this::reconcileOperators);
    }

    @EventHandler
    public void onBootstrapChat(AsyncChatEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (!awaitingBootstrapInput.remove(playerId)) {
            return;
        }
        event.setCancelled(true);
        String code = PlainTextComponentSerializer.plainText().serialize(event.message());
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                claimOwner(player, code);
            }
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        awaitingBootstrapInput.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (isOperatorCommand(event.getMessage())) {
            event.setCancelled(true);

            event.getPlayer().sendMessage(
                    "§cKhông thể thay đổi OP bằng lệnh. "
                            + "Hãy chỉnh owner.yml khi server đã tắt."
            );
        }
    }

    @EventHandler
    public void onConsoleCommand(ServerCommandEvent event) {
        if (isOperatorCommand(event.getCommand())) {
            event.setCancelled(true);

            event.getSender().sendMessage(
                    "§cOP được quản lý qua plugins/PSCore/owner.yml. "
                            + "Tắt server trước khi chuyển Owner."
            );
        }
    }

    @Override
    public void disable() {
        if (enforcementTask != null) {
            enforcementTask.cancel();
        }

        ACTIVE.compareAndSet(this, null);
        plugin = null;
    }

    private final class BootstrapCodeCommand
            implements CommandExecutor {

        @Override
        public boolean onCommand(
                CommandSender sender,
                Command command,
                String label,
                String[] args
        ) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Lệnh này chỉ dùng trong game.");
                return true;
            }

            if (args.length != 0) {
                player.sendMessage("§eSử dụng: /code");
                player.sendMessage("§cKhông nhập mã trong lệnh vì nội dung lệnh có thể xuất hiện trong log.");
                return true;
            }
            if (ownerUuid != null || ownerFileInvalid
                    || ownerConfig.getBoolean("bootstrap.used", false)) {
                player.sendMessage("§cOwner đã được thiết lập hoặc mã khởi tạo đã bị khóa.");
                return true;
            }
            awaitingBootstrapInput.add(player.getUniqueId());
            player.sendMessage("§eHãy gửi mã Owner vào chat trong tin nhắn tiếp theo. Tin nhắn sẽ bị ẩn.");
            return true;
        }
    }

    private static String sha256(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));

            StringBuilder result =
                    new StringBuilder(bytes.length * 2);

            for (byte b : bytes) {
                result.append(
                        String.format(Locale.ROOT, "%02x", b)
                );
            }

            return result.toString();

        } catch (NoSuchAlgorithmException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static boolean constantTimeEquals(
            String a,
            String b
    ) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }
    }
