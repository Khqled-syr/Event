package me.khqled.event;

import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.NonNull;

public class Event extends JavaPlugin implements Listener {

    private HSManager hsManager;
    private DBDManager dbdManager;
    private DuelManager duelManager;
    private EventScoreboardManager scoreboardManager;
    private CoreDisplay display;
    private boolean hsEnabled;
    private boolean dbdEnabled;
    private boolean duelEnabled;
    private boolean autoTeleport;
    private me.khqled.event.stats.EventStats stats;
    private Spectators spectators;
    private GameRules rules;
    private me.khqled.event.gui.EventMenu menu;
    private me.khqled.event.gui.StatsMenu statsMenu;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        migrateConfig();
        // New options (stats storage, join messages, lobby sidebar...) added to older config.yml files.
        getConfig().options().copyDefaults(true);
        saveConfig();
        hsEnabled = getConfig().getBoolean("hideandseek.enabled", true);
        dbdEnabled = getConfig().getBoolean("deadbydaylight.enabled", true);
        duelEnabled = getConfig().getBoolean("duel.enabled", true);
        autoTeleport = true; // players joining always go to the lobby spawn (when one is set)

        getServer().getPluginManager().registerEvents(this, this);
        spectators = new Spectators(this);
        rules = new GameRules(this);
        rules.start();

        // Sidebar, nametags and name tags all go through core (one scoreboard per player).
        display = new CoreDisplay(this);
        display.register();

        if (hsEnabled) {
            hsManager = new HSManager(this);
        }
        if (dbdEnabled) {
            dbdManager = new DBDManager(this);
        }
        if (duelEnabled) {
            duelManager = new DuelManager(this);
        }

