package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Persists a player's inventory and state while the player is waiting for authentication. */
public final class AuthPlayerSnapshotService implements Listener {

    private final Plugin plugin;
    private final AuthService authService;
    private final AuthLobbyStateManager stateManager;
    private final Path snapshotDirectory;

    public AuthPlayerSnapshotService(
            Plugin plugin,
            AuthService authService,
            AuthLobbyStateManager stateManager
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.authService = Objects.requireNonNull(authService, "authService");
        this.stateManager = Objects.requireNonNull(stateManager, "stateManager");
        this.snapshotDirectory = plugin.getDataFolder().toPath().resolve("auth-player-snapshots");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        if (!stateManager.isPending(playerId) || authService.isAuthenticated(playerId)) {
            return;
        }

        try {
            Path file = snapshotPath(playerId);
            if (!Files.exists(file)) {
                saveSnapshot(player, file);
            }
            clearInventory(player);
        } catch (IOException | RuntimeException exception) {
            plugin.getLogger().severe(
                    "Could not protect inventory during authentication for "
                            + player.getName() + ": " + exception.getMessage()
            );
            player.sendMessage("§cKhông thể lưu túi đồ an toàn. Vật phẩm được giữ nguyên; hãy báo Owner.");
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onAuthenticationCompleted(AuthFormCompletedEvent event) {
        if (!event.isSuccessful()
                || (event.getFormType() != AuthFormType.LOGIN
                && event.getFormType() != AuthFormType.REGISTER)) {
            return;
        }
        restore(event.getPlayer());
    }

    public boolean hasSnapshot(UUID playerId) {
        return Files.exists(snapshotPath(playerId));
    }

    public boolean restore(Player player) {
        if (player == null || !player.isOnline()) {
            return false;
        }

        Path file = snapshotPath(player.getUniqueId());
        if (!Files.exists(file)) {
            return true;
        }

        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
            restoreInventory(player, yaml);
            restorePlayerState(player, yaml);
            Files.deleteIfExists(file);
            return true;
        } catch (IOException | InvalidConfigurationException | RuntimeException exception) {
            plugin.getLogger().severe(
                    "Could not restore saved authentication snapshot for "
                            + player.getName() + ": " + exception.getMessage()
            );
            player.sendMessage("§cKhông thể khôi phục túi đồ. Snapshot vẫn được giữ để thử lại.");
            return false;
        }
    }

    private void saveSnapshot(Player player, Path file) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("player", player.getUniqueId().toString());
        yaml.set("inventory.storage", Arrays.asList(player.getInventory().getStorageContents()));
        yaml.set("inventory.armor", Arrays.asList(player.getInventory().getArmorContents()));
        yaml.set("inventory.offhand", player.getInventory().getItemInOffHand());
        yaml.set("state.game-mode", player.getGameMode().name());
        yaml.set("state.health", player.getHealth());
        yaml.set("state.food", player.getFoodLevel());
        yaml.set("state.saturation", player.getSaturation());
        yaml.set("state.level", player.getLevel());
        yaml.set("state.exp", player.getExp());
        yaml.set("state.fire-ticks", player.getFireTicks());
        yaml.set("state.allow-flight", player.getAllowFlight());
        yaml.set("state.flying", player.isFlying());

        List<Map<String, Object>> effects = new ArrayList<>();
        for (PotionEffect effect : player.getActivePotionEffects()) {
            effects.add(effect.serialize());
        }
        yaml.set("state.effects", effects);

        Files.createDirectories(snapshotDirectory);
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, yaml.saveToString(), StandardCharsets.UTF_8);
        try {
            Files.move(
                    temporary,
                    file,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
            );
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(
                    temporary,
                    file,
                    StandardCopyOption.REPLACE_EXISTING
            );
        }
    }

    private void clearInventory(Player player) {
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);
    }

    private void restoreInventory(Player player, YamlConfiguration yaml) {
        player.getInventory().setStorageContents(
                readItems(yaml.getList("inventory.storage"), 36)
        );
        player.getInventory().setArmorContents(
                readItems(yaml.getList("inventory.armor"), 4)
        );
        ItemStack offhand = yaml.getItemStack("inventory.offhand");
        player.getInventory().setItemInOffHand(offhand);
    }

    private void restorePlayerState(Player player, YamlConfiguration yaml) {
        String gameModeName = yaml.getString("state.game-mode", GameMode.SURVIVAL.name());
        try {
            player.setGameMode(GameMode.valueOf(gameModeName));
        } catch (IllegalArgumentException exception) {
            player.setGameMode(GameMode.SURVIVAL);
        }

        player.setFoodLevel(yaml.getInt("state.food", 20));
        player.setSaturation((float) yaml.getDouble("state.saturation", 20.0));
        player.setLevel(yaml.getInt("state.level", 0));
        player.setExp((float) yaml.getDouble("state.exp", 0.0));
        player.setFireTicks(yaml.getInt("state.fire-ticks", 0));
        player.setAllowFlight(yaml.getBoolean("state.allow-flight", false));
        if (player.getAllowFlight()) {
            player.setFlying(yaml.getBoolean("state.flying", false));
        } else {
            player.setFlying(false);
        }

        for (PotionEffect active : new ArrayList<>(player.getActivePotionEffects())) {
            player.removePotionEffect(active.getType());
        }
        for (Map<?, ?> rawEffect : yaml.getMapList("state.effects")) {
            try {
                Map<String, Object> serialized = new HashMap<>();
                for (Map.Entry<?, ?> entry : rawEffect.entrySet()) {
                    if (entry.getKey() instanceof String key) {
                        serialized.put(key, entry.getValue());
                    }
                }
                player.addPotionEffect(PotionEffect.deserialize(serialized), true);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning(
                        "Skipping one invalid saved potion effect for " + player.getUniqueId()
                );
            }
        }

        double health = yaml.getDouble("state.health", player.getMaxHealth());
        player.setHealth(Math.max(1.0, Math.min(player.getMaxHealth(), health)));
        player.setFallDistance(0.0f);
    }

    private ItemStack[] readItems(List<?> stored, int size) {
        ItemStack[] contents = new ItemStack[size];
        if (stored == null) {
            return contents;
        }
        for (int index = 0; index < Math.min(size, stored.size()); index++) {
            Object value = stored.get(index);
            if (value instanceof ItemStack item) {
                contents[index] = item;
            }
        }
        return contents;
    }

    private Path snapshotPath(UUID playerId) {
        return snapshotDirectory.resolve(playerId + ".yml");
    }
                 }
