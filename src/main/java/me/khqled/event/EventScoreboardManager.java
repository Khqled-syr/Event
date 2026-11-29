package me.khqled.event;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * Event's sidebar: which board (duel, DBD killer/survivor/spectator, hide and seek, lobby)
 * and its lines come from config.yml. Core draws it (core's ScoreboardAPI), so it never fights
 * core's own scoreboard; when Event has no board for a player, core's normal one shows.
 */
public class EventScoreboardManager {

    private final Event plugin;
    private BukkitTask updateTask;
    /** Whether the sidebar was on last tick, so turning it off (menu / modules) clears it once. */
    private boolean wasEnabled = true;

    public EventScoreboardManager(Event plugin) {
        this.plugin = plugin;
        startUpdateTask();
    }

    private void startUpdateTask() {
        int updateInterval = plugin.getConfig().getInt("scoreboard.update-interval", 20);

        updateTask = new BukkitRunnable() {
            @Override
            public void run() {
                boolean enabled = plugin.getConfig().getBoolean("scoreboard.enabled", true);
                if (!enabled) {
                    if (wasEnabled) for (Player player : Bukkit.getOnlinePlayers()) plugin.getDisplay().sidebar(player, null, null);
                    wasEnabled = false;
                    return;
                }
                wasEnabled = true;
                // Config and the lobby list read once per update, not once per player.
                titleCache.clear();
                linesCache.clear();
                lobbyCache = null;
                papi = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
                for (Player player : Bukkit.getOnlinePlayers()) {
                    updateScoreboard(player);
                }
            }
        }.runTaskTimer(plugin, 20L, updateInterval);
    }

    private final java.util.Map<String, String> titleCache = new java.util.HashMap<>();
    private final java.util.Map<String, List<String>> linesCache = new java.util.HashMap<>();
    private List<String> lobbyCache;
    private boolean papi;

    private String title(String path, String def) {
        return titleCache.computeIfAbsent(path, k -> plugin.getConfig().getString(k, def));
    }

    private List<String> lines(String path) {
        return linesCache.computeIfAbsent(path, k -> plugin.getConfig().getStringList(k));
    }

    public void updateScoreboard(Player player) {

        DBDManager dbdManager = plugin.getDbdManager();
        HSManager hsManager = plugin.getHsManager();
        DuelManager duelManager = plugin.getDuelManager();

        // Determine which game is active (priority: Duel > DBD > HS)
        boolean duelActive = duelManager != null && duelManager.isRunning();
        boolean dbdActive = dbdManager != null && dbdManager.isRunning();
        boolean hsActive = hsManager != null && hsManager.getState() != HSManager.GameState.LOBBY;

        List<String> lines;
        String title;

        if (duelActive) {
            title = title("duel.scoreboard.title", "&6&lDUEL");
            lines = lines("duel.scoreboard.lines");
        } else if (dbdActive) {
            // Check if player is killer or survivor for role-specific scoreboard
            boolean isKiller = dbdManager.isKiller(player.getUniqueId());
            boolean isSurvivor = dbdManager.isSurvivor(player.getUniqueId());

            if (isKiller) {
                title = title("deadbydaylight.scoreboard-killer.title", "&4&lKILLER");
                lines = lines("deadbydaylight.scoreboard-killer.lines");
                // Fallback to regular DBD scoreboard if killer-specific doesn't exist
                if (lines.isEmpty()) {
                    lines = lines("deadbydaylight.scoreboard-spectator.lines");
                }
            } else if (isSurvivor) {
                title = title("deadbydaylight.scoreboard-survivor.title", "&b&lSURVIVOR");
                lines = lines("deadbydaylight.scoreboard-survivor.lines");
                // Fallback to regular DBD scoreboard if survivor-specific doesn't exist
                if (lines.isEmpty()) {
                    lines = lines("deadbydaylight.scoreboard-spectator.lines");
                }
            } else {
                // Spectator or default
                title = title("deadbydaylight.scoreboard-spectator.title", "&c&lDEAD BY DAYLIGHT");
                lines = lines("deadbydaylight.scoreboard-spectator.lines");
            }
        } else if (hsActive) {
            title = title("hideandseek.scoreboard.title", "&e&lHIDE AND SEEK");
            lines = lines("hideandseek.scoreboard.lines");
        } else if (!plugin.getConfig().getBoolean("scoreboard.lobby-board", true)) {
            // No event running and the lobby board is off: core's own board shows
            plugin.getDisplay().sidebar(player, null, null);
            return;
        } else {
            title = title("scoreboard.lobby.title", "&6&lEVENTS");
            if (lobbyCache == null) lobbyCache = lobbyLines();
            lines = lobbyCache;
        }

        boolean hideEmpty = dbdActive && plugin.getConfig().getBoolean("deadbydaylight.scoreboard-spectator.hide-empty-lines", true);

        // Placeholders filled here, on the main thread (Event's placeholders read game state).
        // Core draws the board: & colours, hex and MiniMessage all work.
        List<String> processedLines = new ArrayList<>(lines.size());
        for (String line : lines) {
            String filled = papi && line.indexOf('%') >= 0 ? PlaceholderAPI.setPlaceholders(player, line) : line;
            // Lines that became empty only because a placeholder had nothing to show are left out
            if (hideEmpty && filled.trim().isEmpty() && !line.trim().isEmpty()) continue;
            processedLines.add(filled);
        }
        if (papi && title.indexOf('%') >= 0) title = PlaceholderAPI.setPlaceholders(player, title);
        plugin.getDisplay().sidebar(player, title, processedLines);
    }

    /**
     * The lobby board: {games} becomes one line per game that is on (with its status), or the
     * "none" line when every game is off; {online} is the player count.
     */
    private List<String> lobbyLines() {
        List<String> raw = lines("scoreboard.lobby.lines");
        String format = plugin.getConfig().getString("scoreboard.lobby.game-line", "&8» {color}{game} &7- {status}");
        String none = plugin.getConfig().getString("scoreboard.lobby.no-games", "&7  No games right now");
        String online = String.valueOf(Bukkit.getOnlinePlayers().size());
        List<String> out = new ArrayList<>(raw.size() + 3);
        for (String line : raw) {
            if (line.trim().equalsIgnoreCase("{games}")) {
                List<Game> games = plugin.enabledGames();
                if (games.isEmpty()) out.add(none);
                for (Game g : games) {
                    out.add(format.replace("{color}", g.color).replace("{game}", g.display)
                            .replace("{status}", plugin.gameStatus(g)));
                }
            } else {
                out.add(line.replace("{online}", online)
                        .replace("{games_on}", String.valueOf(plugin.enabledGames().size())));
            }
        }
        return out;
    }

    public void cleanup() {
        if (updateTask != null && !updateTask.isCancelled()) {
            updateTask.cancel();
            updateTask = null;
        }
        for (Player player : Bukkit.getOnlinePlayers()) plugin.getDisplay().sidebar(player, null, null);
    }
}
