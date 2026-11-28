package vn.phuc.pscore.auth;

import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.Objects;
import java.util.function.BiConsumer;

public final class PaperDialogActionFactory {

    public DialogAction create(
            BiConsumer<DialogResponseView, Player> callback
    ) {
        Objects.requireNonNull(callback);

        return DialogAction.customClick(
                (response, audience) -> {
                    if (!(audience instanceof Player player)) {
                        return;
                    }

                    callback.accept(response, player);
                },
                ClickCallback.Options.builder()
                        .uses(1)
                        .lifetime(Duration.ofMinutes(2))
                        .build()
        );
    }
}
