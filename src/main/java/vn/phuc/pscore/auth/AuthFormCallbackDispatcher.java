
package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.Objects;
import java.util.function.Consumer;

public final class AuthFormCallbackDispatcher {

    private final Plugin plugin;

    public AuthFormCallbackDispatcher(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin);
    }

    public void dispatch(
            Consumer<AuthFormSubmission> callback,
            AuthFormSubmission submission
    ) {
        Objects.requireNonNull(callback);
        Objects.requireNonNull(submission);

        Runnable task = () -> {
            if (!plugin.isEnabled()) {
                submission.close();
                return;
            }

            callback.accept(submission);
        };

        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public void dispatchCancel(Runnable callback) {
        Objects.requireNonNull(callback);

        if (Bukkit.isPrimaryThread()) {
            callback.run();
        } else {
            Bukkit.getScheduler().runTask(
                    plugin,
                    callback
            );
        }
    }
}
