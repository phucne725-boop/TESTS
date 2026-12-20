package vn.phuc.pscore.auth;

import org.bukkit.entity.Player;

public final class PaperDialogApiProbe {

    private static final String DIALOG_LIKE_CLASS =
            "net.kyori.adventure.dialog.DialogLike";
    private static final String PAPER_DIALOG_CLASS =
            "io.papermc.paper.dialog.Dialog";
    private static final String PAPER_DIALOG_RESPONSE_CLASS =
            "io.papermc.paper.dialog.DialogResponseView";

    public boolean isAvailable() {
        try {
            ClassLoader classLoader = Player.class.getClassLoader();

            Class<?> dialogLike = Class.forName(
                    DIALOG_LIKE_CLASS,
                    false,
                    classLoader
            );
            Class.forName(PAPER_DIALOG_CLASS, false, classLoader);
            Class.forName(PAPER_DIALOG_RESPONSE_CLASS, false, classLoader);

            Player.class.getMethod("showDialog", dialogLike);
            Player.class.getMethod("closeDialog");

            return true;
        } catch (ReflectiveOperationException | LinkageError exception) {
            return false;
        }
    }

    public boolean canShowDialog(Player player) {
        return player != null
                && player.isOnline()
                && isAvailable();
    }
}
