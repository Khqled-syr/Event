package net.mchangout.event;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * Event's sidebar: which board (tournament, DBD killer/survivor/spectator, hide and seek, lobby)
 * and its lines come from config.yml. Core draws it (core's ScoreboardAPI), so it never fights
 * core's own scoreboard; when Event has no board for a player, core's normal one shows.
 */
public class EventScoreboardManager {

    private final Event plugin;
    private BukkitTask updateTask;
    private final boolean enabled;

    public EventScoreboardManager(Event plugin) {
        this.plugin = plugin;
        this.enabled = plugin.getConfig().getBoolean("scoreboard.enabled", true);

        if (enabled) {
            startUpdateTask();
        }
    }

    private void startUpdateTask() {
        int updateInterval = plugin.getConfig().getInt("scoreboard.update-interval", 20);

        updateTask = new BukkitRunnable() {
            @Override
            public void run() {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    updateScoreboard(player);
                }
            }
        }.runTaskTimer(plugin, 20L, updateInterval);
    }

    public void updateScoreboard(Player player) {
        if (!enabled) return;

        DBDManager dbdManager = plugin.getDbdManager();
        HSManager hsManager = plugin.getHsManager();
        TournamentManager tournamentManager = plugin.getTournamentManager();

        // Determine which game is active (priority: Tournament > DBD > HS)
        boolean tournamentActive = tournamentManager != null && tournamentManager.isRunning();
        boolean dbdActive = dbdManager != null && dbdManager.isRunning();
        boolean hsActive = hsManager != null && hsManager.getState() != HSManager.GameState.LOBBY;

        List<String> lines;
        String title;

        if (tournamentActive) {
            title = plugin.getConfig().getString("tournament.scoreboard.title", "&6&lTOURNAMENT");
            lines = plugin.getConfig().getStringList("tournament.scoreboard.lines");
        } else if (dbdActive) {
            // Check if player is killer or survivor for role-specific scoreboard
            boolean isKiller = dbdManager.isKiller(player.getUniqueId());
            boolean isSurvivor = dbdManager.isSurvivor(player.getUniqueId());

            if (isKiller) {
                title = plugin.getConfig().getString("deadbydaylight.scoreboard-killer.title", "&4&lKILLER");
                lines = plugin.getConfig().getStringList("deadbydaylight.scoreboard-killer.lines");
                // Fallback to regular DBD scoreboard if killer-specific doesn't exist
                if (lines.isEmpty()) {
                    plugin.getLogger().warning("Killer scoreboard lines empty, using default DBD scoreboard");
                    lines = plugin.getConfig().getStringList("deadbydaylight.scoreboard-spectator.lines");
                }
            } else if (isSurvivor) {
                title = plugin.getConfig().getString("deadbydaylight.scoreboard-survivor.title", "&b&lSURVIVOR");
                lines = plugin.getConfig().getStringList("deadbydaylight.scoreboard-survivor.lines");
                // Fallback to regular DBD scoreboard if survivor-specific doesn't exist
                if (lines.isEmpty()) {
                    plugin.getLogger().warning("Survivor scoreboard lines empty, using default DBD scoreboard");
                    lines = plugin.getConfig().getStringList("deadbydaylight.scoreboard-spectator.lines");
                }
            } else {
                // Spectator or default
                title = plugin.getConfig().getString("deadbydaylight.scoreboard-spectator.title", "&c&lDEAD BY DAYLIGHT");
                lines = plugin.getConfig().getStringList("deadbydaylight.scoreboard-spectator.lines");
            }
        } else if (hsActive) {
            title = plugin.getConfig().getString("hideandseek.scoreboard.title", "&e&lHIDE AND SEEK");
            lines = plugin.getConfig().getStringList("hideandseek.scoreboard.lines");
        } else if (!plugin.getConfig().getBoolean("scoreboard.lobby-board", true)) {
            // No event running and the lobby board is off: core's own board shows
            plugin.getDisplay().sidebar(player, null, null);
            return;
        } else {
            title = plugin.getConfig().getString("deadbydaylight.scoreboard-lobby.title", "&6&lEVENT LOBBY");
            lines = plugin.getConfig().getStringList("deadbydaylight.scoreboard-lobby.lines");
        }

        boolean papi = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
        boolean hideEmpty = dbdActive && plugin.getConfig().getBoolean("deadbydaylight.scoreboard-spectator.hide-empty-lines", true);

        // Placeholders filled here, on the main thread (Event's placeholders read game state).
        // Core draws the board: & colours, hex and MiniMessage all work.
        List<String> processedLines = new ArrayList<>(lines.size());
        for (String line : lines) {
            String filled = papi ? PlaceholderAPI.setPlaceholders(player, line) : line;
            // Lines that became empty only because a placeholder had nothing to show are left out
            if (hideEmpty && filled.trim().isEmpty() && !line.trim().isEmpty()) continue;
            processedLines.add(filled);
        }
        if (papi) title = PlaceholderAPI.setPlaceholders(player, title);
        plugin.getDisplay().sidebar(player, title, processedLines);
    }

    public void cleanup() {
        if (updateTask != null && !updateTask.isCancelled()) {
            updateTask.cancel();
            updateTask = null;
        }
        for (Player player : Bukkit.getOnlinePlayers()) plugin.getDisplay().sidebar(player, null, null);
    }
}
