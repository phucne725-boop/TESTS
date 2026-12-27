package vn.phuc.pscore.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.configuration.file.YamlConfiguration;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.cluster.ClusterCommandPolicy;
import vn.phuc.pscore.endworld.EndWorldFeatureModule;
import vn.phuc.pscore.info.InfoFeatureModule;
import vn.phuc.pscore.moderation.BanService;
import vn.phuc.pscore.moderation.ModerationFeatureModule;
import vn.phuc.pscore.moderation.PlayerBan;
import vn.phuc.pscore.role.RoleAssignment;
import vn.phuc.pscore.role.RoleConfigLoader;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.role.RoleService;
import vn.phuc.pscore.staff.OwnerIdentityService;
import vn.phuc.pscore.team.TeamFeatureModule;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Authenticated HTTP interface used by the separately hosted Discord bot. */
public final class DiscordApiServer {

    private static final String API_PREFIX = "/api/v1";
    private static final int DEFAULT_BODY_LIMIT = 65_536;

    private final PSCore plugin;
    private final DiscordRepository repository;
    private final RoleService roleService;
    private final RoleConfigLoader roleConfig;
    private final RoleDisplayService roleDisplay;
    private final ClusterFeatureModule clusters;
    private final BanService banService;
    private final String token;
    private final int bodyLimit;

    private HttpServer server;
    private ExecutorService executor;

    public DiscordApiServer(
            PSCore plugin,
            DiscordRepository repository,
            String token,
            int bodyLimit
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.token = token == null ? "" : token.trim();
        this.bodyLimit = Math.max(4_096, Math.min(262_144, bodyLimit));
        this.roleService = plugin.requireFeature(RoleService.class);
        this.roleConfig = plugin.requireFeature(RoleConfigLoader.class);
        this.roleDisplay = plugin.requireFeature(RoleDisplayService.class);
        this.clusters = plugin.requireFeature(ClusterFeatureModule.class);
        this.banService = plugin.requireFeature(ModerationFeatureModule.class).getBanService();
    }

    public void start(String bindAddress, int port) throws IOException {
        if (token.length() < 32) {
            throw new IllegalStateException(
                    "discord-api.token must contain at least 32 characters when the API is enabled.");
        }
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("Discord API port must be between 1 and 65535.");
        }

