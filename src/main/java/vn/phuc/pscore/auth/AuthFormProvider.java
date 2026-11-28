
package vn.phuc.pscore.auth;

import org.bukkit.entity.Player;

import java.util.function.Consumer;

public interface AuthFormProvider {

    String getProviderId();

    int getPriority();

    boolean supports(Player player);

    /**
     * Checks whether this form provider is currently available.
     *
     * @return true when the provider can display forms
     */
    default boolean isAvailable() {
        return true;
    }

    void open(
            Player player,
            AuthFormDefinition definition,
            Consumer<AuthFormSubmission> onSubmit,
            Runnable onCancel
    );

    default void close(Player player) {
    }
}
