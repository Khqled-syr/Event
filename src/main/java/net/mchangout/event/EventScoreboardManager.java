package net.mchangout.event;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.*;
import org.jetbrains.annotations.NotNull;

import java.util.*;

public class EventScoreboardManager {

    private final Event plugin;
    private BukkitTask updateTask;
    private final boolean enabled;
    private final Map<UUID, List<String>> playerScoreEntries = new HashMap<>();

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
        } else {
            title = plugin.getConfig().getString("deadbydaylight.scoreboard-lobby.title", "&6&lEVENT LOBBY");
            lines = plugin.getConfig().getStringList("deadbydaylight.scoreboard-lobby.lines");
        }

        // Process title
        title = ChatColor.translateAlternateColorCodes('&', title);
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            title = PlaceholderAPI.setPlaceholders(player, title);
        }

        // Get player's current scoreboard
        Scoreboard scoreboard = player.getScoreboard();

        // Get or create sidebar objective (clean up duplicates if found)
        Objective objective = scoreboard.getObjective("event_sidebar");
        if (objective == null) {
            objective = scoreboard.registerNewObjective("event_sidebar", Criteria.DUMMY, title);
        } else {
            objective.setDisplayName(title);
        }
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);

        // Process lines - translate colors and apply PlaceholderAPI
        List<String> processedLines = new ArrayList<>();
        for (String line : lines) {
            // Store original line to check if it was intentionally empty
            String originalLine = line;

            // Translate color codes
            line = ChatColor.translateAlternateColorCodes('&', line);

            // Apply PlaceholderAPI
            if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
                line = PlaceholderAPI.setPlaceholders(player, line);
            }

            // Only skip lines that became empty due to placeholder processing
            // Don't skip lines that were intentionally empty in config
            boolean wasOriginallyEmpty = originalLine.trim().isEmpty();
            boolean isNowEmpty = line.trim().isEmpty();

            if (isNowEmpty && !wasOriginallyEmpty) {
                // Line became empty after placeholder processing
                boolean hideEmpty = plugin.getConfig().getBoolean("deadbydaylight.scoreboard-spectator.hide-empty-lines", true);
                if (hideEmpty && dbdActive) {
                    continue;
                }
            }

            processedLines.add(line);
        }

        // Update scoreboard lines efficiently
        updateScoreboardLines(objective, processedLines, player.getUniqueId());
    }

    private void updateScoreboardLines(@NotNull Objective obj, List<String> newLines, UUID id) {
        Scoreboard board = obj.getScoreboard();
        List<String> current = playerScoreEntries.get(id);

        if (current == null || current.size() != newLines.size()) {
            if (current != null) {
                current.forEach(Objects.requireNonNull(board)::resetScores);
            }

            List<String> newEntries = new ArrayList<>();
            for (int i = 0; i < newLines.size(); i++) {
                String entry = createUniqueEntry(newLines.get(i), i);
                Score s = obj.getScore(entry);
                s.setScore(newLines.size() - i);
                s.numberFormat(NumberFormat.blank());
                newEntries.add(entry);
            }
            playerScoreEntries.put(id, newEntries);
            return;
        }

        List<String> updated = new ArrayList<>(current);
        for (int i = 0; i < newLines.size(); i++) {
            String newLine = newLines.get(i);
            String currentEntry = current.get(i);
            String currentLine = currentEntry == null ? "" : extractLineFromEntry(currentEntry);

            if (!newLine.equals(currentLine)) {
                if (currentEntry != null) {
                    Objects.requireNonNull(board).resetScores(currentEntry);
                }
                String newEntry = createUniqueEntry(newLine, i);
                Score s = obj.getScore(newEntry);
                s.setScore(newLines.size() - i);
                s.numberFormat(NumberFormat.blank());
                updated.set(i, newEntry);
            } else {
                Score s = obj.getScore(Objects.requireNonNull(currentEntry));
                s.setScore(newLines.size() - i);
            }
        }
        playerScoreEntries.put(id, updated);
    }

    private @NotNull String createUniqueEntry(String line, int pos) {
        // If line is empty, add a space so it displays properly
        if (line.trim().isEmpty()) {
            line = " ";
        }

        String unique = line;
        // Add uniqueness prefix to all positions to ensure no conflicts
        if (pos >= 0) {
            unique = "§r".repeat(Math.min(pos, 10)) + line;
        }
        // Minecraft scoreboards support up to 64 characters
        if (unique.length() > 64) {
            unique = unique.substring(0, 61) + "...";
        }
        return unique;
    }

    private String extractLineFromEntry(String entry) {
        // Remove the leading §r characters used for uniqueness
        return entry.replaceFirst("^(§r)+", "");
    }

    public void cleanup() {
        if (updateTask != null && !updateTask.isCancelled()) {
            updateTask.cancel();
            updateTask = null;
        }

        // Remove sidebar objective from all players and clear their entries
        for (Player player : Bukkit.getOnlinePlayers()) {
            Scoreboard scoreboard = player.getScoreboard();
            Objective objective = scoreboard.getObjective("event_sidebar");
            if (objective != null) {
                // Clear all scores before unregistering to prevent ghost entries
                for (String entry : scoreboard.getEntries()) {
                    if (entry.startsWith("§r")) { // Our unique prefix
                        scoreboard.resetScores(entry);
                    }
                }
                objective.unregister();
            }
        }

        // Also check main scoreboard for any leftover objectives
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager != null) {
            Scoreboard mainBoard = manager.getMainScoreboard();
            Objective mainObjective = mainBoard.getObjective("event_sidebar");
            if (mainObjective != null) {
                mainObjective.unregister();
            }
        }

        // Clear tracking
        playerScoreEntries.clear();
    }
}