        server = HttpServer.create(
                new InetSocketAddress(bindAddress == null || bindAddress.isBlank()
                        ? "127.0.0.1" : bindAddress.trim(), port),
                0
        );
        executor = Executors.newFixedThreadPool(4, runnable -> {
            Thread thread = new Thread(runnable, "PSCore-Discord-API");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(executor);
        server.createContext(API_PREFIX, this::handle);
        server.start();
        plugin.getLogger().info("Discord bridge API listening on "
                + server.getAddress().getHostString() + ":" + server.getAddress().getPort());
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            if (!isAuthorized(exchange.getRequestHeaders())) {
                send(exchange, 401, error("unauthorized", "Invalid API token."));
                return;
            }

            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
            if ("GET".equals(method) && (API_PREFIX + "/health").equals(path)) {
                JsonObject response = new JsonObject();
                response.addProperty("ok", true);
                response.addProperty("plugin", "PSCore");
                response.addProperty("apiVersion", 1);
                send(exchange, 200, response);
                return;
            }

            if ("POST".equals(method) && (API_PREFIX + "/link-codes").equals(path)) {
                createLinkCode(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/links/unlink").equals(path)) {
                unlinkAccount(exchange);
                return;
            }
            if ("GET".equals(method) && (API_PREFIX + "/links/by-discord").equals(path)) {
                findLinkedAccount(exchange);
                return;
            }
            if ("GET".equals(method) && (API_PREFIX + "/events").equals(path)) {
                readEvents(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/events/ack").equals(path)) {
                acknowledgeEvents(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/roles/assign").equals(path)) {
                assignRole(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/roles/revoke").equals(path)) {
                revokeRole(exchange);
                return;
            }
            if ("GET".equals(method) && (API_PREFIX + "/info").equals(path)) {
                getInfo(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/chat/send").equals(path)) {
                sendDiscordChat(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/moderation/ban").equals(path)) {
                banPlayer(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/moderation/unban").equals(path)) {
                unbanPlayer(exchange);
                return;
            }
            if ("GET".equals(method) && (API_PREFIX + "/commands").equals(path)) {
                getCommands(exchange);
                return;
            }
            if ("GET".equals(method) && (API_PREFIX + "/updates/snapshot").equals(path)) {
                getUpdatesSnapshot(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/updates/published").equals(path)) {
                markUpdatesPublished(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/end").equals(path)) {
                setEndState(exchange);
                return;
            }
            if ("POST".equals(method) && (API_PREFIX + "/restart").equals(path)) {
                restartServer(exchange);
                return;
            }

            send(exchange, 404, error("not_found", "Unknown API route."));
        } catch (IllegalArgumentException exception) {
            send(exchange, 400, error("bad_request", safeMessage(exception)));
        } catch (SecurityException exception) {
            send(exchange, 403, error("forbidden", safeMessage(exception)));
        } catch (Exception exception) {
            plugin.getLogger().warning("Discord API request failed: " + exception.getMessage());
            send(exchange, 500, error("internal_error", "PSCore could not process this request."));
        } finally {
            exchange.close();
        }
    }

    private void createLinkCode(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        String discordId = requiredString(body, "discordId", 20);
        String code = requiredString(body, "code", 32);
        int lifetime = body.has("expiresInSeconds")
                ? body.get("expiresInSeconds").getAsInt() : 300;
        boolean created = repository.createLinkCode(code, discordId, lifetime);
        JsonObject response = new JsonObject();
        response.addProperty("ok", created);
        response.addProperty("expiresInSeconds", Math.max(1, Math.min(300, lifetime)));
        if (!created) {
            response.addProperty("message", "Discord account is already linked.");
            send(exchange, 409, response);
            return;
        }
        send(exchange, 201, response);
    }

    private void unlinkAccount(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String actorDiscordId = requiredString(body, "actorDiscordId", 20);
        String discordId = optionalString(body, "discordId", 20);
        String uuidValue = optionalString(body, "minecraftUuid", 36);
        if ((discordId == null) == (uuidValue == null)) {
            throw new IllegalArgumentException("Provide exactly one of discordId or minecraftUuid.");
        }

        java.util.UUID targetUuid = discordId != null
                ? repository.findMinecraftUuid(discordId).orElse(null)
                : java.util.UUID.fromString(uuidValue);
        if (targetUuid == null) {
            JsonObject response = new JsonObject();
            response.addProperty("ok", true);
            response.addProperty("unlinked", false);
            send(exchange, 200, response);
            return;
        }
        authorizeUnlink(actorDiscordId, targetUuid);
        DiscordRepository.UnlinkedAccount account = repository
                .unlinkByMinecraftUuid(targetUuid).orElse(null);
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("unlinked", account != null);
        if (account != null) {
            response.addProperty("minecraftUuid", account.minecraftUuid().toString());
            response.addProperty("discordId", account.discordId());
        }
        send(exchange, 200, response);
    }

    private void findLinkedAccount(HttpExchange exchange) throws Exception {
        String discordId = query(exchange, "discordId");
        if (discordId == null || !discordId.matches("[0-9]{17,20}")) {
            throw new IllegalArgumentException("discordId is missing or invalid.");
        }
        UUID resolvedUuid = repository.findMinecraftUuid(discordId).orElse(null);
        // The configured Discord Owner is tied to PSCore's protected Owner UUID
        // even when an account-link row has not been created for that identity.
        if (resolvedUuid == null && isConfiguredOwner(discordId)) {
            resolvedUuid = OwnerIdentityService.getOwnerUuid();
        }
        final UUID minecraftUuid = resolvedUuid;
        JsonObject response = callOnMainThread(() -> {
            JsonObject result = new JsonObject();
            result.addProperty("ok", true);
            result.addProperty("linked", minecraftUuid != null);
            if (minecraftUuid != null) {
                UUID uuid = minecraftUuid;
                result.addProperty("minecraftUuid", uuid.toString());
                OfflinePlayer player = Bukkit.getOfflinePlayer(uuid);
                if (player.getName() != null) {
                    result.addProperty("minecraftName", player.getName());
                }
                boolean minecraftOwner = OwnerIdentityService.isOwner(uuid);
                List<RoleAssignment> assignments = roleService.findAll(uuid);
                JsonArray roles = new JsonArray();

                // Owner is a protected PSCore identity, not a normal RoleService row.
                // Expose it as the Minecraft rank so Discord account details and role
                // synchronization do not incorrectly show "Không có" for the Owner.
                if (minecraftOwner) {
                    JsonObject ownerRole = new JsonObject();
                    ownerRole.addProperty("role", "owner");
                    roles.add(ownerRole);
                }

                for (RoleAssignment assignment : assignments) {
                    JsonObject role = new JsonObject();
                    role.addProperty("role", assignment.roleId());
                    if (assignment.expiresAt() != null) {
                        role.addProperty("expiresAt", assignment.expiresAt().getEpochSecond());
                    }
                    roles.add(role);
                }
                result.add("minecraftRoles", roles);
                if (minecraftOwner) {
                    result.addProperty("minecraftRole", "owner");
                } else if (!assignments.isEmpty()) {
                    RoleAssignment primary = assignments.get(0);
                    result.addProperty("minecraftRole", primary.roleId());
                    if (primary.expiresAt() != null) {
                        result.addProperty("roleExpiresAt", primary.expiresAt().getEpochSecond());
                    }
                }
            }
            return result;
        });
        send(exchange, 200, response);
    }

    private void readEvents(HttpExchange exchange) throws IOException {
        int limit = 50;
        String rawLimit = query(exchange, "limit");
        if (rawLimit != null) {
            try {
                limit = Integer.parseInt(rawLimit);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("limit must be a number.");
            }
        }
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.add("events", repository.readPendingEvents(limit));
        send(exchange, 200, response);
    }

    private void acknowledgeEvents(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        JsonElement rawIdsElement = body.get("ids");
        if (rawIdsElement == null || !rawIdsElement.isJsonArray()
                || rawIdsElement.getAsJsonArray().size() > 100) {
            throw new IllegalArgumentException("ids must be an array containing at most 100 event IDs.");
        }
        JsonArray rawIds = rawIdsElement.getAsJsonArray();
        List<Long> ids = new ArrayList<>();
        for (JsonElement element : rawIds) {
            if (element == null || !element.isJsonPrimitive()
                    || !element.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException("Every event ID must be a number.");
            }
            ids.add(element.getAsLong());
        }
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("acknowledged", repository.acknowledgeEvents(ids));
        send(exchange, 200, response);
    }

    private void assignRole(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String requestId = requiredString(body, "requestId", 128);
        String cached = repository.getCachedRequest(requestId).orElse(null);
        if (cached != null) {
            sendRaw(exchange, 200, cached);
            return;
        }

        java.util.UUID uuid = java.util.UUID.fromString(requiredString(body, "minecraftUuid", 36));
        String actorDiscordId = requiredString(body, "actorDiscordId", 20);
        String roleId = requiredString(body, "role", 32).toLowerCase(Locale.ROOT);
        Instant expiresAt = readInstant(body, "expiresAt");
        authorizeRoleManager(actorDiscordId, roleId.equals("admin"));
        if (repository.findDiscordId(uuid).isEmpty()) {
            throw new SecurityException("Target Minecraft account is not linked to Discord.");
        }

        JsonObject response = callOnMainThread(() -> {
            RoleDefinition definition = roleConfig.find(roleId).orElse(null);
            if (definition == null || definition.id().equals("owner")) {
                throw new IllegalArgumentException("Unknown or protected role.");
            }
            if (List.of("media", "booster").contains(definition.id())
                    && expiresAt == null) {
                throw new IllegalArgumentException("Media and Booster require an expiry time.");
            }

            RoleAssignment existingSameRole = roleService.findRole(uuid, definition.id()).orElse(null);
            RoleAssignment assignment;
            if (existingSameRole != null) {
                if (expiresAt == null) {
                    if (!definition.id().equals("donater")) {
                        throw new IllegalArgumentException("Only Donater may be permanent through this API.");
                    }
                    assignment = roleService.setExpiry(uuid, definition.id(), null);
                } else {
                    assignment = roleService.updateExpiry(uuid, definition.id(), expiresAt);
                }
            } else {
                if (!roleService.canAssign(uuid, definition.id())) {
                    List<String> currentRoles = roleService.findAll(uuid).stream()
                            .map(RoleAssignment::roleId).toList();
                    throw new IllegalStateException(
                            "Cannot add role '" + definition.id() + "' beside " + currentRoles
                                    + ". Only Donater may be combined with one other role.");
                }
                assignment = roleService.assign(uuid, definition, null, expiresAt);
            }
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) {
                roleDisplay.refreshPlayer(online);
                online.sendMessage("§aDiscord đã cập nhật rank của bạn: §f" + definition.displayName());
            }
            JsonObject result = new JsonObject();
            result.addProperty("ok", true);
            result.addProperty("minecraftUuid", uuid.toString());
            result.addProperty("role", assignment.roleId());
            if (assignment.expiresAt() != null) {
                result.addProperty("expiresAt", assignment.expiresAt().getEpochSecond());
            }
            return result;
        });
        repository.cacheRequest(requestId, "role_assign", response.toString());
        send(exchange, 200, response);
    }

    private void revokeRole(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String requestId = requiredString(body, "requestId", 128);
        String cached = repository.getCachedRequest(requestId).orElse(null);
        if (cached != null) {
            sendRaw(exchange, 200, cached);
            return;
        }
        java.util.UUID uuid = java.util.UUID.fromString(requiredString(body, "minecraftUuid", 36));
        String actorDiscordId = requiredString(body, "actorDiscordId", 20);
        String requestedRole = optionalString(body, "role", 32);
        if (repository.findDiscordId(uuid).isEmpty()) {
            throw new SecurityException("Target Minecraft account is not linked to Discord.");
        }
        RoleAssignment currentAssignment = callOnMainThread(() -> requestedRole == null
                ? roleService.find(uuid).orElse(null)
                : roleService.findRole(uuid, requestedRole).orElse(null));
        if (currentAssignment == null) {
            JsonObject missing = new JsonObject();
            missing.addProperty("ok", true);
            missing.addProperty("revoked", false);
            missing.addProperty("minecraftUuid", uuid.toString());
            if (requestedRole != null) {
                missing.addProperty("role", requestedRole);
            }
            repository.cacheRequest(requestId, "role_revoke", missing.toString());
            send(exchange, 200, missing);
            return;
        }
        authorizeRoleManager(actorDiscordId, currentAssignment.roleId().equalsIgnoreCase("admin"));

        JsonObject response = callOnMainThread(() -> {
            boolean revoked = requestedRole == null
                    ? roleService.revoke(uuid)
                    : roleService.revoke(uuid, requestedRole);
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) {
                roleDisplay.refreshPlayer(online);
                if (revoked) {
                    online.sendMessage("§eRank của bạn đã được thu hồi theo yêu cầu Discord.");
                }
            }
            JsonObject result = new JsonObject();
            result.addProperty("ok", true);
            result.addProperty("revoked", revoked);
            result.addProperty("minecraftUuid", uuid.toString());
            result.addProperty("role", currentAssignment.roleId());
            return result;
        });
        repository.cacheRequest(requestId, "role_revoke", response.toString());
        send(exchange, 200, response);
    }

    private void getInfo(HttpExchange exchange) throws Exception {
        String discordId = query(exchange, "discordId");
        if (!isAuthorizedOwner(discordId)) {
            throw new SecurityException("Only the configured or linked Owner can access server information.");
        }
        JsonObject response = callOnMainThread(this::buildServerInfo);
        send(exchange, 200, response);
    }

    private void sendDiscordChat(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String discordId = requiredString(body, "discordId", 20);
        boolean owner = isAuthorizedOwner(discordId);
        UUID linkedUuid = owner ? OwnerIdentityService.getOwnerUuid()
                : repository.findMinecraftUuid(discordId).orElse(null);
        if (linkedUuid == null && !owner) {
            throw new SecurityException("Bạn cần liên kết tài khoản Minecraft trước khi chat vào server.");
        }
        ClusterId cluster = ClusterId.fromKey(requiredString(body, "cluster", 16));
        String content = requiredString(body, "content", 500).trim();
        if (cluster == null || content.isBlank() || content.length() > 500
                || content.indexOf('\n') >= 0 || content.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Invalid cluster or chat content.");
        }

        callOnMainThread(() -> {
            OfflinePlayer sender = linkedUuid == null
                    ? null
                    : Bukkit.getOfflinePlayer(linkedUuid);
            String minecraftName = sender == null ? null : sender.getName();
            if (minecraftName == null || minecraftName.isBlank()) {
                minecraftName = owner
                        ? plugin.getConfig().getString(
                                "discord-api.owner-fallback-name", ".PhucNe7251738")
                        : "Unknown";
            }

            // Use the actual Minecraft display component when the linked player is
            // online. This preserves the live PSCore rank colour, rank decoration,
            // and currently visible Team tag instead of trusting Discord role names.
            Component minecraftDisplayName = buildMinecraftChatDisplayName(
                    linkedUuid, cluster, minecraftName
            );
            Component discordPrefix = LegacyComponentSerializer.legacySection()
                    .deserialize("§9[Discord] ");
            Component separator = LegacyComponentSerializer.legacySection()
                    .deserialize("§r: ");
            Component chatLine = discordPrefix
                    .append(minecraftDisplayName)
                    .append(separator)
                    .append(Component.text(content));

            // Send one composed chat line, just like a normal Minecraft chat message.
            // The previous two sendMessage calls forced the text onto a second line.
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (clusters.getCluster(player).orElse(null) == cluster) {
                    player.sendMessage(chatLine);
                }
            }
            return null;
        });

        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("cluster", cluster.key());
        send(exchange, 200, response);
    }

    private Component buildMinecraftChatDisplayName(
            UUID minecraftUuid,
            ClusterId cluster,
            String minecraftName
    ) {
        if (minecraftUuid == null) {
            StringBuilder ownerName = new StringBuilder();
            roleConfig.find("owner").ifPresent(definition -> ownerName
                    .append('[')
                    .append(roleDisplay.formatRole(definition))
                    .append("§r] "));
            ownerName.append("§f").append(minecraftName);
            return LegacyComponentSerializer.legacySection().deserialize(ownerName.toString());
        }

        Player online = Bukkit.getPlayer(minecraftUuid);
        if (online != null && online.isOnline()) {
            return online.displayName();
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(minecraftUuid);
        List<RoleDefinition> definitions = new ArrayList<>();
        RoleDefinition primary = OwnerIdentityService.isOwner(minecraftUuid)
                ? roleConfig.find("owner").orElse(null)
                : roleDisplay.getRole(offline).orElse(null);
        if (primary != null) {
            definitions.add(primary);
        }
        for (RoleAssignment assignment : roleService.findAll(minecraftUuid)) {
            roleConfig.find(assignment.roleId()).ifPresent(definition -> {
                if (definitions.stream().noneMatch(existing ->
                        existing.id().equals(definition.id()))) {
                    definitions.add(definition);
                }
            });
        }

        StringBuilder legacyName = new StringBuilder();
        for (RoleDefinition definition : definitions) {
            if (legacyName.length() > 0) {
                legacyName.append(' ');
            }
            legacyName.append('[')
                    .append(roleDisplay.formatRole(definition))
                    .append("§r]");
        }

        String teamTag = TeamFeatureModule.getDisplayTag(minecraftUuid, cluster);
        if (!teamTag.isBlank()) {
            if (legacyName.length() > 0) {
                legacyName.append(' ');
            }
            legacyName.append(teamTag);
        }
        if (legacyName.length() > 0) {
            legacyName.append(' ');
        }
        legacyName.append("§f").append(minecraftName);

        return LegacyComponentSerializer.legacySection().deserialize(legacyName.toString());
    }

    private void setEndState(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String discordId = requiredString(body, "discordId", 20);
        if (!isAuthorizedOwner(discordId)) {
            throw new SecurityException("Only the configured or linked Owner can change End settings.");
        }
        ClusterId cluster = ClusterId.fromKey(requiredString(body, "cluster", 16));
        if (cluster == null || !body.has("enabled") || !body.get("enabled").isJsonPrimitive()
                || !body.getAsJsonPrimitive("enabled").isBoolean()) {
            throw new IllegalArgumentException("cluster and a boolean enabled value are required.");
        }
        boolean enabled = body.get("enabled").getAsBoolean();
        boolean changed = callOnMainThread(() -> plugin.requireFeature(
                EndWorldFeatureModule.class).getService().setEnabled(cluster, enabled));
        if (!changed) {
            send(exchange, 409, error("end_change_failed", "Could not change this cluster's End state."));
            return;
        }
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("cluster", cluster.key());
        response.addProperty("enabled", enabled);
        send(exchange, 200, response);
    }

    private void restartServer(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String discordId = requiredString(body, "discordId", 20);
        if (!isAuthorizedOwner(discordId)) {
            throw new SecurityException("Only the configured or linked Owner can restart the server.");
        }
        boolean started = callOnMainThread(() -> plugin.requireFeature(
                InfoFeatureModule.class).getRestartService().startCountdown());
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("started", started);
        response.addProperty("warningSeconds", 300);
        send(exchange, started ? 202 : 409, response);
    }

    private void banPlayer(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String requestId = requiredString(body, "requestId", 128);
        String cached = repository.getCachedRequest(requestId).orElse(null);
        if (cached != null) {
            sendRaw(exchange, 200, cached);
            return;
        }

        String actorDiscordId = requiredString(body, "actorDiscordId", 20);
        UUID actorUuid = authorizeDiscordModerator(actorDiscordId);
        String playerName = requiredString(body, "playerName", 16);
        String duration = requiredString(body, "duration", 16).toLowerCase(Locale.ROOT);
        String reason = requiredString(body, "reason", 240);
        if (playerName.matches(".*[\\r\\n\\p{Cntrl}].*")
                || reason.matches(".*[\\r\\n\\p{Cntrl}].*")) {
            throw new IllegalArgumentException("Tên người chơi hoặc lý do có ký tự không hợp lệ.");
        }
        Long expiresAtMillis = parseBanExpiry(duration);
        boolean ownerActor = isAuthorizedOwner(actorDiscordId);

        JsonObject response = callOnMainThread(() -> {
            Player online = Bukkit.getPlayerExact(playerName);
            OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(playerName);
            if (online == null && !target.hasPlayedBefore()) {
                throw new IllegalArgumentException("Không tìm thấy người chơi đã từng vào server: " + playerName);
            }
            UUID targetUuid = target.getUniqueId();
            if (target.isOp() || OwnerIdentityService.isOwner(targetUuid)) {
                throw new SecurityException("Không thể ban Owner hoặc tài khoản OP.");
            }
            RoleDefinition targetRole = roleDisplay.getRole(target).orElse(null);
            if (targetRole != null && targetRole.id().equalsIgnoreCase("admin") && !ownerActor) {
                throw new SecurityException("Chỉ Owner mới được ban người có role Admin.");
            }

            String actualName = target.getName() == null ? playerName : target.getName();
            OfflinePlayer actor = actorUuid == null ? null : Bukkit.getOfflinePlayer(actorUuid);
            String actorName = actor == null || actor.getName() == null
                    ? plugin.getConfig().getString("discord-api.owner-fallback-name", ".PhucNe7251738")
                    : actor.getName();
            PlayerBan ban = new PlayerBan(
                    targetUuid,
                    actualName,
                    actorUuid,
                    actorName,
                    reason,
                    System.currentTimeMillis(),
                    expiresAtMillis
            );
            banService.ban(ban);

            JsonObject result = new JsonObject();
            result.addProperty("ok", true);
            result.addProperty("banned", true);
            result.addProperty("playerName", actualName);
            result.addProperty("reason", reason);
            result.addProperty("permanent", expiresAtMillis == null);
            if (expiresAtMillis != null) {
                result.addProperty("expiresAt", expiresAtMillis / 1000L);
            }
            return result;
        });
        repository.cacheRequest(requestId, "discord_ban", response.toString());
        send(exchange, 200, response);
    }

    private void unbanPlayer(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String requestId = requiredString(body, "requestId", 128);
        String cached = repository.getCachedRequest(requestId).orElse(null);
        if (cached != null) {
            sendRaw(exchange, 200, cached);
            return;
        }

        String actorDiscordId = requiredString(body, "actorDiscordId", 20);
        authorizeDiscordModerator(actorDiscordId);
        String playerName = requiredString(body, "playerName", 16);
        if (playerName.matches(".*[\\r\\n\\p{Cntrl}].*")) {
            throw new IllegalArgumentException("Tên người chơi không hợp lệ.");
        }

        JsonObject response = callOnMainThread(() -> {
            var removed = banService.unbanByName(playerName);
            if (removed.isEmpty()) {
                Player online = Bukkit.getPlayerExact(playerName);
                if (online != null) {
                    removed = banService.unban(online.getUniqueId());
                } else {
                    OfflinePlayer offline = Bukkit.getOfflinePlayer(playerName);
                    if (offline.hasPlayedBefore()) {
                        removed = banService.unban(offline.getUniqueId());
                    }
                }
            }
            JsonObject result = new JsonObject();
            result.addProperty("ok", true);
            result.addProperty("unbanned", removed.isPresent());
            if (removed.isPresent()) {
                result.addProperty("playerName", removed.get().playerName());
            }
            return result;
        });
        repository.cacheRequest(requestId, "discord_unban", response.toString());
        send(exchange, 200, response);
    }

    private UUID authorizeDiscordModerator(String discordId) throws Exception {
        if (isAuthorizedOwner(discordId)) {
            return OwnerIdentityService.getOwnerUuid();
        }
        UUID actorUuid = repository.findMinecraftUuid(discordId)
                .orElseThrow(() -> new SecurityException("Staff cần liên kết tài khoản Minecraft trước khi dùng lệnh."));
        boolean allowed = callOnMainThread(() -> {
            if (OwnerIdentityService.isOwner(actorUuid)) {
                return true;
            }
            Player online = Bukkit.getPlayer(actorUuid);
            if (online != null && roleDisplay.canBan(online)) {
                return true;
            }
            return roleService.find(actorUuid)
                    .map(RoleAssignment::roleId)
                    .map(role -> role.equalsIgnoreCase("admin"))
                    .orElse(false);
        });
        if (!allowed) {
            throw new SecurityException("Chỉ Owner, Admin hoặc người được cấp quyền ban trong PSCore mới dùng được lệnh này.");
        }
        return actorUuid;
    }

    private Long parseBanExpiry(String raw) {
        if (raw.equals("vv")) {
            return null;
        }
        Matcher matcher = Pattern.compile("([1-9][0-9]*)(m|h|d|w)").matcher(raw);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Thời hạn không hợp lệ. Dùng 30m, 2h, 7d, 2w hoặc vv.");
        }
        try {
            long amount = Long.parseLong(matcher.group(1));
            long multiplier = switch (matcher.group(2)) {
                case "m" -> 60_000L;
                case "h" -> 3_600_000L;
                case "d" -> 86_400_000L;
                case "w" -> 604_800_000L;
                default -> throw new IllegalArgumentException("Unsupported duration.");
            };
            return Math.addExact(System.currentTimeMillis(), Math.multiplyExact(amount, multiplier));
        } catch (ArithmeticException | NumberFormatException exception) {
            throw new IllegalArgumentException("Thời hạn quá lớn.");
        }
    }

    private void getCommands(HttpExchange exchange) throws Exception {
        String discordId = query(exchange, "discordId");
        if (!isAuthorizedOwner(discordId)) {
            throw new SecurityException("Chỉ Owner được xem danh sách lệnh server.");
        }
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.add("commands", buildCommandCatalog());
        send(exchange, 200, response);
    }

    private JsonArray buildCommandCatalog() {
        JsonArray result = new JsonArray();
        TreeMap<String, JsonObject> commands = new TreeMap<>();
        for (Plugin owner : Bukkit.getPluginManager().getPlugins()) {
            if (!owner.isEnabled()) {
                continue;
            }
            Map<String, Map<String, Object>> declared = owner.getDescription().getCommands();
            if (declared == null) {
                continue;
            }
            for (Map.Entry<String, Map<String, Object>> entry : declared.entrySet()) {
                String name = entry.getKey().toLowerCase(Locale.ROOT);
                if (ClusterCommandPolicy.isHiddenFromPlayers(name)) {
                    continue;
                }
                Map<String, Object> metadata = entry.getValue() == null ? Map.of() : entry.getValue();
                JsonObject item = new JsonObject();
                item.addProperty("name", name);
                item.addProperty("description", safePublicText(
                        String.valueOf(metadata.getOrDefault("description", "Chưa có mô tả.")), 300));
                item.addProperty("plugin", owner.getName());
                item.addProperty("cluster", owner.getName().equalsIgnoreCase("PSCore")
                        ? ClusterCommandPolicy.commandScope(name) : "both");
                item.addProperty("useful", owner.getName().equalsIgnoreCase("PSCore")
                        && ClusterCommandPolicy.isUsefulCommand(name));
                Object usage = metadata.get("usage");
                if (usage != null) {
                    item.addProperty("usage", safePublicText(String.valueOf(usage), 100));
                }
                Object aliases = metadata.get("aliases");
                if (aliases instanceof List<?> aliasList && !aliasList.isEmpty()) {
                    JsonArray aliasArray = new JsonArray();
                    for (Object alias : aliasList) {
                        String value = safePublicText(String.valueOf(alias), 32);
                        if (!value.isBlank()) {
                            aliasArray.add(value);
                        }
                    }
                    item.add("aliases", aliasArray);
                }
                String key = owner.getName().toLowerCase(Locale.ROOT) + ":" + name;
                commands.put(key, item);
            }
        }
        commands.values().forEach(result::add);
        return result;
    }

    private void getUpdatesSnapshot(HttpExchange exchange) throws Exception {
        String discordId = query(exchange, "discordId");
        if (!isAuthorizedOwner(discordId)) {
            throw new SecurityException("Chỉ Owner được kiểm tra bản cập nhật PSCore.");
        }

        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("version", plugin.getDescription().getVersion());
        response.add("features", readPublicManifestList("features"));
        response.add("changes", readPublicManifestList("changes"));
        response.add("newCommands", findNewPsCoreCommands());
        response.addProperty("summary", readPublicManifestSummary());
        send(exchange, 200, response);
    }

    private JsonArray readPublicManifestList(String key) {
        JsonArray result = new JsonArray();
        try (InputStream input = plugin.getResource("discord-public-updates.yml")) {
            if (input == null) {
                return result;
            }
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(input, StandardCharsets.UTF_8));
            for (Map<?, ?> entry : yaml.getMapList(key)) {
                Object rawName = entry.containsKey("name") ? entry.get("name") : entry.get("title");
                Object rawDescription = entry.get("description");
                String name = safePublicText(rawName == null ? "" : String.valueOf(rawName), 100);
                String description = safePublicText(
                        rawDescription == null ? "" : String.valueOf(rawDescription), 500);
                if (name.isBlank() || containsPrivateContent(name) || containsPrivateContent(description)) {
                    continue;
                }
                JsonObject item = new JsonObject();
                item.addProperty("name", name);
                item.addProperty("description", description);
                Object id = entry.get("id");
                if (id != null) {
                    String safeId = safePublicText(String.valueOf(id), 80);
                    if (containsPrivateContent(safeId)) {
                        continue;
                    }
                    item.addProperty("id", safeId);
                }
                result.add(item);
            }
        } catch (IOException | RuntimeException exception) {
            plugin.getLogger().warning("Could not read public Discord update manifest: " + exception.getMessage());
        }
        return result;
    }

    private String readPublicManifestSummary() {
        try (InputStream input = plugin.getResource("discord-public-updates.yml")) {
            if (input == null) {
                return "Chưa có thông tin cập nhật công khai.";
            }
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(input, StandardCharsets.UTF_8));
            String summary = safePublicText(yaml.getString("summary", ""), 500);
            return containsPrivateContent(summary) || summary.isBlank()
                    ? "Chưa có thông tin cập nhật công khai."
                    : summary;
        } catch (IOException | RuntimeException exception) {
            return "Chưa có thông tin cập nhật công khai.";
        }
    }

    private JsonArray findNewPsCoreCommands() {
        JsonArray result = new JsonArray();
        Set<String> baseline = loadPublishedCommandBaseline();
        Map<String, Map<String, Object>> declared = plugin.getDescription().getCommands();
        if (declared == null) {
            return result;
        }
        TreeMap<String, Map<String, Object>> sorted = new TreeMap<>(declared);
        for (Map.Entry<String, Map<String, Object>> entry : sorted.entrySet()) {
            String name = entry.getKey().toLowerCase(Locale.ROOT);
            if (baseline.contains(name) || ClusterCommandPolicy.isHiddenFromPlayers(name)) {
                continue;
            }
            JsonObject item = new JsonObject();
            item.addProperty("name", name);
            Object rawDescription = entry.getValue() == null
                    ? null : entry.getValue().get("description");
            String description = safePublicText(
                    rawDescription == null ? "Chức năng mới của PSCore." : String.valueOf(rawDescription), 300);
            if (containsPrivateContent(description)) {
                continue;
            }
            item.addProperty("description", description);
            item.addProperty("cluster", ClusterCommandPolicy.commandScope(name));
            result.add(item);
        }
        return result;
    }

    private Set<String> loadPublishedCommandBaseline() {
        Path file = plugin.getDataFolder().toPath().resolve("data/discord-command-baseline.txt");
        try {
            Files.createDirectories(file.getParent());
            if (!Files.exists(file)) {
                try (InputStream input = plugin.getResource("discord-command-baseline.txt")) {
                    if (input != null) {
                        Files.copy(input, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            if (!Files.exists(file)) {
                return Set.of();
            }
            return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                    .map(value -> value.trim().toLowerCase(Locale.ROOT))
                    .filter(value -> !value.isBlank())
                    .collect(java.util.stream.Collectors.toSet());
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not read Discord command baseline: " + exception.getMessage());
            return Set.of();
        }
    }

    private void markUpdatesPublished(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        String discordId = requiredString(body, "discordId", 20);
        if (!isAuthorizedOwner(discordId)) {
            throw new SecurityException("Chỉ Owner được xác nhận đã đăng bản cập nhật.");
        }
        Path file = plugin.getDataFolder().toPath().resolve("data/discord-command-baseline.txt");
        try {
            Files.createDirectories(file.getParent());
            Map<String, Map<String, Object>> declared = plugin.getDescription().getCommands();
            List<String> names = declared == null
                    ? new ArrayList<>()
                    : new ArrayList<>(declared.keySet());
            names.replaceAll(value -> value.toLowerCase(Locale.ROOT));
            names.sort(String::compareTo);
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temporary, names, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailure) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Không lưu được mốc cập nhật PSCore.", exception);
        }
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("saved", true);
        send(exchange, 200, response);
    }

    private String safePublicText(String value, int limit) {
        if (value == null) {
            return "";
        }
        String safe = value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ")
                .replace('\r', ' ').trim();
        if (safe.length() > limit) {
            safe = safe.substring(0, limit);
        }
        return safe;
    }

    private boolean containsPrivateContent(String value) {
        return value != null && Pattern.compile(
                "(?i)(token|secret|password|credential|private.?key|api.?key|webhook|database.?path|internal.?endpoint)")
                .matcher(value).find();
    }

    private JsonObject buildServerInfo() {
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("serverAddress", plugin.getConfigManager().getServerAddress());
        response.addProperty("onlinePlayers", Bukkit.getOnlinePlayers().size());
        response.addProperty("maxPlayers", Bukkit.getMaxPlayers());
        response.addProperty("uptimeSeconds", ManagementUptime.seconds());

        JsonArray tps = new JsonArray();
        try {
            for (double value : Bukkit.getServer().getTPS()) {
                tps.add(Math.round(Math.min(20.0, Math.max(0.0, value)) * 10.0) / 10.0);
            }
        } catch (RuntimeException exception) {
            tps.add(0);
        }
        response.add("tps", tps);

        var end = plugin.requireFeature(EndWorldFeatureModule.class).getService();
        JsonObject endStates = new JsonObject();
        endStates.addProperty("eco", end.isEnabled(ClusterId.ECO));
        endStates.addProperty("survival", end.isEnabled(ClusterId.SURVIVAL));
        response.add("end", endStates);

        JsonArray players = new JsonArray();
        for (Player player : Bukkit.getOnlinePlayers()) {
            JsonObject item = new JsonObject();
            item.addProperty("uuid", player.getUniqueId().toString());
            item.addProperty("name", player.getName());
            item.addProperty("cluster", clusters.getCluster(player)
                    .map(ClusterId::key).orElse("unselected"));
            item.addProperty("role", roleDisplay.getRole(player)
                    .map(RoleDefinition::displayName).orElse(""));
            players.add(item);
        }
        response.add("players", players);

        InfoFeatureModule info = plugin.requireFeature(InfoFeatureModule.class);
        response.addProperty("restartScheduled", info.getRestartService().isScheduled());
        response.addProperty("restartRemainingSeconds", info.getRestartService().getRemainingSeconds());
        return response;
    }

    private void authorizeRoleManager(String actorDiscordId, boolean ownerOnly) throws Exception {
        java.util.UUID actorUuid = repository.findMinecraftUuid(actorDiscordId)
                .orElseThrow(() -> new SecurityException("Discord actor must link a Minecraft account first."));
        boolean allowed = callOnMainThread(() -> {
            if (actorUuid.equals(OwnerIdentityService.getOwnerUuid())) {
                return true;
            }
            if (ownerOnly) {
                return false;
            }
            return roleService.find(actorUuid)
                    .map(RoleAssignment::roleId)
                    .map(role -> role.equalsIgnoreCase("admin"))
                    .orElse(false);
        });
        if (!allowed) {
            throw new SecurityException(ownerOnly
                    ? "Only the linked Owner can manage the Admin role."
                    : "Only the linked Owner or Admin can manage Minecraft ranks.");
        }
    }

    private void authorizeUnlink(String actorDiscordId, java.util.UUID targetUuid) throws Exception {
        java.util.UUID actorUuid = repository.findMinecraftUuid(actorDiscordId)
                .orElseThrow(() -> new SecurityException("Discord actor must link a Minecraft account first."));
        boolean allowed = callOnMainThread(() -> {
            boolean owner = actorUuid.equals(OwnerIdentityService.getOwnerUuid());
            String actorRole = roleService.find(actorUuid)
                    .map(RoleAssignment::roleId).orElse("");
            if (!owner && !actorRole.equalsIgnoreCase("admin")
                    && !actorRole.equalsIgnoreCase("helper")) {
                return false;
            }
            if (owner) {
                return true;
            }
            if (targetUuid.equals(OwnerIdentityService.getOwnerUuid())) {
                return false;
            }
            String targetRole = roleService.find(targetUuid)
                    .map(RoleAssignment::roleId).orElse("");
            return !targetRole.equalsIgnoreCase("admin")
                    && !targetRole.equalsIgnoreCase("helper");
        });
        if (!allowed) {
            throw new SecurityException("Only Owner, Admin or Helper may unlink; only Owner can unlink Admin/Helper.");
        }
    }

    private boolean isLinkedOwner(String discordId) {
        if (discordId == null || !discordId.matches("[0-9]{17,20}")) {
            return false;
        }
        UUID ownerUuid = OwnerIdentityService.getOwnerUuid();
        if (ownerUuid == null) {
            return false;
        }
        return repository.findDiscordId(ownerUuid)
                .map(discordId::equals)
                .orElse(false);
    }

    private boolean isConfiguredOwner(String discordId) {
        if (discordId == null || !discordId.matches("[0-9]{17,20}")) {
            return false;
        }
        String configured = plugin.getConfig().getString("discord-api.owner-discord-id", "").trim();
        return !configured.isBlank() && configured.equals(discordId);
    }

    private boolean isAuthorizedOwner(String discordId) {
        return isConfiguredOwner(discordId) || isLinkedOwner(discordId);
    }

    private boolean isAuthorized(Headers headers) {
        String value = headers.getFirst("Authorization");
        if (value == null || !value.startsWith("Bearer ")) {
            return false;
        }
        byte[] provided = value.substring(7).trim().getBytes(StandardCharsets.UTF_8);
        byte[] expected = token.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(provided, expected);
    }

    private JsonObject readJson(HttpExchange exchange) throws IOException {
        byte[] bytes = exchange.getRequestBody().readNBytes(bodyLimit + 1);
        if (bytes.length > bodyLimit) {
            throw new IllegalArgumentException("Request body is too large.");
        }
        if (bytes.length == 0) {
            throw new IllegalArgumentException("Request body is required.");
        }
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Request body must be valid JSON.");
        }
        if (!parsed.isJsonObject()) {
            throw new IllegalArgumentException("Request body must be a JSON object.");
        }
        return parsed.getAsJsonObject();
    }

    private String requiredString(JsonObject object, String key, int maxLength) {
        String value = optionalString(object, key, maxLength);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(key + " is required.");
        }
        return value;
    }

    private String optionalString(JsonObject object, String key, int maxLength) {
        if (!object.has(key) || object.get(key).isJsonNull()) {
            return null;
        }
        if (!object.get(key).isJsonPrimitive()
                || !object.getAsJsonPrimitive(key).isString()) {
            throw new IllegalArgumentException(key + " must be a string.");
        }
        String value = object.get(key).getAsString().trim();
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(key + " is too long.");
        }
        return value;
    }

    private Instant readInstant(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) {
            return null;
        }
        JsonElement value = object.get(key);
        try {
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                return Instant.ofEpochSecond(value.getAsLong());
            }
            return Instant.parse(value.getAsString());
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException(key + " must be an ISO-8601 timestamp or epoch seconds.");
        }
    }

    private String query(HttpExchange exchange, String key) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null || query.isBlank()) {
            return null;
        }
        for (String part : query.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2 && URLDecoder.decode(pair[0], StandardCharsets.UTF_8).equals(key)) {
                return URLDecoder.decode(pair[1], StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private <T> T callOnMainThread(Callable<T> callable) throws Exception {
        if (Bukkit.isPrimaryThread()) {
            return callable.call();
        }
        return Bukkit.getScheduler().callSyncMethod(plugin, callable).get(10, TimeUnit.SECONDS);
    }

    private JsonObject error(String code, String message) {
        JsonObject response = new JsonObject();
        response.addProperty("ok", false);
        response.addProperty("error", code);
        response.addProperty("message", message);
        return response;
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            return "Invalid request.";
        }
        return message.length() > 180 ? message.substring(0, 180) : message;
    }

    private void send(HttpExchange exchange, int status, JsonObject response) throws IOException {
        sendRaw(exchange, status, response.toString());
    }

    private void sendRaw(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.getResponseBody().flush();
    }

    public void stop() {
        if (server != null) {
            server.stop(1);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    private static final class ManagementUptime {
        private ManagementUptime() {
        }

        private static long seconds() {
            return java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime() / 1000L;
        }
    }
}
