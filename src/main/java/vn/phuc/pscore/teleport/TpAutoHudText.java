package vn.phuc.pscore.teleport;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

public final class TpAutoHudText {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private TpAutoHudText() {
    }

    public static Component enabled() {
        return LEGACY.deserialize("§a✦ TP Auto đang bật");
    }
}
