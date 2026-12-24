package vn.phuc.pscore.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.endworld.EndWorldFeatureModule;
import vn.phuc.pscore.info.InfoFeatureModule;
import vn.phuc.pscore.role.RoleAssignment;
import vn.phuc.pscore.role.RoleConfigLoader;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.role.RoleService;
import vn.phuc.pscore.staff.OwnerIdentityService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
        var minecraftUuid = repository.findMinecraftUuid(discordId);
        JsonObject response = callOnMainThread(() -> {
            JsonObject result = new JsonObject();
            result.addProperty("ok", true);
            result.addProperty("linked", minecraftUuid.isPresent());
            minecraftUuid.ifPresent(uuid -> {
                result.addProperty("minecraftUuid", uuid.toString());
                OfflinePlayer player = Bukkit.getOfflinePlayer(uuid);
                if (player.getName() != null) {
                    result.addProperty("minecraftName", player.getName());
                }
                List<RoleAssignment> assignments = roleService.findAll(uuid);
                JsonArray roles = new JsonArray();
                for (RoleAssignment assignment : assignments) {
                    JsonObject role = new JsonObject();
                    role.addProperty("role", assignment.roleId());
                    if (assignment.expiresAt() != null) {
                        role.addProperty("expiresAt", assignment.expiresAt().getEpochSecond());
                    }
                    roles.add(role);
                }
                result.add("minecraftRoles", roles);
                if (!assignments.isEmpty()) {
                    RoleAssignment primary = assignments.get(0);
                    result.addProperty("minecraftRole", primary.roleId());
                    if (primary.expiresAt() != null) {
                        result.addProperty("roleExpiresAt", primary.expiresAt().getEpochSecond());
                    }
                }
            });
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
        if (!isLinkedOwner(discordId)) {
            throw new SecurityException("Only the linked Owner can access server information.");
        }
        JsonObject response = callOnMainThread(this::buildServerInfo);
        send(exchange, 200, response);
    }

    private void sendDiscordChat(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String discordId = requiredString(body, "discordId", 20);
        if (!isLinkedOwner(discordId)) {
            throw new SecurityException("Only the linked Owner can send Discord chat to Minecraft.");
        }
        ClusterId cluster = ClusterId.fromKey(requiredString(body, "cluster", 16));
        String content = requiredString(body, "content", 500).trim();
        if (cluster == null || content.isBlank() || content.length() > 500
                || content.indexOf('\n') >= 0 || content.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Invalid cluster or chat content.");
        }

        callOnMainThread(() -> {
            java.util.UUID ownerUuid = OwnerIdentityService.getOwnerUuid();
            OfflinePlayer owner = ownerUuid == null ? null : Bukkit.getOfflinePlayer(ownerUuid);
            String ownerName = owner == null || owner.getName() == null ? "Owner" : owner.getName();
            Component message = Component.text("[Discord] [Owner] " + ownerName + ": " + content);
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (clusters.getCluster(player).orElse(null) == cluster) {
                    player.sendMessage(message);
                }
            }
            return null;
        });

        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("cluster", cluster.key());
        send(exchange, 200, response);
    }

    private void setEndState(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        String discordId = requiredString(body, "discordId", 20);
        if (!isLinkedOwner(discordId)) {
            throw new SecurityException("Only the linked Owner can change End settings.");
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
        if (!isLinkedOwner(discordId)) {
            throw new SecurityException("Only the linked Owner can restart the server.");
        }
        boolean started = callOnMainThread(() -> plugin.requireFeature(
                InfoFeatureModule.class).getRestartService().startCountdown());
        JsonObject response = new JsonObject();
        response.addProperty("ok", true);
        response.addProperty("started", started);
        response.addProperty("warningSeconds", 300);
        send(exchange, started ? 202 : 409, response);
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
        java.util.UUID ownerUuid = OwnerIdentityService.getOwnerUuid();
        if (ownerUuid == null) {
            return false;
        }
        return repository.findDiscordId(ownerUuid)
                .map(discordId::equals)
                .orElse(false);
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
