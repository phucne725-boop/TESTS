package vn.phuc.pscore.discord;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import vn.phuc.pscore.PSCore;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Outbound encrypted WebSocket client. It connects from PikaMC to the public
 * WebSocket listener embedded in the existing WispByte Discord Bot process.
 */
public final class DiscordBridgeWebSocketClient implements WebSocket.Listener, AutoCloseable {

    private static final byte[] KEY_PREFIX = "PSCore-DiscordBridge-AES-GCM-v1\0".getBytes(StandardCharsets.UTF_8);
    private static final byte[] CLIENT_PROOF_PREFIX = "PSCore-DiscordBridge-Client-v1\0".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SERVER_PROOF_PREFIX = "PSCore-DiscordBridge-Server-v1\0".getBytes(StandardCharsets.UTF_8);
    private static final byte[] AAD = "PSCore-DiscordBridge-v1".getBytes(StandardCharsets.UTF_8);

    private final PSCore plugin;
    private final URI bridgeUri;
    private final String token;
    private final int localApiPort;
    private final int reconnectSeconds;
    private final HttpClient httpClient;
    private final ScheduledExecutorService scheduler;
    private final SecureRandom secureRandom = new SecureRandom();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean connecting = new AtomicBoolean(false);
    private final AtomicBoolean reconnectScheduled = new AtomicBoolean(false);
    private final Object sendLock = new Object();
    private final StringBuilder incomingText = new StringBuilder();

    private volatile WebSocket socket;
    private volatile boolean authenticated;
    private volatile byte[] challengeNonce;
    private CompletableFuture<Void> sendChain = CompletableFuture.completedFuture(null);

