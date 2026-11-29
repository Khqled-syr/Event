package me.khqled.event;

import me.khqled.core.api.CoreAPI;
import me.khqled.core.api.NameDecorationAPI;
import me.khqled.core.api.ScoreboardAPI;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * Everything Event shows around players goes through core, so nothing fights core's own
 * scoreboard: the sidebar (core's ScoreboardAPI), hidden nametags, the text and colour around
 * names (core's NameDecorationAPI). Core draws one scoreboard per player; Event never touches
 * Bukkit scoreboards or teams itself.
 */
public final class CoreDisplay {

    private static final String ID = "event";

    private final Event plugin;
    private final Map<UUID, ScoreboardAPI.Sidebar> sidebars = new ConcurrentHashMap<>();
    /** Nametag hidden from everyone (spectators, dead players, hiders...). */
    private final Set<UUID> hidden = ConcurrentHashMap.newKeySet();
    /** Extra per-viewer rules, e.g. DBD's killer can't see survivors. */
    private final List<BiPredicate<Player, Player>> rules = new CopyOnWriteArrayList<>();
    private final Map<UUID, NameDecorationAPI.Decoration> decorations = new ConcurrentHashMap<>();
    private final Map<UUID, NamedTextColor> colors = new ConcurrentHashMap<>();

    /** Text before a name and the name's colour, e.g. a duel team. */
    public record Style(@NotNull String prefix, @Nullable NamedTextColor color) {}

    /** Rules that give a player a {@link Style} (null = none), asked when names are drawn. */
    private final List<Function<Player, Style>> styles = new CopyOnWriteArrayList<>();
    /** Text after the name, only above the head (DBD health). */
    private final Map<UUID, NameDecorationAPI.Decoration> suffixes = new ConcurrentHashMap<>();

    public CoreDisplay(Event plugin) {
        this.plugin = plugin;
    }

    public void register() {
        CoreAPI core = CoreAPI.getInstance();
        core.getScoreboardAPI().register(plugin, ID, 60, player -> sidebars.get(player.getUniqueId()));
        NameDecorationAPI names = core.getNameDecorationAPI();
        names.register(plugin, ID, target -> {
            NameDecorationAPI.Decoration own = decorations.get(target.getUniqueId());
            if (own != null) return own;
            Style style = styleOf(target);
            return style == null || style.prefix().isEmpty() ? null : NameDecorationAPI.Decoration.atStart(style.prefix());
        });
        names.register(plugin, ID + "-overhead", target -> suffixes.get(target.getUniqueId()), null,
                place -> place == NameDecorationAPI.Place.NAMETAG);
        names.registerNametagColor(plugin, ID, (viewer, target) -> {
            NamedTextColor own = colors.get(target.getUniqueId());
            if (own != null) return own;
            Style style = styleOf(target);
            return style == null ? null : style.color();
        });
        names.registerNametagVisibility(plugin, ID, (viewer, target) -> {
            if (viewer.equals(target)) return false;
            if (hidden.contains(target.getUniqueId())) return true;
            for (BiPredicate<Player, Player> rule : rules) if (rule.test(viewer, target)) return true;
            return false;
        });
    }

    public void unregister() {
        try {
            CoreAPI core = CoreAPI.getInstance();
            core.getScoreboardAPI().unregister(plugin, ID);
            NameDecorationAPI names = core.getNameDecorationAPI();
            names.unregister(plugin, ID);
            names.unregister(plugin, ID + "-overhead");
            names.unregisterNametagColor(plugin, ID);
            names.unregisterNametagVisibility(plugin, ID);
        } catch (Throwable ignored) {
            // core already shutting down
        }
        sidebars.clear();
        hidden.clear();
        rules.clear();
        styles.clear();
        decorations.clear();
        colors.clear();
        suffixes.clear();
    }

    // ---- sidebar ----

    /** Shows {@code player} this sidebar (null = core's normal one). Redraws only when it changed. */
    public void sidebar(@NotNull Player player, @Nullable String title, @Nullable List<String> lines) {
        ScoreboardAPI.Sidebar board = title == null || lines == null ? null : new ScoreboardAPI.Sidebar(title, lines);
        ScoreboardAPI.Sidebar old = board == null ? sidebars.remove(player.getUniqueId()) : sidebars.put(player.getUniqueId(), board);
        if (!Objects.equals(old, board)) CoreAPI.getInstance().getScoreboardAPI().refresh(player);
    }

    public void forget(@NotNull UUID uuid) {
        sidebars.remove(uuid);
        hidden.remove(uuid);
        decorations.remove(uuid);
        colors.remove(uuid);
        suffixes.remove(uuid);
    }

    // ---- nametags ----

    /** Hides {@code player}'s nametag from everyone. */
    public void hide(@NotNull Player player) {
        if (hidden.add(player.getUniqueId())) refreshName(player);
    }

    public void show(@NotNull Player player) {
        if (hidden.remove(player.getUniqueId())) refreshName(player);
    }

    /** Adds a rule: true = {@code viewer} doesn't see {@code target}'s nametag. Main thread. */
    public void addRule(@NotNull BiPredicate<Player, Player> rule) {
        rules.add(rule);
    }

    /** Adds a style rule; call {@link #refreshNames()} when its answers change. */
    public void addStyle(@NotNull Function<Player, Style> style) {
        styles.add(style);
    }

    /** Removes a rule added with {@link #addRule} (a game being turned off). */
    public void removeRule(@NotNull BiPredicate<Player, Player> rule) {
        if (rules.remove(rule)) refreshNames();
    }

    /** Removes a style added with {@link #addStyle} (a game being turned off). */
    public void removeStyle(@NotNull Function<Player, Style> style) {
        if (styles.remove(style)) refreshNames();
    }

    private @Nullable Style styleOf(Player player) {
        for (Function<Player, Style> style : styles) {
            try {
                Style s = style.apply(player);
                if (s != null) return s;
            } catch (RuntimeException ignored) {
                // read off the main thread while the game changed; next draw gets it
            }
        }
        return null;
    }

    /** Text before the name (and its colour) above the head, in tab and chat, e.g. "&c&lR ". Null text clears it. */
    public void prefix(@NotNull Player player, @Nullable String text, @Nullable NamedTextColor color) {
        if (text == null) decorations.remove(player.getUniqueId());
        else decorations.put(player.getUniqueId(), NameDecorationAPI.Decoration.atStart(text));
        if (color == null) colors.remove(player.getUniqueId());
        else colors.put(player.getUniqueId(), color);
        refreshName(player);
    }

    /** Text after the name, only above the head, e.g. health. Null clears it. */
    public void suffix(@NotNull Player player, @Nullable String text) {
        NameDecorationAPI.Decoration old = text == null ? suffixes.remove(player.getUniqueId())
                : suffixes.put(player.getUniqueId(), NameDecorationAPI.Decoration.afterName(text));
        if (!Objects.equals(old, text == null ? null : NameDecorationAPI.Decoration.afterName(text))) refreshName(player);
    }

    /** Redraws one player's name for every viewer (cheap: only their nametag changed). */
    public void refreshName(@NotNull Player player) {
        CoreAPI.getInstance().getNameDecorationAPI().refresh(player);
    }

    /** Redraws every nametag (after a visibility rule's answer changed). */
    public void refreshNames() {
        CoreAPI.getInstance().getNameDecorationAPI().refreshAll();
    }
}
