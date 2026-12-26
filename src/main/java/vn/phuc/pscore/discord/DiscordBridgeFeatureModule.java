package vn.phuc.pscore.discord;

import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.role.RoleService;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.role.RoleChangedEvent;

import java.io.IOException;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Connects the Minecraft server to the separately hosted Discord bot. */
public final class DiscordBridgeFeatureModule implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private DiscordRepository repository;
    private DiscordApiServer apiServer;
    private DiscordBridgeWebSocketClient webSocketClient;
    private ExecutorService eventExecutor;
    private boolean enabled;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        DatabaseManager database = plugin.getDatabaseManager();
        repository = new DiscordRepository(database);
        enabled = plugin.getConfig().getBoolean("discord-api.enabled", false);
        eventExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "PSCore-Discord-Outbox");
            thread.setDaemon(true);
            return thread;
        });

        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(
                new DiscordChatRelayListener(
                        plugin,
                        this,
                        plugin.requireFeature(ClusterFeatureModule.class),
                        plugin.requireFeature(RoleDisplayService.class),
                        plugin.requireFeature(RoleService.class)
                ),
                plugin
        );

        PluginCommand linkCommand = plugin.getCommand("link");
        if (linkCommand == null) {
            throw new IllegalStateException("Command 'link' is missing from plugin.yml.");
        }
        linkCommand.setExecutor(new DiscordLinkCommand(this));

        if (enabled) {
            String bind = plugin.getConfig().getString("discord-api.bind-address", "127.0.0.1");
            int port = plugin.getConfig().getInt("discord-api.port", 25570);
            String token = plugin.getConfig().getString("discord-api.token", "");
            int maxBodyBytes = plugin.getConfig().getInt("discord-api.max-request-bytes", 65_536);

            apiServer = new DiscordApiServer(plugin, repository, token, maxBodyBytes);

            try {
                apiServer.start(bind, port);
            } catch (IOException | RuntimeException exception) {
                throw new IllegalStateException(
                        "Could not start the local Discord bridge API.",
                        exception
                );
            }

            boolean websocketEnabled = plugin.getConfig().getBoolean(
                    "discord-api.websocket.enabled",
                    true
            );

            if (websocketEnabled) {
                String websocketUrl = plugin.getConfig().getString(
                        "discord-api.websocket.url",
                        "ws://78.154.103.53:9518/pscore/ws"
                );

                int reconnectSeconds = plugin.getConfig().getInt(
                        "discord-api.websocket.reconnect-seconds",
                        5
                );

                webSocketClient = new DiscordBridgeWebSocketClient(
                        plugin,
                        websocketUrl,
                        token,
                        port,
                        reconnectSeconds
                );
                webSocketClient.start();
            } else {
                plugin.getLogger().warning(
                        "Discord API is enabled locally, but discord-api.websocket.enabled "
                                + "is false; the Discord Bot cannot use the reverse bridge."
                );
            }
        } else {
            plugin.getLogger().info(
                    "Discord bridge is installed but disabled. "
                            + "Set discord-api.enabled and a secure token to connect the Bot."
            );
        }

        plugin.getLogger().info(
                "Discord bridge module enabled; separate Eco and Survival chat events are supported."
        );
    }

    public DiscordRepository getRepository() {
        if (repository == null) {
            throw new IllegalStateException("Discord bridge has not been enabled.");
        }
        return repository;
    }

    public void enqueueMinecraftChat(
            String cluster,
            String playerUuid,
            String playerName,
            String role,
            String displayName,
            boolean donaterCombined,
            String message
    ) {
        if (!enabled || plugin == null || repository == null || eventExecutor == null) {
            return;
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("minecraftUuid", playerUuid);
        payload.addProperty("minecraftName", playerName);
        payload.addProperty(
                "senderType",
                playerUuid == null || playerUuid.isBlank() ? "server" : "player"
        );
        payload.addProperty("role", role == null ? "" : role);
        payload.addProperty("displayName", displayName == null ? "" : displayName);
        payload.addProperty("donaterCombined", donaterCombined);
        payload.addProperty("message", message);

        submitEvent(() -> repository.enqueueEvent("minecraft_chat", cluster, payload));
    }

    /** Sends a console/server announcement to both independent cluster channels. */
    public void enqueueBroadcastChat(String message) {
        if (message == null || message.isBlank() || message.length() > 700) {
            return;
        }

        enqueueMinecraftChat(
                "eco",
                "",
                "Server",
                "Server",
                "Server",
                false,
                message
        );

        enqueueMinecraftChat(
                "survival",
                "",
                "Server",
                "Server",
                "Server",
                false,
                message
        );
    }

    public void notifyMaintenanceScheduled() {
        if (!enabled) {
            return;
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("scheduledAt", Instant.now().getEpochSecond());
        payload.addProperty("warningSeconds", 300);

        submitEvent(() -> repository.enqueueEvent("maintenance_scheduled", null, payload));
    }

    @EventHandler
    public void onRoleChanged(RoleChangedEvent event) {
        if (!enabled) {
            return;
        }

        submitEvent(() -> {
            String discordId = repository.findDiscordId(event.getPlayerId()).orElse(null);

            if (discordId == null) {
                return;
            }

            JsonObject payload = new JsonObject();
            payload.addProperty("minecraftUuid", event.getPlayerId().toString());
            payload.addProperty("discordId", discordId);
            payload.addProperty("role", event.getRoleId());
            payload.addProperty(
                    "action",
                    event.getChangeType().name().toLowerCase(java.util.Locale.ROOT)
            );
            payload.addProperty(
                    "expiresAt",
                    event.getExpiresAt() == null
                            ? 0L
                            : event.getExpiresAt().getEpochSecond()
            );

            repository.enqueueEvent("role_changed", null, payload);
        });
    }

    private void submitEvent(Runnable task) {
        ExecutorService executor = eventExecutor;

        if (executor == null || executor.isShutdown()) {
            return;
        }

        try {
            executor.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException exception) {
                    if (plugin != null) {
                        plugin.getLogger().warning(
                                "Could not queue a Discord event: " + exception.getMessage()
                        );
                    }
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Plugin is shutting down.
        }
    }

    @Override
    public void disable() {
        if (webSocketClient != null) {
            webSocketClient.close();
            webSocketClient = null;
        }

        if (apiServer != null) {
            apiServer.stop();
            apiServer = null;
        }

        if (eventExecutor != null) {
            eventExecutor.shutdown();

            try {
                if (!eventExecutor.awaitTermination(
                        2,
                        java.util.concurrent.TimeUnit.SECONDS
                )) {
                    eventExecutor.shutdownNow();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                eventExecutor.shutdownNow();
            }

            eventExecutor = null;
        }

        repository = null;
        plugin = null;
    }
}