    public DiscordBridgeWebSocketClient(
            PSCore plugin,
            String bridgeUrl,
            String token,
            int localApiPort,
            int reconnectSeconds
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.bridgeUri = URI.create(Objects.requireNonNull(bridgeUrl, "bridgeUrl").trim());
        this.token = token == null ? "" : token.trim();
        this.localApiPort = localApiPort;
        this.reconnectSeconds = Math.max(2, Math.min(60, reconnectSeconds));
        if (!("ws".equalsIgnoreCase(bridgeUri.getScheme())
                || "wss".equalsIgnoreCase(bridgeUri.getScheme()))) {
            throw new IllegalArgumentException("Discord bridge URL must use ws:// or wss://.");
        }
        if (bridgeUri.getHost() == null || bridgeUri.getPort() < 1 || bridgeUri.getPort() > 65_535) {
            throw new IllegalArgumentException("Discord bridge URL must include a host and explicit port.");
        }
        if (this.token.length() < 32) {
            throw new IllegalArgumentException("discord-api.token must contain at least 32 characters.");
        }
        if (localApiPort < 1 || localApiPort > 65_535) {
            throw new IllegalArgumentException("Local Discord API port is invalid.");
        }
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "PSCore-Discord-WebSocket-Reconnect");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        scheduler.execute(this::connect);
        plugin.getLogger().info("Connecting outbound to the Discord Bot WebSocket bridge at "
                + bridgeUri.getHost() + ":" + bridgeUri.getPort() + bridgeUri.getPath());
    }

    private void connect() {
        if (!running.get() || socket != null || !connecting.compareAndSet(false, true)) {
            return;
        }
        try {
            httpClient.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .buildAsync(bridgeUri, this)
                    .whenComplete((webSocket, error) -> {
                        connecting.set(false);
                        if (error != null) {
                            socket = null;
                            authenticated = false;
                            plugin.getLogger().warning("Could not connect to Discord Bot WebSocket bridge: "
                                    + safeError(error) + ". Will retry in " + reconnectSeconds + " seconds.");
                            scheduleReconnect();
                        }
                    });
        } catch (RuntimeException exception) {
            connecting.set(false);
            plugin.getLogger().warning("Could not start Discord WebSocket connection: " + safeError(exception));
            scheduleReconnect();
        }
    }

    private void scheduleReconnect() {
        if (!running.get() || !reconnectScheduled.compareAndSet(false, true)) {
            return;
        }
        try {
            scheduler.schedule(() -> {
                reconnectScheduled.set(false);
                connect();
            }, reconnectSeconds, TimeUnit.SECONDS);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            reconnectScheduled.set(false);
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        socket = webSocket;
        authenticated = false;
        challengeNonce = null;
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        String complete = null;
        synchronized (incomingText) {
            incomingText.append(data);
            if (last) {
                complete = incomingText.toString();
                incomingText.setLength(0);
            }
        }
        if (complete != null) {
            handleFrame(webSocket, complete);
        }
        webSocket.request(1);
        return CompletableFuture.completedFuture(null);
    }

    private void handleFrame(WebSocket webSocket, String raw) {
        try {
            JsonObject frame = JsonParser.parseString(raw).getAsJsonObject();
            String type = stringValue(frame, "type");
            if ("challenge".equals(type)) {
                byte[] nonce = Base64.getDecoder().decode(stringValue(frame, "nonce"));
                if (nonce.length != 32) {
                    throw new IllegalArgumentException("Invalid bridge challenge length.");
                }
                challengeNonce = nonce;
                JsonObject auth = new JsonObject();
                auth.addProperty("type", "auth");
                auth.addProperty("proof", Base64.getEncoder().encodeToString(hmac(CLIENT_PROOF_PREFIX, nonce)));
                sendRaw(webSocket, auth.toString());
                return;
            }
            if ("auth_ok".equals(type)) {
                byte[] nonce = challengeNonce;
                if (nonce == null) {
                    throw new IllegalStateException("Bridge returned auth_ok without a challenge.");
                }
                byte[] supplied = Base64.getDecoder().decode(stringValue(frame, "proof"));
                byte[] expected = hmac(SERVER_PROOF_PREFIX, nonce);
                if (!MessageDigest.isEqual(expected, supplied)) {
                    throw new SecurityException("Discord Bot bridge server proof did not match.");
                }
                authenticated = true;
                JsonObject ready = new JsonObject();
                ready.addProperty("type", "ready");
                sendRaw(webSocket, ready.toString());
                plugin.getLogger().info("Authenticated encrypted WebSocket connection to Discord Bot is ready.");
                return;
            }
            if (!authenticated || !"secure".equals(type)) {
                throw new SecurityException("Unexpected frame before authenticated bridge session.");
            }
            JsonObject payload = decryptFrame(frame);
            if (!"request".equals(stringValue(payload, "type"))) {
                throw new IllegalArgumentException("Unsupported encrypted bridge message.");
            }
            forwardLocalApiRequest(webSocket, payload);
        } catch (Exception exception) {
            plugin.getLogger().warning("Rejected Discord WebSocket bridge frame: " + safeError(exception));
        }
    }

    private void forwardLocalApiRequest(WebSocket webSocket, JsonObject payload) {
        String requestId = stringValue(payload, "id");
        String method = stringValue(payload, "method").toUpperCase(java.util.Locale.ROOT);
        String path = stringValue(payload, "path");
        if (requestId.isBlank() || requestId.length() > 80
                || !("GET".equals(method) || "POST".equals(method))
                || !path.startsWith("/api/v1/") || path.contains("..")
                || path.indexOf('\r') >= 0 || path.indexOf('\n') >= 0) {
            sendApiResponse(webSocket, requestId, 400, errorBody("bad_request", "Invalid bridge request."));
            return;
        }

        URI target;
        try {
            target = URI.create("http://127.0.0.1:" + localApiPort + path);
        } catch (IllegalArgumentException exception) {
            sendApiResponse(webSocket, requestId, 400, errorBody("bad_request", "Invalid API path."));
            return;
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(target)
                .timeout(Duration.ofSeconds(25))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-store");
        JsonElement bodyElement = payload.get("body");
        if ("GET".equals(method)) {
            builder.GET();
        } else {
            builder.header("Content-Type", "application/json");
            String body = bodyElement == null || bodyElement.isJsonNull()
                    ? "{}" : bodyElement.toString();
            builder.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }

        httpClient.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .whenComplete((response, failure) -> {
                    if (failure != null) {
                        sendApiResponse(webSocket, requestId, 502,
                                errorBody("local_api_error", "PSCore internal API could not process the request."));
                        plugin.getLogger().warning("Local Discord API forwarding failed: " + safeError(failure));
                        return;
                    }
                    JsonObject responseBody;
                    try {
                        JsonElement parsed = JsonParser.parseString(response.body());
                        responseBody = parsed.isJsonObject()
                                ? parsed.getAsJsonObject()
                                : errorBody("invalid_response", "PSCore returned a non-object JSON response.");
                    } catch (RuntimeException exception) {
                        responseBody = errorBody("invalid_response", "PSCore returned an invalid JSON response.");
                    }
                    sendApiResponse(webSocket, requestId, response.statusCode(), responseBody);
                });
    }

    private void sendApiResponse(WebSocket webSocket, String requestId, int status, JsonObject body) {
        if (!running.get() || socket != webSocket || !authenticated) {
            return;
        }
        JsonObject response = new JsonObject();
        response.addProperty("type", "response");
        response.addProperty("id", requestId);
        response.addProperty("status", status);
        response.add("body", body);
        try {
            sendSecure(webSocket, response);
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not encrypt Discord API response: " + safeError(exception));
        }
    }

    private void sendSecure(WebSocket webSocket, JsonObject payload) throws Exception {
        byte[] nonce = new byte[12];
        secureRandom.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey(), "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(AAD);
        byte[] encrypted = cipher.doFinal(payload.toString().getBytes(StandardCharsets.UTF_8));
        JsonObject frame = new JsonObject();
        frame.addProperty("type", "secure");
        frame.addProperty("nonce", Base64.getEncoder().encodeToString(nonce));
        frame.addProperty("data", Base64.getEncoder().encodeToString(encrypted));
        sendRaw(webSocket, frame.toString());
    }

    private JsonObject decryptFrame(JsonObject frame) throws Exception {
        byte[] nonce = Base64.getDecoder().decode(stringValue(frame, "nonce"));
        byte[] encrypted = Base64.getDecoder().decode(stringValue(frame, "data"));
        if (nonce.length != 12) {
            throw new IllegalArgumentException("Invalid AES-GCM nonce length.");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey(), "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(AAD);
        String plaintext = new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        return JsonParser.parseString(plaintext).getAsJsonObject();
    }

    private byte[] aesKey() throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(KEY_PREFIX);
        return digest.digest(token.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] hmac(byte[] prefix, byte[] nonce) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update(prefix);
        return mac.doFinal(nonce);
    }

    private void sendRaw(WebSocket webSocket, String text) {
        synchronized (sendLock) {
            sendChain = sendChain.handle((ignored, failure) -> (Void) null)
                    .thenCompose(ignored -> webSocket.sendText(text, true))
                    .thenApply(ignored -> (Void) null);
        }
    }

    private static String stringValue(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? "" : value.getAsString();
    }

    private static JsonObject errorBody(String error, String message) {
        JsonObject object = new JsonObject();
        object.addProperty("ok", false);
        object.addProperty("error", error);
        object.addProperty("message", message);
        return object;
    }

    private static String safeError(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return current.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }

    @Override
    public CompletionStage<?> onPing(WebSocket webSocket, ByteBuffer message) {
        webSocket.request(1);
        return webSocket.sendPong(message);
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        if (socket == webSocket) {
            socket = null;
            authenticated = false;
            challengeNonce = null;
        }
        scheduleReconnect();
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        if (socket == webSocket) {
            socket = null;
            authenticated = false;
            challengeNonce = null;
        }
        plugin.getLogger().warning("Discord WebSocket bridge error: " + safeError(error));
        scheduleReconnect();
    }

    @Override
    public void close() {
        running.set(false);
        authenticated = false;
        WebSocket current = socket;
        socket = null;
        if (current != null) {
            try {
                current.sendClose(WebSocket.NORMAL_CLOSURE, "PSCore shutting down").join();
            } catch (RuntimeException ignored) {
                // The remote endpoint may already be disconnected.
            }
        }
        scheduler.shutdownNow();
    }
}
