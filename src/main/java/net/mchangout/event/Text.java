package net.mchangout.event;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Adventure helpers so the rest of the plugin can keep writing short {@code &a}-style strings
 * while only ever handing Paper real {@link Component}s (no deprecated String APIs).
 */
public final class Text {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private Text() {
    }

    /**
     * Parses a string with {@code &} (or {@code §}) colour codes into a component. Italic is
     * switched off unless the string asks for it, so item names/lore look like they used to.
     */
    public static Component c(String s) {
        if (s == null) return Component.empty();
        return LEGACY.deserialize(s.replace('§', '&'))
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Same as {@link #c(String)} but keeps {@code null} (e.g. to clear a custom name). */
    public static Component cOrNull(String s) {
        return s == null ? null : c(s);
    }

    public static List<Component> lore(List<String> lines) {
        if (lines == null) return null;
        List<Component> out = new ArrayList<>(lines.size());
        for (String line : lines) out.add(c(line));
        return out;
    }

    /** Plain text (no colours) of a component; empty string for {@code null}. */
    public static String plain(Component component) {
        return component == null ? "" : PLAIN.serialize(component);
    }

    public static Title title(String title, String subtitle) {
        return Title.title(c(title), c(subtitle));
    }

    /** Fade times are in ticks, like the old {@code Player#sendTitle}. */
    public static Title title(String title, String subtitle, int fadeIn, int stay, int fadeOut) {
        return Title.title(c(title), c(subtitle), Title.Times.times(ticks(fadeIn), ticks(stay), ticks(fadeOut)));
    }

    private static Duration ticks(int ticks) {
        return Duration.ofMillis(Math.max(0, ticks) * 50L);
    }
}
