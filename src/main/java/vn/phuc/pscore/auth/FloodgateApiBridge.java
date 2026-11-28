package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

public final class FloodgateApiBridge {

    private static final String API_CLASS =
            "org.geysermc.floodgate.api.FloodgateApi";

    private final Object api;
    private final Class<?> apiType;

    private FloodgateApiBridge(Object api, Class<?> apiType) {
        this.api = api;
        this.apiType = apiType;
    }

    public static Optional<FloodgateApiBridge> create() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("floodgate");

        if (plugin == null || !plugin.isEnabled()) {
            return Optional.empty();
        }

        try {
            ClassLoader loader = plugin.getClass().getClassLoader();
            Class<?> type = Class.forName(API_CLASS, true, loader);
            Object instance = type.getMethod("getInstance").invoke(null);

            if (instance == null) {
                return Optional.empty();
            }

            return Optional.of(new FloodgateApiBridge(instance, type));

        } catch (ReflectiveOperationException | LinkageError exception) {
            return Optional.empty();
        }
    }

    public boolean isFloodgatePlayer(UUID playerId) {
        if (playerId == null) {
            return false;
        }

        try {
            Method method = apiType.getMethod(
                    "isFloodgatePlayer",
                    UUID.class
            );

            Object result = method.invoke(api, playerId);

            return result instanceof Boolean value && value;

        } catch (ReflectiveOperationException | LinkageError exception) {
            return false;
        }
    }

    public boolean sendForm(UUID playerId, Object form) {
        if (playerId == null || form == null) {
            return false;
        }

        try {
            Method method = Arrays.stream(apiType.getMethods())
                    .filter(candidate ->
                            candidate.getName().equals("sendForm"))
                    .filter(candidate ->
                            candidate.getParameterCount() == 2)
                    .filter(candidate ->
                            candidate.getParameterTypes()[0].equals(UUID.class))
                    .filter(candidate ->
                            candidate.getParameterTypes()[1]
                                    .isAssignableFrom(form.getClass()))
                    .findFirst()
                    .orElse(null);

            if (method == null) {
                return false;
            }

            Object result = method.invoke(api, playerId, form);

            return !(result instanceof Boolean value) || value;

        } catch (ReflectiveOperationException | LinkageError exception) {
            return false;
        }
    }
}
