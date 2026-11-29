package me.khqled.event;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public class EventPlaceholders extends PlaceholderExpansion {

    private final Event plugin;

    public EventPlaceholders(Event plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "event";
    }

    @Override
    public @NotNull java.util.List<String> getPlaceholders() {
        return PlaceholderList.names();
    }

    @Override
    public @NotNull String getAuthor() {
        return "Levaii";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onPlaceholderRequest(Player player, @NotNull String params) {
        // Tournament is now Duel: old %event_tournament_...% placeholders keep working
        if (params.startsWith("tournament_")) params = "duel_" + params.substring("tournament_".length());
        if (params.startsWith("stat_tournament_")) params = "stat_duel_" + params.substring("stat_tournament_".length());

        // %event_games% (games that are on), %event_games_count%, %event_<game>_enabled% / _status%
        if (params.equals("games")) {
            java.util.List<String> names = new java.util.ArrayList<>();
            for (Game g : plugin.enabledGames()) names.add(g.display);
            return names.isEmpty() ? "None" : String.join(", ", names);
        }
        if (params.equals("games_count")) return String.valueOf(plugin.enabledGames().size());
        for (Game g : Game.values()) {
            String key = g == Game.DBD ? "dbd" : g == Game.HS ? "hs" : "duel";
            if (params.equals(key + "_enabled")) return plugin.isGameEnabled(g) ? "true" : "false";
            if (params.equals(key + "_status")) return plugin.gameStatus(g);
        }

        // %event_stat_<game>_<stat>%: dbd / hideandseek / duel, e.g. %event_stat_dbd_escapes%
        if (params.startsWith("stat_") && player != null && plugin.getStats() != null) {
            String rest = params.substring(5);
            for (me.khqled.event.stats.EventStats.Mode mode : me.khqled.event.stats.EventStats.Mode.values()) {
                if (!rest.startsWith(mode.id + "_")) continue;
                String stat = rest.substring(mode.id.length() + 1);
                return me.khqled.event.stats.EventStats.format(mode, stat,
                        plugin.getStats().snapshot(player.getUniqueId(), mode));
            }
            return "0";
        }

        // Universal placeholder that works for both games
        if (params.equals("playername")) {
            if (player == null) return "";
            // Game colour while in a round / duel team, else the normal core-coloured name
            String color = plugin.gameColor(player);
            if (color != null) return color + player.getName();
            try {
                return me.khqled.core.api.CoreAPI.getInstance().getColorAPI().getColoredName(player);
            } catch (Throwable ex) {
                return player.getName();
            }
        }

        // Hide and Seek placeholders
        if (params.startsWith("hs_")) {
            HSManager hsManager = plugin.getHsManager();
            if (hsManager == null) return "";

            switch (params) {
                case "hs_state":
                    return hsManager.getState().name();

                case "hs_hiders":
                    return String.valueOf(hsManager.getHidersAlive());

                case "hs_seekers":
                    return String.valueOf(hsManager.getSeekersCount());

                case "hs_time_left":
                    return formatTime(hsManager.getTimeLeft());

                case "hs_time_left_seconds":
                    return String.valueOf(hsManager.getTimeLeft());

                case "hs_is_seeker":
                    return player != null && hsManager.isSeeker(player.getUniqueId()) ? "true" : "false";

                case "hs_is_hider":
                    return player != null && hsManager.isHider(player.getUniqueId()) ? "true" : "false";

                case "hs_is_spectator":
                    return player != null && hsManager.isSpectator(player.getUniqueId()) ? "true" : "false";

                case "hs_enabled":
                    return plugin.isHsEnabled() ? "Enabled" : "Disabled";

                case "hs_players":
                    return String.valueOf(hsManager.getTotalPlayers());

                case "hs_player_name":
                    if (player == null) return "";
                    return formatHSPlayerName(player, hsManager);
            }
        }

        // Dead by Daylight placeholders
        if (params.startsWith("dbd_")) {
            DBDManager dbdManager = plugin.getDbdManager();
            if (dbdManager == null) return "";

            switch (params) {
                case "dbd_state":
                    return dbdManager.getState().name();

                case "dbd_survivors_alive":
                    return String.valueOf(dbdManager.getSurvivorsAlive());

                case "dbd_survivors_downed":
                    return String.valueOf(dbdManager.getSurvivorsDowned());

                case "dbd_survivors_escaped":
                    return String.valueOf(dbdManager.getEscapedCount());

                case "dbd_generators_completed":
                    return String.valueOf(dbdManager.getGeneratorsCompleted());

                case "dbd_generators_required":
                    return String.valueOf(dbdManager.getGeneratorsRequired());

                case "dbd_generators_left":
                    return String.valueOf(dbdManager.getGeneratorsRequired() - dbdManager.getGeneratorsCompleted());

                case "dbd_time_left":
                    return dbdManager.getTimeRemaining();

                case "dbd_time_left_seconds":
                    return String.valueOf(dbdManager.getTimeRemainingSeconds());

                case "dbd_is_killer":
                    return player != null && dbdManager.isKiller(player.getUniqueId()) ? "true" : "false";

                case "dbd_is_survivor":
                    return player != null && dbdManager.isSurvivor(player.getUniqueId()) ? "true" : "false";

                case "dbd_is_spectator":
                    return player != null && dbdManager.isSpectator(player.getUniqueId()) ? "true" : "false";

                case "dbd_is_downed":
                    return player != null && dbdManager.isPlayerDowned(player.getUniqueId()) ? "true" : "false";

                case "dbd_enabled":
                    return plugin.isDbdEnabled() ? "Enabled" : "Disabled";

                case "dbd_total_survivors":
                    return String.valueOf(dbdManager.getTotalSurvivors());

                case "dbd_killer_name":
                    return dbdManager.getKillerName();

                case "dbd_survivor_health":
                    if (player != null) {
                        return String.valueOf(dbdManager.getSurvivorHealth(player.getUniqueId()));
                    }
                    return "0";

                case "dbd_survivor_health_hearts":
                    if (player != null && dbdManager.isSurvivor(player.getUniqueId())) {
                        int health = dbdManager.getSurvivorHealth(player.getUniqueId());
                        int maxHealth = dbdManager.getSurvivorMaxHealth();
                        return formatHealthHearts(health, maxHealth);
                    }
                    return "";

                case "dbd_is_running":
                    return dbdManager.isRunning() ? "true" : "false";

                case "dbd_is_lobby":
                    return dbdManager.isLobby() ? "true" : "false";

                case "dbd_player_name":
                    if (player == null) return "";
                    return formatDBDPlayerName(player, dbdManager);
            }
        }

        // Duel placeholders
        if (params.startsWith("duel_") || params.startsWith("duels_")) {
            DuelManager duelManager = plugin.getDuelManager();
            if (duelManager == null) return "";

            String param = params.replace("duel_", "").replace("duels_", "");

            switch (param) {
                case "state":
                    return duelManager.getState();

                case "red_players":
                    return String.valueOf(duelManager.getRedTeamSize());

                case "blue_players":
                    return String.valueOf(duelManager.getBlueTeamSize());

                case "match_duration":
                    return duelManager.getMatchDurationFormatted();

                case "match_duration_seconds":
                    return String.valueOf(duelManager.getMatchDurationSeconds());

                case "winner":
                    return duelManager.getWinner();

                case "loser":
                    return duelManager.getLoser();

                case "is_red":
                    return player != null && duelManager.isRedTeam(player.getUniqueId()) ? "true" : "false";

                case "is_blue":
                    return player != null && duelManager.isBlueTeam(player.getUniqueId()) ? "true" : "false";

                case "is_spectator":
                    return player != null && duelManager.isSpectator(player.getUniqueId()) ? "true" : "false";

                case "player_health":
                    if (player != null) {
                        return String.valueOf(duelManager.getPlayerHealth(player.getUniqueId()));
                    }
                    return "0";

                case "red_team_list":
                    return formatTeamListWithHP(duelManager.getRedTeamPlayers(), duelManager);

                case "blue_team_list":
                    return formatTeamListWithHP(duelManager.getBlueTeamPlayers(), duelManager);

                case "is_running":
                    return duelManager.isRunning() ? "true" : "false";
            }
        }

        return null;
    }

    private String formatTime(int seconds) {
        int minutes = seconds / 60;
        int secs = seconds % 60;
        return String.format("%02d:%02d", minutes, secs);
    }

    private String formatHealthHearts(int health, int maxHealth) {
        StringBuilder hearts = new StringBuilder();
        for (int i = 1; i <= maxHealth; i++) {
            if (i <= health) {
                hearts.append("&c❤"); // Red filled heart for current health
            } else {
                hearts.append("&7❤"); // Gray heart for lost health
            }
        }
        return hearts.toString();
    }

    private String formatHSPlayerName(Player player, HSManager hsManager) {
        String name = player.getName();
        boolean isSpectator = hsManager.isSpectator(player.getUniqueId());
        boolean isHider = hsManager.isHider(player.getUniqueId());
        boolean isSeeker = hsManager.isSeeker(player.getUniqueId());

        // If spectator (dead), make it italic and gray
        if (isSpectator) {
            return "&7&o" + name;
        }

        // If hider and alive, make it yellow
        if (isHider) {
            return "&e" + name;
        }

        // If seeker, make it red
        if (isSeeker) {
            return "&c" + name;
        }

        // Default: return normal name
        return name;
    }

    private String formatDBDPlayerName(Player player, DBDManager dbdManager) {
        String name = player.getName();
        boolean isSpectator = dbdManager.isSpectator(player.getUniqueId());
        boolean isKiller = dbdManager.isKiller(player.getUniqueId());
        boolean isSurvivor = dbdManager.isSurvivor(player.getUniqueId());
        boolean isEscaped = dbdManager.hasEscaped(player.getUniqueId());

        // If escaped, make it green (alive and won)
        if (isEscaped) {
            return "&a" + name;
        }

        // If spectator (dead), make it italic and gray
        if (isSpectator) {
            return "&7&o" + name;
        }

        // If killer, make it red
        if (isKiller) {
            return "&c" + name;
        }

        // If survivor and alive, make it yellow
        if (isSurvivor) {
            return "&e" + name;
        }

        // Default: return normal name
        return name;
    }

    private String formatDuelPlayerName(Player player, DuelManager duelManager) {
        String name = player.getName();
        boolean isSpectator = duelManager.isSpectator(player.getUniqueId());
        boolean isRed = duelManager.isRedTeam(player.getUniqueId());
        boolean isBlue = duelManager.isBlueTeam(player.getUniqueId());

        // If spectator (dead), make it italic and gray
        if (isSpectator) {
            return "&7&o" + name;
        }

        // If red team, make it red
        if (isRed) {
            return "&c" + name;
        }

        // If blue team, make it blue
        if (isBlue) {
            return "&9" + name;
        }

        // Default: return normal name
        return name;
    }

    private String formatTeamListWithHP(java.util.List<String> playerNames, DuelManager duelManager) {
        if (playerNames.isEmpty()) {
            return "&7None";
        }

        java.util.List<String> formattedPlayers = new java.util.ArrayList<>();
        for (String playerName : playerNames) {
            Player player = org.bukkit.Bukkit.getPlayer(playerName);
            if (player != null) {
                int hp = duelManager.getPlayerHealth(player.getUniqueId());
                // Show player name with HP hearts (e.g., "Steve &c❤❤❤❤❤❤❤❤❤❤")
                String hearts = formatDuelHealthHearts(hp);
                formattedPlayers.add(playerName + " " + hearts);
            } else {
                // Player offline or not found
                formattedPlayers.add(playerName + " &7(Offline)");
            }
        }

        return String.join("&7, ", formattedPlayers);
    }

    private String formatDuelHealthHearts(int health) {
        // Health is out of 20 (minecraft default)
        int hearts = health / 2; // Convert to hearts (20 HP = 10 hearts)
        StringBuilder result = new StringBuilder();

        for (int i = 0; i < hearts; i++) {
            result.append("&c❤");
        }

        // If odd health (half heart)
        if (health % 2 == 1) {
            result.append("&c❥"); // Half heart symbol
        }

        return result.toString();
    }
}
//
//                case "dbd_time_left":
//                    return formatTime(dbdManager.getTimeLeft());
//
//                case "dbd_time_left_seconds":
//                    return String.valueOf(dbdManager.getTimeLeft());
//
//                case "dbd_game_duration":
//                    return formatTime(dbdManager.getGameDuration());
//
//                case "dbd_game_duration_seconds":
//                    return String.valueOf(dbdManager.getGameDuration());
//
//                case "dbd_is_killer":
//                    return player != null && dbdManager.isKiller(player.getUniqueId()) ? "true" : "false";
//
//                case "dbd_is_survivor":
//                    return player != null && dbdManager.isSurvivor(player.getUniqueId()) ? "true" : "false";
//
//                case "dbd_is_downed":
//                    return player != null && dbdManager.isDowned(player.getUniqueId()) ? "true" : "false";
//
//                case "dbd_is_spectator":
//                    return player != null && dbdManager.isSpectator(player.getUniqueId()) ? "true" : "false";
//
//                case "dbd_enabled":
//                    return plugin.isDbdEnabled() ? "Enabled" : "Disabled";
//
//                case "dbd_players":
//                    return String.valueOf(dbdManager.getTotalPlayers());
//
//                case "dbd_player_health":
//                    return player != null ? String.valueOf(dbdManager.getPlayerHealth(player.getUniqueId())) : "0";
//
//                case "dbd_killer_name":
//                    return dbdManager.getKillerName();
//
//                case "dbd_role":
//                    if (player == null) return "";
//                    if (dbdManager.isKiller(player.getUniqueId())) return "Killer";
//                    if (dbdManager.isSurvivor(player.getUniqueId())) return "Survivor";
//                    if (dbdManager.isSpectator(player.getUniqueId())) return "Spectator";
//                    return "None";
//            }
//        }
//
//        return null;
//    }
//
//    private String formatTime(int seconds) {
//        if (seconds < 0) return "0:00";
//        int minutes = seconds / 60;
//        int secs = seconds % 60;
//        return String.format("%d:%02d", minutes, secs);
//    }
//}
//
