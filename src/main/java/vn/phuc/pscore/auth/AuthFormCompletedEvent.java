
package vn.phuc.pscore.auth;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.Objects;

public final class AuthFormCompletedEvent extends Event {

    private static final HandlerList HANDLERS =
            new HandlerList();

    private final Player player;
    private final AuthFormType formType;
    private final AuthFormResult result;

    public AuthFormCompletedEvent(
            Player player,
            AuthFormType formType,
            AuthFormResult result
    ) {
        this.player = Objects.requireNonNull(player);
        this.formType = Objects.requireNonNull(formType);
        this.result = Objects.requireNonNull(result);
    }

    public Player getPlayer() {
        return player;
    }

    public AuthFormType getFormType() {
        return formType;
    }

    public AuthFormResult getResult() {
        return result;
    }

    public boolean isSuccessful() {
        return result.isSuccess();
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