        // Register PlaceholderAPI expansion
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new EventPlaceholders(this).register();
            getLogger().info("PlaceholderAPI expansion registered!");
        }

        // Initialize scoreboard manager
        scoreboardManager = new EventScoreboardManager(this);

        // Stats (SQLite / MariaDB / MongoDB), shown in core's /profile too
        if (getConfig().getBoolean("stats.enabled", true)) {
            stats = new me.khqled.event.stats.EventStats(this);
            stats.start();
        }

        menu = new me.khqled.event.gui.EventMenu(this);
        statsMenu = new me.khqled.event.gui.StatsMenu(this);
        registerModules();
        PlaceholderList.register(this); // shown in /core -> Admin -> Placeholders
        try {
            // %core_displayname% shows the game colour while someone is in a round or a duel team
            me.khqled.core.api.CoreAPI.getInstance().getColorAPI().registerGameColor(this, this::gameColor);
        } catch (Throwable ex) {
            getLogger().warning("This core is too old for game name colours: " + ex.getMessage());
        }
    }

    // ---- games on / off ----------------------------------------------------------------------------

    public boolean isGameEnabled(Game game) {
        return switch (game) {
            case DBD -> dbdEnabled;
            case HS -> hsEnabled;
            case DUEL -> duelEnabled;
        };
    }

    /**
     * Turns a game on or off right away (saved in config.yml): off ends a running round, removes
     * what it placed (holograms, medkits, team prefixes) and takes it off the sidebar.
     */
    public void setGameEnabled(Game game, boolean on) {
        if (isGameEnabled(game) == on) return;
        getConfig().set(game.path + ".enabled", on);
        saveConfig();
        switch (game) {
            case DBD -> {
                if (on) {
                    dbdManager = new DBDManager(this);
                } else if (dbdManager != null) {
                    dbdManager.dispose();
                    dbdManager = null;
                }
                dbdEnabled = on;
            }
            case HS -> {
                if (on) {
                    hsManager = new HSManager(this);
                } else if (hsManager != null) {
                    hsManager.cleanup();
                    hsManager = null;
                }
                hsEnabled = on;
            }
            case DUEL -> {
                if (on) {
                    duelManager = new DuelManager(this);
                } else if (duelManager != null) {
                    duelManager.dispose();
                    duelManager = null;
                }
                duelEnabled = on;
            }
        }
        getLogger().info(game.display + " turned " + (on ? "on" : "off") + ".");
    }

    public java.util.List<Game> enabledGames() {
        java.util.List<Game> list = new java.util.ArrayList<>();
        for (Game g : Game.values()) if (isGameEnabled(g)) list.add(g);
        return list;
    }

    /** "Waiting", "Starting" or "Live" for the sidebar and menus. */
    public String gameStatus(Game game) {
        switch (game) {
            case DBD -> {
                if (dbdManager == null) return "&cOff";
                if (dbdManager.isRunning()) return "&aLive";
                return dbdManager.getState() == DBDManager.GameState.COUNTDOWN ? "&eStarting" : "&7Waiting";
            }
            case HS -> {
                if (hsManager == null) return "&cOff";
                return switch (hsManager.getState()) {
                    case LOBBY -> "&7Waiting";
                    case COUNTDOWN -> "&eStarting";
                    default -> "&aLive";
                };
            }
            default -> {
                if (duelManager == null) return "&cOff";
                if (duelManager.isInCountdown()) return "&eStarting";
                return duelManager.isRunning() ? "&aLive" : "&7Waiting";
            }
        }
    }

    public boolean isAutoTeleport() {
        return autoTeleport;
    }

    /** config.yml read again and every game's settings applied (games turned on/off as set). */
    public void reloadAll() {
        reloadConfig();
        migrateConfig();
        for (Game g : Game.values()) setGameEnabled(g, getConfig().getBoolean(g.path + ".enabled", true));
        if (hsManager != null) hsManager.reloadSettings();
        if (dbdManager != null) dbdManager.reloadSettings();
    }

    public Spectators getSpectators() {
        return spectators;
    }

    public GameRules getRules() {
        return rules;
    }

    /** True while {@code id} plays a round (not watching): killer/survivor, seeker/hider, fighter. */
    public boolean isPlaying(java.util.UUID id) {
        return playingGame(id) != null;
    }

    /** The game {@code id} is playing a round of right now (not watching), or null. */
    public Game playingGame(java.util.UUID id) {
        if (dbdManager != null && dbdManager.isRunning() && !dbdManager.isSpectator(id)
                && (dbdManager.isKiller(id) || dbdManager.isSurvivor(id))) return Game.DBD;
        if (hsManager != null && hsManager.isRunning() && !hsManager.isSpectator(id)
                && (hsManager.isSeeker(id) || hsManager.isHider(id))) return Game.HS;
        if (duelManager != null && duelManager.isRunning()
                && duelManager.isInMatch(id) && !duelManager.isSpectator(id)) return Game.DUEL;
        return null;
    }

    /** Where someone who isn't playing belongs: a game's lobby spawn, else {@code world}'s spawn. */
    public Location lobbyLocation(org.bukkit.World world) {
        if (duelManager != null && duelManager.getSpawn() != null) return duelManager.getSpawn();
        if (dbdManager != null && dbdManager.getSpawn() != null) return dbdManager.getSpawn();
        if (hsManager != null && hsManager.getSpawn() != null) return hsManager.getSpawn();
        return world.getSpawnLocation();
    }

    /**
     * The colour of a player's name for their game (shown by %core_displayname% and
     * %event_playername%): duel team red / blue, the killer red, survivors / hiders yellow,
     * seekers red, escaped green, players out of the round grey. Null = their normal core colour.
     */
    public String gameColor(Player p) {
        java.util.UUID id = p.getUniqueId();
        if (duelManager != null) {
            if (duelManager.isRunning() && duelManager.wasInMatch(id) && duelManager.isSpectator(id)) return "&7&o";
            if (duelManager.isRedTeam(id)) return "&c";
            if (duelManager.isBlueTeam(id)) return "&9";
        }
        if (dbdManager != null && dbdManager.isRunning()) {
            if (dbdManager.hasEscaped(id)) return "&a";
            if (dbdManager.isKiller(id)) return "&c";
            if (dbdManager.isSurvivor(id)) return "&e";
            if (dbdManager.wasInRound(id)) return "&7&o";
        }
        if (hsManager != null && hsManager.isRunning()) {
            if (hsManager.isSeeker(id)) return "&c";
            if (hsManager.isHider(id)) return "&e";
            if (hsManager.wasInRound(id)) return "&7&o";
        }
        return null;
    }

    /** Gives a player's tablist name back to core (its format, e.g. %core_displayname%). */
    public static void restoreTabName(Player p) {
        try {
            me.khqled.core.api.CoreAPI.getInstance().getTablistAPI().refreshName(p);
        } catch (Throwable ex) {
            p.playerListName(null);
        }
    }

    /** Spectator mode that can always fly (without flight a spectator falls through the world). */
    public static void spectate(Player p) {
        p.setGameMode(GameMode.SPECTATOR);
        p.setAllowFlight(true);
        p.setFlying(true);
    }

    public me.khqled.event.stats.EventStats getStats() {
        return stats;
    }

    public me.khqled.event.gui.EventMenu getMenu() {
        return menu;
    }

    public me.khqled.event.gui.StatsMenu getStatsMenu() {
        return statsMenu;
    }

    /** Event's toggles in core's menu: /core -> Admin -> Modules -> Event. */
    private void registerModules() {
        try {
            var api = me.khqled.core.api.CoreAPI.getInstance().getModulesAPI();
            for (Game g : Game.values()) {
                api.register(this, g.path, "Games", g.display, g.icon,
                        "The " + g.display + " event. Off ends a running round and hides it from the sidebar.",
                        () -> isGameEnabled(g), on -> setGameEnabled(g, on));
            }
            flag(api, "join-messages", "Lobby", "Join / Quit Messages", Material.NAME_TAG,
                    "Announce players joining and leaving.", "join-messages");
        } catch (Throwable ex) {
            getLogger().warning("Could not add Event's modules to core: " + ex.getMessage());
        }
    }

    private void flag(me.khqled.core.api.ModulesAPI api, String id, String category, String name, Material icon,
                      String description, String path) {
        api.register(this, id, category, name, icon, description,
                () -> getConfig().getBoolean(path, true), on -> {
                    getConfig().set(path, on);
                    saveConfig();
                });
    }

    /** "Tournament" is now "Duel": its config section, tournament.yml and placeholders move over. */
    private void migrateTournamentToDuel(org.bukkit.configuration.file.FileConfiguration config) {
        java.io.File oldFile = new java.io.File(getDataFolder(), "tournament.yml");
        java.io.File newFile = new java.io.File(getDataFolder(), "duel.yml");
        if (oldFile.exists() && !newFile.exists() && oldFile.renameTo(newFile)) {
            getLogger().info("tournament.yml renamed to duel.yml (Tournament is now called Duel).");
        }
        boolean changed = false;
        var old = config.getConfigurationSection("tournament");
        if (old != null && !config.contains("duel", true)) {
            for (var entry : old.getValues(true).entrySet()) {
                if (entry.getValue() instanceof org.bukkit.configuration.ConfigurationSection) continue;
                config.set("duel." + entry.getKey(), renamePlaceholders(entry.getValue()));
            }
            config.set("tournament", null);
            changed = true;
            getLogger().info("Config section 'tournament' moved to 'duel' (Tournament is now called Duel).");
        }
        // Other boards that show tournament placeholders
        for (String path : new String[]{"scoreboard.lobby.lines", "deadbydaylight.scoreboard-spectator.lines"}) {
            if (!config.contains(path, true)) continue;
            Object value = config.get(path);
            Object renamed = renamePlaceholders(value);
            if (!renamed.equals(value)) {
                config.set(path, renamed);
                changed = true;
            }
        }
        if (changed) saveConfig();
    }

    /** The old hard-coded "mchangout.net" on the boards becomes core's network address (Branding). */
    private void migrateServerAddress(org.bukkit.configuration.file.FileConfiguration config) {
        boolean changed = false;
        for (String path : config.getKeys(true)) {
            if (!config.contains(path, true)) continue;
            Object value = config.get(path);
            if (value instanceof java.util.List<?> list) {
                java.util.List<Object> out = new java.util.ArrayList<>(list.size());
                boolean hit = false;
                for (Object o : list) {
                    if (o instanceof String str && str.contains("mchangout.net")) {
                        out.add(str.replace("mchangout.net", "%core_brand_ip%"));
                        hit = true;
                    } else {
                        out.add(o);
                    }
                }
                if (hit) {
                    config.set(path, out);
                    changed = true;
                }
            } else if (value instanceof String str && str.contains("mchangout.net")) {
                config.set(path, str.replace("mchangout.net", "%core_brand_ip%"));
                changed = true;
            }
        }
        if (changed) {
            saveConfig();
            getLogger().info("Replaced 'mchangout.net' on the boards with %core_brand_ip% (set it in /core -> Admin -> Branding).");
        }
    }

    private static Object renamePlaceholders(Object value) {
        if (value instanceof String s) return s.replace("%event_tournament_", "%event_duel_").replace("TOURNAMENT", "DUEL");
        if (value instanceof java.util.List<?> list) {
            java.util.List<Object> out = new java.util.ArrayList<>(list.size());
            for (Object o : list) out.add(renamePlaceholders(o));
            return out;
        }
        return value;
    }

    /**
     * Old configs listed the three games by hand on the lobby sidebar (and titled it "Dead by
     * Daylight"): moved to scoreboard.lobby with a {games} line that only lists games that are on.
     */
    private void migrateConfig() {
        var config = getConfig();
        migrateTournamentToDuel(config);
        migrateServerAddress(config);
        if (config.contains("scoreboard.lobby", true) || !config.contains("deadbydaylight.scoreboard-lobby", true)) return;
        String title = config.getString("deadbydaylight.scoreboard-lobby.title", "&6&lEVENTS");
        if (Text.plain(Text.c(title)).equalsIgnoreCase("Dead by Daylight")) title = "&6&lEVENTS";
        java.util.List<String> lines = new java.util.ArrayList<>();
        boolean placed = false;
        for (String line : config.getStringList("deadbydaylight.scoreboard-lobby.lines")) {
            String plain = Text.plain(Text.c(line)).replace("\u2022", "").trim();
            if (plain.equalsIgnoreCase("Dead by Daylight") || plain.equalsIgnoreCase("Hide and Seek")
                    || plain.equalsIgnoreCase("Duel")) {
                if (!placed) lines.add("{games}");
                placed = true;
                continue;
            }
            lines.add(line);
        }
        if (!placed) lines.add(Math.min(2, lines.size()), "{games}");
        config.set("scoreboard.lobby.title", title);
        config.set("scoreboard.lobby.lines", lines);
        config.set("deadbydaylight.scoreboard-lobby", null);
        saveConfig();
        getLogger().info("Lobby sidebar moved to scoreboard.lobby: it now lists only the games that are on.");
    }

    @Override
    public void onDisable() {
        if (rules != null) {
            rules.stop();
        }
        if (stats != null) {
            stats.stop();
        }
        if (hsManager != null) {
            hsManager.cleanup();
        }
        if (dbdManager != null) {
            dbdManager.cleanup();
        }
        if (duelManager != null) {
            duelManager.cleanup();
        }
        if (scoreboardManager != null) {
            scoreboardManager.cleanup();
        }
        if (display != null) {
            display.unregister();
        }
    }

    public CoreDisplay getDisplay() {
        return display;
    }

    // Getter methods for managers
    public HSManager getHsManager() {
        return hsManager;
    }

    public DBDManager getDbdManager() {
        return dbdManager;
    }

    public DuelManager getDuelManager() {
        return duelManager;
    }

    public boolean isHsEnabled() {
        return hsEnabled;
    }

    public boolean isDbdEnabled() {
        return dbdEnabled;
    }

    public boolean isDuelEnabled() {
        return duelEnabled;
    }

    @Override
    public boolean onCommand(@NonNull CommandSender sender, Command command, @NonNull String label, String @NonNull [] args) {
        if (command.getName().equalsIgnoreCase("event")) {
            return handleEventCommand(sender, args);
        }
        if (command.getName().equalsIgnoreCase("dbd")) {
            if (!sender.hasPermission("event.dbd")) {
                sender.sendMessage(Text.c("&c" + "You don't have permission to use this command!"));
                return true;
            }
            return handleDBDCommand(sender, args);
        }

        if (command.getName().equalsIgnoreCase("duel") || command.getName().equalsIgnoreCase("duels")) {
            if (!sender.hasPermission("event.duel")) {
                sender.sendMessage(Text.c("&c" + "You don't have permission to use this command!"));
                return true;
            }
            return handleDuelCommand(sender, args);
        }

        if (!command.getName().equalsIgnoreCase("hs")) return false;

        if (!sender.hasPermission("event.hs")) {
            sender.sendMessage(Text.c("&c" + "You don't have permission to use this command!"));
            return true;
        }

        if (!hsEnabled) {
            sender.sendMessage(Text.c("&c" + "Hide and seek is disabled in config"));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(Text.c("&e" + "=== Hide and Seek Commands ==="));
            sender.sendMessage(Text.c("&7" + "/hs setspawn - Set spawn location"));
            sender.sendMessage(Text.c("&7" + "/hs setgamestart - Set game start location"));
            sender.sendMessage(Text.c("&7" + "/hs setseekers <count> - Set seeker count"));
            sender.sendMessage(Text.c("&7" + "/hs setseekersize <size> - Set seeker size"));
            sender.sendMessage(Text.c("&7" + "/hs sethidersize <size> - Set hider size"));
            sender.sendMessage(Text.c("&7" + "/hs settimer <minutes> - Set game timer"));
            sender.sendMessage(Text.c("&7" + "/hs sethidetime <seconds> - Set hide time"));
            sender.sendMessage(Text.c("&7" + "/hs setminplayers <count> - Set min players"));
            sender.sendMessage(Text.c("&7" + "/hs hiderjump <level> - Set hider jump boost"));
            sender.sendMessage(Text.c("&7" + "/hs hiderspeed <on/off> <level> - Toggle hider speed"));
            sender.sendMessage(Text.c("&7" + "/hs seekerspeed <on/off> <level> - Toggle seeker speed"));
            sender.sendMessage(Text.c("&7" + "/hs worldborder <start> <end> <time> - Configure border"));
            sender.sendMessage(Text.c("&7" + "/hs test - Test EntitySize"));
            sender.sendMessage(Text.c("&7" + "/hs start - Start game"));
            sender.sendMessage(Text.c("&7" + "/hs stop - Stop game"));
            return true;
        }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "test":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                Player p = (Player) sender;
                sender.sendMessage(Text.c("&e" + "Testing EntitySize plugin..."));
                sender.sendMessage(Text.c("&7" + "Setting your size to 0.5..."));
                boolean success = getServer().dispatchCommand(getServer().getConsoleSender(), "entitysize player " + p.getName() + " 0.5");
                sender.sendMessage(Text.c(success ? "&a" + "Command executed! Check if you're smaller." : "&c" + "Command failed!"));
                sender.sendMessage(Text.c("&7" + "Use '/entitysize player " + p.getName() + " 1.0' to reset"));
                return true;
            case "setspawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                hsManager.setSpawn((Player) sender);
                return true;
            case "setgamestart":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                hsManager.setGameStart((Player) sender);
                return true;
            case "setseekers":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs setseekers <count>"));
                    return true;
                }
                try {
                    hsManager.setSeekerCount(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "setseekersize":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs setseekersize <key>"));
                    return true;
                }
                hsManager.setSeekerSize(sender, args[1]);
                return true;
            case "sethidersize":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs sethidersize <key>"));
                    return true;
                }
                hsManager.setHiderSize(sender, args[1]);
                return true;
            case "settimer":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs settimer <minutes>"));
                    return true;
                }
                try {
                    hsManager.setGameTimer(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "sethidetime":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs sethidetime <seconds>"));
                    return true;
                }
                try {
                    hsManager.setHideTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "setminplayers":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs setminplayers <count>"));
                    return true;
                }
                try {
                    hsManager.setMinPlayers(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "hiderjump":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs hiderjump <level>"));
                    return true;
                }
                try {
                    hsManager.setHiderJumpBoost(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "hiderspeed":
                if (args.length < 3) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs hiderspeed <on/off> <level>"));
                    return true;
                }
                try {
                    boolean enabled = args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true");
                    hsManager.setHiderSpeed(sender, enabled, Integer.parseInt(args[2]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "seekerspeed":
                if (args.length < 3) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs seekerspeed <on/off> <level>"));
                    return true;
                }
                try {
                    boolean enabled = args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true");
                    hsManager.setSeekerSpeed(sender, enabled, Integer.parseInt(args[2]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "worldborder":
                if (args.length < 4) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs worldborder <start> <end> <shrinktime>"));
                    return true;
                }
                try {
                    hsManager.setWorldBorder(sender, Double.parseDouble(args[1]), Double.parseDouble(args[2]), Integer.parseInt(args[3]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid numbers"));
                }
                return true;
            case "start":
                hsManager.start(sender);
                return true;
            case "stop":
                hsManager.stop(sender);
                return true;
            case "eliminate":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /hs eliminate <player>"));
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    sender.sendMessage(Text.c("&c" + "Player not found!"));
                    return true;
                }
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players can use this command"));
                    return true;
                }
                Player seeker = (Player) sender;
                if (hsManager.handleDamage(seeker, target)) {
                    sender.sendMessage(Text.c("&a" + "Successfully eliminated " + target.getName()));
                } else {
                    sender.sendMessage(Text.c("&c" + "Could not eliminate player (check console for details)"));
                }
                return true;
            default:
                sender.sendMessage(Text.c("&c" + "Unknown subcommand"));
                return true;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        e.joinMessage(null);

        getServer().getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) {
                // Check if duel is enabled and no match is running
                if (duelEnabled && duelManager != null && !duelManager.isRunning()) {
                    // Watch the duel: spectator mode at its spawn, or adventure at the spectator spawn
                    if (!spectators.place(p)) {
                        spectate(p);
                        Location duelSpawn = duelManager.getSpawn();
                        if (duelSpawn != null) {
                            p.teleport(duelSpawn);
                        }
                    }
                } else if ((dbdManager == null || !dbdManager.isRunning()) && (hsManager == null || !hsManager.isRunning())) {
                    // Complete reset for players joining when no game is running
                    resetPlayerCompletely(p);
                }
            }
        }, 5L);

        int playerCount = Bukkit.getOnlinePlayers().size();
        String countDisplay = formatPlayerCount(playerCount);

        if (getConfig().getBoolean("join-messages", true)) for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(Text.c(""));
            player.sendMessage(Text.c("&a" + p.getName() + "&7" + " joined the game " + "&b" + countDisplay));
            player.sendMessage(Text.c(""));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5f, 1.0f);
        }

        if (duelEnabled && duelManager != null && duelManager.isRunning()) {
            duelManager.handleLateJoin(p);
        }

        // Handle duel rejoin during countdown
        if (duelEnabled && duelManager != null && duelManager.isInCountdown()) {
            duelManager.handleRejoin(p);
        }

        if (hsEnabled && hsManager != null) {
            if (hsManager.isLobby()) {
                Location spawn = hsManager.getSpawn();
                if (autoTeleport && spawn != null && !hsManager.isSpectator(p.getUniqueId())) {
                    p.teleport(spawn);
                }
                // Check if we can auto-start
                hsManager.checkAutoStart();
            } else {
                hsManager.handleLateJoin(p);
            }
        }

        if (dbdEnabled && dbdManager != null) {
            if (dbdManager.isLobby()) {
                dbdManager.handlePlayerJoin(p);
                Location spawn = dbdManager.getSpawn();
                if (autoTeleport && spawn != null && !dbdManager.isSpectator(p.getUniqueId())) {
                    p.teleport(spawn);
                }
            } else {
                dbdManager.handleLateJoin(p);
            }
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();

        // Handle HS spectator compass click
        if (hsEnabled && hsManager != null && hsManager.isSpectator(p.getUniqueId())) {
            if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) &&
                p.getInventory().getItemInMainHand().getType() == org.bukkit.Material.COMPASS) {
                hsManager.handleCompassClick(p);
                e.setCancelled(true);
                return;
            }
            e.setCancelled(true);
            return;
        }

        // Allow HS players (hiders/seekers) to interact with doors and trapdoors
        if (hsEnabled && hsManager != null && hsManager.isRunning()) {
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
                org.bukkit.Material material = e.getClickedBlock().getType();
                String name = material.name();
                // Allow interaction with doors and trapdoors
                if (name.contains("DOOR") || name.contains("TRAPDOOR")) {
                    hsManager.rememberDoor(e.getClickedBlock()); // put back after the round
                    // Don't cancel the event - allow the interaction
                    return;
                }
            }
        }

        // Handle DBD spectator compass click
        if (dbdEnabled && dbdManager != null && dbdManager.isSpectator(p.getUniqueId())) {
            if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) &&
                p.getInventory().getItemInMainHand().getType() == org.bukkit.Material.COMPASS) {
                dbdManager.handleCompassClick(p);
                e.setCancelled(true);
                return;
            }
            e.setCancelled(true);
            return;
        }

        if (dbdEnabled && dbdManager != null) {
            if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) {
                dbdManager.handleMedkitUse(e.getPlayer());
            }

            if (e.getAction() == Action.RIGHT_CLICK_BLOCK || e.getAction() == Action.LEFT_CLICK_BLOCK) {
                if (e.getClickedBlock() != null) {
                    dbdManager.handleBlockInteraction(e.getPlayer(), e.getClickedBlock().getLocation());
                }
            }
        }

        // Prevent interaction with flower pots and similar containers unless player has permission AND is in creative
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            org.bukkit.Material material = e.getClickedBlock().getType();
            String name = material.name();

            // List of protected interactive blocks
            if (name.contains("FLOWER_POT") ||
                name.contains("ITEM_FRAME") ||
                name.contains("GLOW_ITEM_FRAME") ||
                name.contains("ARMOR_STAND") ||
                name.equals("LECTERN") ||
                name.equals("COMPOSTER") ||
                name.equals("CAULDRON") ||
                name.contains("CANDLE") ||
                name.equals("CAKE")) {

                // Only allow if player has permission AND is in creative mode
                if (!p.hasPermission("event.build") || !p.getGameMode().equals(GameMode.CREATIVE)) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onPlayerSneak(PlayerToggleSneakEvent e) {
        if (dbdEnabled && dbdManager != null) {
            if (e.isSneaking()) {
                dbdManager.handleShift(e.getPlayer());
            } else {
                dbdManager.handleShiftRelease(e.getPlayer());
            }
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void onEntityDamage(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;

        Player p = (Player) e.getEntity();

        // Watchers at the adventure spectator spawn can't be hurt
        if (spectators != null && spectators.isWatching(p)) {
            e.setCancelled(true);
        }

        // Protect HS spectators from all damage
        if (hsEnabled && hsManager != null && hsManager.isSpectator(p.getUniqueId())) {
            e.setCancelled(true);
        }

        // Protect DBD spectators from all damage
        if (dbdEnabled && dbdManager != null && dbdManager.isSpectator(p.getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPlayerDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player && e.getEntity() instanceof Player)) {
            return;
        }

        Player damager = (Player) e.getDamager();
        Player victim = (Player) e.getEntity();

        // Prevent HS spectators from damaging
        if (hsEnabled && hsManager != null && hsManager.isSpectator(damager.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Prevent HS spectators from taking damage
        if (hsEnabled && hsManager != null && hsManager.isSpectator(victim.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Prevent Duel spectators from damaging or taking damage
        if (duelEnabled && duelManager != null) {
            if (duelManager.isSpectator(damager.getUniqueId()) || duelManager.isSpectator(victim.getUniqueId())) {
                e.setCancelled(true);
                return;
            }

            // Handle duel PvP - check if damage will kill player
            if (duelManager.isRunning() && duelManager.isInMatch(damager.getUniqueId()) && duelManager.isInMatch(victim.getUniqueId())) {
                double damage = e.getFinalDamage();
                double health = victim.getHealth();

                // Check if this damage will kill the player
                if (health - damage <= 0) {
                    e.setCancelled(true); // Cancel the actual damage/death

                    // Spawn blood particles at victim's location
                    Location deathLoc = victim.getLocation().add(0, 1, 0);
                    victim.getWorld().spawnParticle(
                        org.bukkit.Particle.BLOCK,
                        deathLoc,
                        50,
                        0.3, 0.3, 0.3, 0.1,
                        org.bukkit.Material.REDSTONE_BLOCK.createBlockData()
                    );

                    victim.getWorld().spawnParticle(
                        org.bukkit.Particle.DUST,
                        deathLoc,
                        30,
                        0.5, 0.5, 0.5,
                        new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(139, 0, 0), 1.5f)
                    );

                    // Play death sounds
                    victim.getWorld().playSound(deathLoc, Sound.ENTITY_PLAYER_HURT, 1.0f, 0.8f);
                    victim.getWorld().playSound(deathLoc, Sound.BLOCK_HONEY_BLOCK_BREAK, 1.0f, 0.5f);

                    // Handle death and set to spectator mode instantly (smooth transition)
                    duelManager.recordKill(damager);
                    duelManager.handleDeath(victim);
                    victim.setHealth(20); // Reset health to prevent weirdness
                    if (!spectators.place(victim)) spectate(victim);
                }
                // Allow damage if it won't kill
                return;
            }
        }

        // Track if damage was handled by any game
        boolean damageHandled = false;

        // Handle DBD damage
        if (dbdEnabled && dbdManager != null) {
            if (dbdManager.handleDamage(damager, victim)) {
                damageHandled = true;
            }
        }

        // Handle HS damage (seeker attacking hider)
        if (hsEnabled && hsManager != null) {
            if (hsManager.handleDamage(damager, victim)) {
                damageHandled = true;
            }
        }

        // If damage was handled by a game manager, cancel the event
        // If not handled, also cancel (no random PvP outside games)
        e.setCancelled(true);
    }


    @EventHandler(priority = EventPriority.LOWEST)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        if (event.getRemover() instanceof Player p && p.hasPermission("event.build") && p.getGameMode().equals(GameMode.CREATIVE)) return;

        event.setCancelled(true);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        Player player = e.getEntity();

        // Duel deaths are handled in damage event for smooth transition
        // Just prevent drops in case player dies from other causes (fall damage, etc)
        if (duelEnabled && duelManager != null && duelManager.isInMatch(player.getUniqueId())) {
            e.setKeepInventory(true);
            e.getDrops().clear();
            e.setKeepLevel(true);
            e.setDroppedExp(0);

            // Handle non-PvP death (fall, void, etc)
            if (!duelManager.isSpectator(player.getUniqueId())) {
                Location deathLoc = player.getLocation().add(0, 1, 0);
                player.getWorld().spawnParticle(
                    org.bukkit.Particle.BLOCK,
                    deathLoc,
                    50,
                    0.3, 0.3, 0.3, 0.1,
                    org.bukkit.Material.REDSTONE_BLOCK.createBlockData()
                );

                player.getWorld().spawnParticle(
                    org.bukkit.Particle.DUST,
                    deathLoc,
                    30,
                    0.5, 0.5, 0.5,
                    new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(139, 0, 0), 1.5f)
                );

                player.getWorld().playSound(deathLoc, Sound.ENTITY_PLAYER_HURT, 1.0f, 0.8f);
                player.getWorld().playSound(deathLoc, Sound.BLOCK_HONEY_BLOCK_BREAK, 1.0f, 0.5f);

                duelManager.handleDeath(player);

                org.bukkit.Bukkit.getScheduler().runTaskLater(this, () -> {
                    if (player.isOnline()) {
                        player.spigot().respawn();
                        if (!spectators.place(player)) spectate(player);
                    }
                }, 1L);
            }
        }

        if (dbdEnabled && dbdManager != null) {
            dbdManager.handleDeath(player);
        }

        if (hsEnabled && hsManager != null) {
            hsManager.handleDeath(player);
        }
    }

    @EventHandler
    public void onPlayerRespawn(org.bukkit.event.player.PlayerRespawnEvent e) {
        Player p = e.getPlayer();

        // Adventure spectators: every game's watchers respawn at the spectator spawn
        boolean watcher = (duelManager != null && duelManager.isSpectator(p.getUniqueId()))
                || (hsManager != null && hsManager.isSpectator(p.getUniqueId()))
                || (dbdManager != null && dbdManager.isSpectator(p.getUniqueId()));
        if (watcher && spectators.adventure()) {
            e.setRespawnLocation(spectators.spot(p));
            org.bukkit.Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) spectators.place(p);
            }, 1L);
            return;
        }

        // Handle Duel respawn - respawn them in spectator mode where they died
        if (duelEnabled && duelManager != null && duelManager.isSpectator(p.getUniqueId())) {
            org.bukkit.Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) {
                    spectate(p);
                }
            }, 1L);
        }

        // Handle HS respawn
        if (hsEnabled && hsManager != null && hsManager.isSpectator(p.getUniqueId())) {
            Location gameStart = hsManager.getGameStart();
            if (gameStart != null) {
                e.setRespawnLocation(gameStart);
            }
        }

        // Handle DBD respawn
        if (dbdEnabled && dbdManager != null && dbdManager.isSpectator(p.getUniqueId())) {
            Location gameStart = dbdManager.getGameStart();
            if (gameStart != null) {
                e.setRespawnLocation(gameStart);
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (display != null) display.forget(p.getUniqueId());
        if (spectators != null) spectators.forget(p.getUniqueId());
        e.quitMessage(null);

        int playerCount = Bukkit.getOnlinePlayers().size() - 1;
        String countDisplay = formatPlayerCount(playerCount);

        if (getConfig().getBoolean("join-messages", true)) for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.equals(p)) {
                player.sendMessage(Text.c(""));
                player.sendMessage(Text.c("&c" + p.getName() + "&7" + " left the game " + "&b" + countDisplay));
                player.sendMessage(Text.c(""));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.8f);
            }
        }

        if (duelEnabled && duelManager != null) {
            duelManager.handleQuit(p);
        }

        if (dbdEnabled && dbdManager != null) {
            dbdManager.handleQuit(p.getUniqueId());
        }

        if (hsEnabled && hsManager != null && hsManager.isLobby()) {
            // Check if auto-start should be cancelled
            hsManager.checkAutoStart();
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent e) {
        Location from = e.getFrom();
        Location to = e.getTo();

        // Early exit if no actual movement (only rotation)
        if (to == null || (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ())) {
            return;
        }

        Player player = e.getPlayer();

        // Prevent duel players from moving during countdown
        if (duelEnabled && duelManager != null && duelManager.isInCountdown()) {
            if (duelManager.isPlayerInMatch(player.getUniqueId())) {
                e.setCancelled(true);
                return;
            }
        }

        if (dbdEnabled && dbdManager != null) {
            if (dbdManager.isPlayerDowned(player.getUniqueId())) {
                e.setCancelled(true);
                if (player.getPose() != org.bukkit.entity.Pose.SWIMMING) {
                    player.setPose(org.bukkit.entity.Pose.SWIMMING, true);
                }
                return;
            }

            if (from.distanceSquared(to) > 0.01) {
                dbdManager.handleMedkitPickup(player);
            }
        }

        if (hsEnabled && hsManager != null) {
            hsManager.handleMove(player, from, to);
        }
    }

    @EventHandler
    public void onPlayerDropItem(PlayerDropItemEvent e) {
        Player p = e.getPlayer();

        // Prevent HS spectators from dropping compass
        if (hsEnabled && hsManager != null && hsManager.isSpectator(p.getUniqueId())) {
            if (e.getItemDrop().getItemStack().getType() == org.bukkit.Material.COMPASS) {
                e.setCancelled(true);
                return;
            }
        }

        // Prevent DBD spectators from dropping compass
        if (dbdEnabled && dbdManager != null && dbdManager.isSpectator(p.getUniqueId())) {
            if (e.getItemDrop().getItemStack().getType() == org.bukkit.Material.COMPASS) {
                e.setCancelled(true);
                return;
            }
        }

        if (dbdEnabled && dbdManager != null) {
            if (dbdManager.isKiller(e.getPlayer().getUniqueId()) &&
                e.getItemDrop().getItemStack().getType() == org.bukkit.Material.IRON_SWORD) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onPlayerInteractEntity(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        Player clicker = e.getPlayer();

        if (dbdEnabled && dbdManager != null) {
            if (e.getRightClicked() instanceof Player) {
                Player clicked = (Player) e.getRightClicked();
                dbdManager.handlePlayerRightClick(clicker, clicked);
            }
        }

        if (hsEnabled && hsManager != null) {
            if (e.getRightClicked() instanceof Player) {
                Player clicked = (Player) e.getRightClicked();
                // Handle as if it's a hit/tag
                if (hsManager.handleDamage(clicker, clicked)) {
                    e.setCancelled(true);
                }
            }
        }
    }

    @EventHandler
    public void onPlayerInteractAtEntity(org.bukkit.event.player.PlayerInteractAtEntityEvent e) {
        if (hsEnabled && hsManager != null) {
            Player clicker = e.getPlayer();
            if (e.getRightClicked() instanceof Player) {
                Player clicked = (Player) e.getRightClicked();
                // Handle as if it's a hit/tag
                if (hsManager.handleDamage(clicker, clicked)) {
                    e.setCancelled(true);
                }
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        // Handle HS spectator teleport menu
        if (hsEnabled && hsManager != null && hsManager.isSpectator(p.getUniqueId())) {
            if (Text.plain(e.getView().title()).equals("Teleport to Player")) {
                e.setCancelled(true);

                // Prevent ALL types of inventory manipulation
                e.setResult(org.bukkit.event.Event.Result.DENY);

                if (e.getCurrentItem() == null || !e.getCurrentItem().hasItemMeta()) {
                    return;
                }

                String displayName = Text.plain(e.getCurrentItem().getItemMeta().displayName());
                // Extract player name from display name (format: "Role: PlayerName")
                String[] parts = displayName.split(": ");
                if (parts.length == 2) {
                    String targetName = parts[1].trim();
                    Player target = Bukkit.getPlayer(targetName);
                    if (target != null && target.isOnline()) {
                        p.teleport(target.getLocation());
                        p.sendMessage(Text.c("&a" + "Teleported to " + "&e" + target.getName()));
                        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                        p.closeInventory();
                    } else {
                        p.sendMessage(Text.c("&c" + "Player not found!"));
                    }
                }
                return;
            }
        }

        // Handle DBD spectator teleport menu
        if (dbdEnabled && dbdManager != null && dbdManager.isSpectator(p.getUniqueId())) {
            if (Text.plain(e.getView().title()).equals("Teleport to Player")) {
                e.setCancelled(true);

                if (e.getCurrentItem() == null || !e.getCurrentItem().hasItemMeta()) {
                    return;
                }

                String displayName = Text.plain(e.getCurrentItem().getItemMeta().displayName());
                // Extract player name from display name (format: "Role: PlayerName")
                String[] parts = displayName.split(": ");
                if (parts.length == 2) {
                    String targetName = parts[1].trim();
                    Player target = Bukkit.getPlayer(targetName);
                    if (target != null && target.isOnline()) {
                        p.teleport(target.getLocation());
                        p.sendMessage(Text.c("&a" + "Teleported to " + "&e" + target.getName()));
                        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                        p.closeInventory();
                    } else {
                        p.sendMessage(Text.c("&c" + "Player not found!"));
                    }
                }
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        // Prevent HS spectators from dragging items in teleport menu
        if (hsEnabled && hsManager != null && hsManager.isSpectator(p.getUniqueId())) {
            if (Text.plain(e.getView().title()).equals("Teleport to Player")) {
                e.setCancelled(true);
                e.setResult(org.bukkit.event.Event.Result.DENY);
                return;
            }
        }

        // Prevent DBD spectators from dragging items in teleport menu
        if (dbdEnabled && dbdManager != null && dbdManager.isSpectator(p.getUniqueId())) {
            if (Text.plain(e.getView().title()).equals("Teleport to Player")) {
                e.setCancelled(true);
                e.setResult(org.bukkit.event.Event.Result.DENY);
                return;
            }
        }
    }


    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();

        // Prevent HS spectators from breaking blocks
        if (hsEnabled && hsManager != null && hsManager.isSpectator(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Prevent DBD spectators from breaking blocks
        if (dbdEnabled && dbdManager != null && dbdManager.isSpectator(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Only allow breaking blocks if player has permission AND is in creative mode
        if (!p.hasPermission("event.build") || !p.getGameMode().equals(GameMode.CREATIVE)) {
            e.setCancelled(true);
            return;
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();

        // Prevent HS spectators from placing blocks
        if (hsEnabled && hsManager != null && hsManager.isSpectator(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Prevent DBD spectators from placing blocks
        if (dbdEnabled && dbdManager != null && dbdManager.isSpectator(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Only allow placing blocks if player has permission AND is in creative mode
        if (!p.hasPermission("event.build") || !p.getGameMode().equals(GameMode.CREATIVE)) {
            e.setCancelled(true);
            return;
        }
    }


    private boolean handleDBDCommand(CommandSender sender, String[] args) {
        if (!dbdEnabled) {
            sender.sendMessage(Text.c("&c" + "Dead by Daylight is disabled in config"));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(Text.c("&e" + "=== Dead by Daylight Commands ==="));
            sender.sendMessage(Text.c("&7" + "/dbd setspawn - Set spawn location"));
            sender.sendMessage(Text.c("&7" + "/dbd setgamestart - Set game start location"));
            sender.sendMessage(Text.c("&7" + "/dbd setexitportalpos1 - Set exit portal position 1"));
            sender.sendMessage(Text.c("&7" + "/dbd setexitportalpos2 - Set exit portal position 2"));
            sender.sendMessage(Text.c("&7" + "/dbd setarenacorner1 - Set arena corner 1 for medkit spawning"));
            sender.sendMessage(Text.c("&7" + "/dbd setarenacorner2 - Set arena corner 2 for medkit spawning"));
            sender.sendMessage(Text.c("&7" + "/dbd setdowntime <seconds> - Set down time"));
            sender.sendMessage(Text.c("&7" + "/dbd setrevivetime <seconds> - Set revive time"));
            sender.sendMessage(Text.c("&7" + "/dbd settimer <minutes> - Set game timer"));
            sender.sendMessage(Text.c("&7" + "/dbd setminplayers <count> - Set min players"));
            sender.sendMessage(Text.c("&7" + "/dbd setkillerfreezetime <seconds> - Set killer freeze time"));
            sender.sendMessage(Text.c("&7" + "/dbd setsurvivorhealth <hits> - Set survivor max health"));
            sender.sendMessage(Text.c("&7" + "/dbd sethitcooldown <milliseconds> - Set killer hit cooldown"));
            sender.sendMessage(Text.c("&7" + "/dbd setgentime <seconds> - Set generator repair time"));
            sender.sendMessage(Text.c("&7" + "/dbd setgensrequired <count> - Set generators needed"));
            sender.sendMessage(Text.c("&7" + "/dbd addgen - Add generator at your location"));
            sender.sendMessage(Text.c("&7" + "/dbd removegen - Remove generator at your location"));
            sender.sendMessage(Text.c("&7" + "/dbd cleargens - Clear all generators"));
            sender.sendMessage(Text.c("&7" + "/dbd start - Start game"));
            sender.sendMessage(Text.c("&7" + "/dbd stop - Stop game"));
            return true;
        }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "setspawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                dbdManager.setSpawn((Player) sender);
                return true;
            case "setgamestart":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                dbdManager.setGameStart((Player) sender);
                return true;
            case "setexitportalpos1":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                dbdManager.setExitPortalPos1((Player) sender);
                return true;
            case "setexitportalpos2":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                dbdManager.setExitPortalPos2((Player) sender);
                return true;
            case "setarenacorner1":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                dbdManager.setArenaCorner1((Player) sender);
                return true;
            case "setarenacorner2":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                dbdManager.setArenaCorner2((Player) sender);
                return true;
            case "setdowntime":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd setdowntime <seconds>"));
                    return true;
                }
                try {
                    dbdManager.setDownTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "setrevivetime":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd setrevivetime <seconds>"));
                    return true;
                }
                try {
                    dbdManager.setReviveTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "settimer":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd settimer <minutes>"));
                    return true;
                }
                try {
                    dbdManager.setGameTimer(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "setgentime":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd setgentime <seconds>"));
                    return true;
                }
                try {
                    dbdManager.setGenRepairTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "setgensrequired":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd setgensrequired <count>"));
                    return true;
                }
                try {
                    dbdManager.setGensRequired(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "setminplayers":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd setminplayers <count>"));
                    return true;
                }
                try {
                    dbdManager.setMinPlayers(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "setkillerfreezetime":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd setkillerfreezetime <seconds>"));
                    return true;
                }
                try {
                    dbdManager.setKillerFreezeTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "setsurvivorhealth":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd setsurvivorhealth <hits>"));
                    return true;
                }
                try {
                    dbdManager.setSurvivorMaxHealth(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "sethitcooldown":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /dbd sethitcooldown <milliseconds>"));
                    return true;
                }
                try {
                    dbdManager.setHitCooldown(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;
            case "addgen":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                dbdManager.addGenerator((Player) sender);
                return true;
            case "removegen":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                dbdManager.removeGenerator((Player) sender);
                return true;
            case "cleargens":
                dbdManager.clearGenerators(sender);
                return true;
            case "start":
                dbdManager.start(sender);
                return true;
            case "stop":
                dbdManager.stop(sender);
                return true;
            default:
                sender.sendMessage(Text.c("&c" + "Unknown subcommand"));
                return true;
        }
    }

    @Override
    public java.util.List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        java.util.List<String> completions = new java.util.ArrayList<>();

        if (command.getName().equalsIgnoreCase("event")) {
            if (args.length == 1) {
                for (String sub : sender.hasPermission("event.admin")
                        ? java.util.List.of("stats", "top", "on", "off", "reload") : java.util.List.of("stats", "top")) {
                    if (sub.startsWith(args[0].toLowerCase(java.util.Locale.ROOT))) completions.add(sub);
                }
            } else if (args.length == 2 && (args[0].equalsIgnoreCase("on") || args[0].equalsIgnoreCase("off"))) {
                for (String g : java.util.List.of("dbd", "hs", "duel")) if (g.startsWith(args[1].toLowerCase(java.util.Locale.ROOT))) completions.add(g);
            } else if (args.length == 2 && args[0].equalsIgnoreCase("stats")) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase(java.util.Locale.ROOT).startsWith(args[1].toLowerCase(java.util.Locale.ROOT))) {
                        completions.add(p.getName());
                    }
                }
            }
        } else if (command.getName().equalsIgnoreCase("hs")) {
            if (args.length == 1) {
                java.util.List<String> subcommands = java.util.Arrays.asList(
                    "setspawn", "setgamestart", "setseekers", "setseekersize", "sethidersize",
                    "settimer", "sethidetime", "setminplayers", "hiderjump", "hiderspeed",
                    "seekerspeed", "worldborder", "test", "start", "stop"
                );
                String input = args[0].toLowerCase();
                for (String sub : subcommands) {
                    if (sub.toLowerCase().startsWith(input)) {
                        completions.add(sub);
                    }
                }
            } else if (args.length == 2) {
                if (args[0].equalsIgnoreCase("hiderspeed") || args[0].equalsIgnoreCase("seekerspeed")) {
                    completions.add("on");
                    completions.add("off");
                }
            }
        } else if (command.getName().equalsIgnoreCase("dbd")) {
            if (args.length == 1) {
                java.util.List<String> subcommands = java.util.Arrays.asList(
                    "setspawn", "setgamestart", "setexitportalpos1", "setexitportalpos2",
                    "setarenacorner1", "setarenacorner2",
                    "setdowntime", "setrevivetime", "settimer", "setminplayers", "setkillerfreezetime",
                    "setsurvivorhealth", "sethitcooldown", "setgentime", "setgensrequired", "addgen", "removegen", "cleargens", "start", "stop"
                );
                String input = args[0].toLowerCase();
                for (String sub : subcommands) {
                    if (sub.toLowerCase().startsWith(input)) {
                        completions.add(sub);
                    }
                }
            }
        } else if (command.getName().equalsIgnoreCase("duel")) {
            if (args.length == 1) {
                java.util.List<String> subcommands = java.util.Arrays.asList(
                    "setspawn", "setredspawn", "setbluespawn",
                    "setteamsize", "setduration", "setcountdown",
                    "setkit", "clearkit", "showkit", "setteams", "start", "stop"
                );
                String input = args[0].toLowerCase();
                for (String sub : subcommands) {
                    if (sub.toLowerCase().startsWith(input)) {
                        completions.add(sub);
                    }
                }
            } else if (args.length >= 2 && args[0].equalsIgnoreCase("setteams")) {
                // Add online player names for setteams command
                String input = args[args.length - 1].toLowerCase();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase().startsWith(input)) {
                        completions.add(p.getName());
                    }
                }
            }
        }

        return completions;
    }

    private boolean handleEventCommand(CommandSender sender, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(java.util.Locale.ROOT);
        switch (sub) {
            case "stats", "top", "leaderboard" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.c("&cOnly players"));
                    return true;
                }
                if (stats == null) {
                    p.sendMessage(Text.c("&cStats are turned off."));
                    return true;
                }
                if (!sub.equals("stats")) {
                    statsMenu.openTop(p);
                    return true;
                }
                if (args.length > 1) {
                    org.bukkit.OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[1]);
                    if (target == null) {
                        p.sendMessage(Text.c("&cNo player called " + args[1] + " has played here."));
                        return true;
                    }
                    statsMenu.open(p, target.getUniqueId(), target.getName() == null ? args[1] : target.getName());
                } else {
                    statsMenu.open(p, p.getUniqueId(), p.getName());
                }
                return true;
            }
            case "on", "off", "enable", "disable" -> {
                if (!sender.hasPermission("event.admin")) {
                    sender.sendMessage(Text.c("&cYou don't have permission to use this command!"));
                    return true;
                }
                Game game = args.length < 2 ? null : switch (args[1].toLowerCase(java.util.Locale.ROOT)) {
                    case "dbd", "deadbydaylight" -> Game.DBD;
                    case "hs", "hideandseek" -> Game.HS;
                    case "duel", "duels" -> Game.DUEL;
                    default -> null;
                };
                if (game == null) {
                    sender.sendMessage(Text.c("&cUsage: /event " + sub + " <dbd|hs|duel>"));
                    return true;
                }
                boolean on = sub.equals("on") || sub.equals("enable");
                setGameEnabled(game, on);
                sender.sendMessage(Text.c(game.color + game.display + " &7is now " + (on ? "&aon" : "&coff") + "&7."));
                return true;
            }
            case "reload" -> {
                if (!sender.hasPermission("event.admin")) {
                    sender.sendMessage(Text.c("&cYou don't have permission to use this command!"));
                    return true;
                }
                reloadAll();
                sender.sendMessage(Text.c("&aEvent config reloaded."));
                return true;
            }
            default -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.c("&e/event on|off <dbd|hs|duel> &7- turn a game on or off"));
                    sender.sendMessage(Text.c("&e/event reload &7- reload config.yml"));
                    return true;
                }
                if (p.hasPermission("event.admin")) menu.open(p);
                else if (stats != null) statsMenu.open(p, p.getUniqueId(), p.getName());
                else p.sendMessage(Text.c("&cYou don't have permission to use this command!"));
                return true;
            }
        }
    }

    // Helper method to format player count display
    private String formatPlayerCount(int count) {
        if (dbdEnabled && dbdManager != null) {
            int minPlayers = getConfig().getInt("deadbydaylight.min-players", 2);
            return "(" + count + "/" + minPlayers + ")";
        }
        return "(" + count + ")";
    }

    private void resetPlayerCompletely(Player p) {
        // Reset size using EntitySize plugin or Bukkit attributes
        try {
            // Try EntitySize plugin first
            boolean success = getServer().getPluginManager().isPluginEnabled("EntitySize")
                    && getServer().dispatchCommand(getServer().getConsoleSender(), "entitysize player " + p.getName() + " 1.0");
            if (!success) {
                // Fallback to Bukkit attributes
                org.bukkit.attribute.AttributeInstance attr = p.getAttribute(org.bukkit.attribute.Attribute.SCALE);
                if (attr != null) {
                    attr.setBaseValue(1.0);
                }
            }
        } catch (Exception ex) {
            getLogger().warning("Could not reset size for " + p.getName() + ": " + ex.getMessage());
        }

        // Remove ALL potion effects
        p.clearActivePotionEffects();

        // Reset game mode
        p.setGameMode(org.bukkit.GameMode.SURVIVAL);

        // Reset flight
        p.setAllowFlight(false);
        p.setFlying(false);

        // Reset health and food
        p.setHealth(20.0);
        p.setFoodLevel(20);
        p.setSaturation(20.0f);

        // Clear inventory
        p.getInventory().clear();

        // Reset player time (remove custom time)
        p.resetPlayerTime();

        // Reset nametag visibility (core draws the nametags)
        display.show(p);

        // Reset swimming pose
        if (p.getPose() == org.bukkit.entity.Pose.SWIMMING) {
            p.setPose(org.bukkit.entity.Pose.STANDING, false);
        }
    }

    private boolean handleDuelCommand(CommandSender sender, String[] args) {
        if (!duelEnabled) {
            sender.sendMessage(Text.c("&c" + "Duel is disabled in config"));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(Text.c(("&e&l=== Duel Commands ===")));
            sender.sendMessage(Text.c(("&6/duel setspawn &7- &fSet the lobby spawn point")));
            sender.sendMessage(Text.c(("&6/duel setredspawn &7- &fSet red team spawn location")));
            sender.sendMessage(Text.c(("&6/duel setbluespawn &7- &fSet blue team spawn location")));
            sender.sendMessage(Text.c(("&6/duel setteamsize <size> &7- &fSet max team size (1-10)")));
            sender.sendMessage(Text.c(("&6/duel setduration <minutes> &7- &fSet match time limit in minutes")));
            sender.sendMessage(Text.c(("&6/duel setcountdown <seconds> &7- &fSet pre-match countdown")));
            sender.sendMessage(Text.c(("&6/duel setkit &7- &fSet your current inventory as the kit")));
            sender.sendMessage(Text.c(("&6/duel clearkit &7- &fClear the current kit")));
            sender.sendMessage(Text.c(("&6/duel showkit &7- &fDisplay the current kit")));
            sender.sendMessage(Text.c(("&6/duel setteams <p1> <p2> ... &7- &fAssign players (1st half blue, 2nd half red)")));
            sender.sendMessage(Text.c(("&6/duel start &7- &fStart the duel match")));
            sender.sendMessage(Text.c(("&6/duel stop &7- &fStop the current match")));
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "setspawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                duelManager.setSpawn((Player) sender);
                return true;

            case "setredspawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                duelManager.setRedSpawn((Player) sender);
                return true;

            case "setbluespawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                duelManager.setBlueSpawn((Player) sender);
                return true;

            case "setteamsize":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /duel setteamsize <size>"));
                    return true;
                }
                try {
                    duelManager.setTeamSize(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;

            case "setduration":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /duel setduration <minutes>"));
                    return true;
                }
                try {
                    duelManager.setMatchDuration(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;

            case "setcountdown":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /duel setcountdown <seconds>"));
                    return true;
                }
                try {
                    duelManager.setCountdown(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;

            case "setkit":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                duelManager.setKit((Player) sender);
                return true;

            case "clearkit":
                duelManager.clearKit(sender);
                return true;

            case "showkit":
                duelManager.showKit(sender);
                return true;

            case "setteams":
                if (args.length < 3) {
                    sender.sendMessage(Text.c("&c" + "Usage: /duel setteams <player1> <player2> <player3> <player4>"));
                    sender.sendMessage(Text.c("&7" + "First half goes to Blue Team, second half goes to Red Team"));
                    return true;
                }
                // Pass all args except the first one (setteams) to the manager
                String[] teamArgs = new String[args.length - 1];
                System.arraycopy(args, 1, teamArgs, 0, args.length - 1);
                duelManager.setTeams(sender, teamArgs);
                return true;

            case "start":
                duelManager.start(sender);
                return true;

            case "stop":
                duelManager.stop(sender);
                return true;

            default:
                sender.sendMessage(Text.c("&c" + "Unknown subcommand. Use /duel for help"));
                return true;
        }
    }
}
