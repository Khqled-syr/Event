package me.khqled.event;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class DuelManager {
    private final Event plugin;
    private File duelConfigFile;
    private FileConfiguration duelConfig;
    private Location spawn;
    private Location redTeamSpawn;
    private Location blueTeamSpawn;
    private Location spectatorSpawn;
    // Concurrent: core reads them off the main thread when it draws names
    private final Set<UUID> redTeam = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<UUID> blueTeam = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<UUID> redTeamBackup = new HashSet<>();  // Backup to restore after match
    private final Set<UUID> blueTeamBackup = new HashSet<>(); // Backup to restore after match
    private final Set<UUID> spectators = new HashSet<>();
    private final Map<UUID, Integer> playerHealth = new HashMap<>();
    private GameState state = GameState.LOBBY;
    private BukkitTask gameTask;
    private BukkitTask countdownTask;
    /** The end-of-match celebration, before everyone goes back to the lobby. */
    private BukkitTask celebrationTask;
    private int teamSize = 1;
    private int countdownTime = 5;
    private int currentCountdown = 0; // Track current countdown value for pausing
    private boolean countdownPaused = false;
    private long matchStartTime;
    /** Kills of each fighter in the match being played (for the match history). */
    private final Map<UUID, Integer> matchKills = new HashMap<>();
    private int matchDuration = 300; // 5 minutes default
    private String winnerTeam = "";
    private String loserTeam = "";
    private final List<ItemStack> kit = new ArrayList<>();

    enum GameState {
        LOBBY, COUNTDOWN, RUNNING, ENDED
    }

    public DuelManager(Event plugin) {
        this.plugin = plugin;
        loadDuelConfig();
        loadConfig();
        setupScoreboardTeams();
        loadTeams();
    }

    private void loadDuelConfig() {
        duelConfigFile = new File(plugin.getDataFolder(), "duel.yml");
        if (!duelConfigFile.exists()) {
            try {
                duelConfigFile.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        duelConfig = YamlConfiguration.loadConfiguration(duelConfigFile);
    }

    private void saveDuelConfig() {
        try {
            duelConfig.save(duelConfigFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void loadConfig() {
        spawn = getLocationFromConfig("spawn");
        redTeamSpawn = getLocationFromConfig("red-spawn");
        blueTeamSpawn = getLocationFromConfig("blue-spawn");
        spectatorSpawn = getLocationFromConfig("spectator-spawn");
        teamSize = duelConfig.getInt("team-size", 1);
        countdownTime = duelConfig.getInt("countdown", 5);
        matchDuration = duelConfig.getInt("match-duration", 300);

        // Load kit from config
        if (duelConfig.contains("kit")) {
            kit.clear();
            List<?> kitList = duelConfig.getList("kit");
            if (kitList != null) {
                for (Object obj : kitList) {
                    if (obj instanceof ItemStack) {
                        kit.add((ItemStack) obj);
                    }
                }
            }
        }
    }

    private Location getLocationFromConfig(String path) {
        if (!duelConfig.contains(path)) return null;
        String worldName = duelConfig.getString(path + ".world");
        if (worldName == null) return null;
        World world = Bukkit.getWorld(worldName);
        if (world == null) return null;
        double x = duelConfig.getDouble(path + ".x");
        double y = duelConfig.getDouble(path + ".y");
        double z = duelConfig.getDouble(path + ".z");
        float yaw = (float) duelConfig.getDouble(path + ".yaw");
        float pitch = (float) duelConfig.getDouble(path + ".pitch");
        return new Location(world, x, y, z, yaw, pitch);
    }

    private void saveLocation(String path, Location loc) {
        duelConfig.set(path + ".world", loc.getWorld().getName());
        duelConfig.set(path + ".x", loc.getX());
        duelConfig.set(path + ".y", loc.getY());
        duelConfig.set(path + ".z", loc.getZ());
        duelConfig.set(path + ".yaw", loc.getYaw());
        duelConfig.set(path + ".pitch", loc.getPitch());
        saveDuelConfig();
    }

    private void loadTeams() {
        // Load red team
        if (duelConfig.contains("red-team")) {
            List<String> redTeamList = duelConfig.getStringList("red-team");
            for (String uuidStr : redTeamList) {
                try {
                    UUID uuid = UUID.fromString(uuidStr);
                    redTeam.add(uuid);
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) {
                        plugin.getDisplay().refreshName(p);
                    }
                } catch (IllegalArgumentException ignored) {}
            }
        }

        // Load blue team
        if (duelConfig.contains("blue-team")) {
            List<String> blueTeamList = duelConfig.getStringList("blue-team");
            for (String uuidStr : blueTeamList) {
                try {
                    UUID uuid = UUID.fromString(uuidStr);
                    blueTeam.add(uuid);
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) {
                        plugin.getDisplay().refreshName(p);
                    }
                } catch (IllegalArgumentException ignored) {}
            }
        }
    }

    private void saveTeams() {
        // Save red team
        List<String> redTeamList = new ArrayList<>();
        for (UUID uuid : redTeam) {
            redTeamList.add(uuid.toString());
        }
        duelConfig.set("red-team", redTeamList);

        // Save blue team
        List<String> blueTeamList = new ArrayList<>();
        for (UUID uuid : blueTeam) {
            blueTeamList.add(uuid.toString());
        }
        duelConfig.set("blue-team", blueTeamList);

        saveDuelConfig();
    }

    /** Red / blue in front of names (nametag, tab, chat) through core; prefixes from config. */
    private java.util.function.Function<Player, CoreDisplay.Style> teamStyle;

    /** The game is being turned off: ends a running match and removes the team prefixes. */
    public void dispose() {
        if (state != GameState.LOBBY) {
            Bukkit.broadcast(Text.c("&cThe duel was turned off"));
            resetMatch();
        }
        cleanup();
        if (teamStyle != null) plugin.getDisplay().removeStyle(teamStyle);
    }

    private void setupScoreboardTeams() {
        plugin.getDisplay().addStyle(teamStyle = player -> {
            UUID id = player.getUniqueId();
            if (redTeam.contains(id)) {
                return new CoreDisplay.Style(plugin.getConfig().getString("duel.red-prefix", "&c&lR &c"),
                        net.kyori.adventure.text.format.NamedTextColor.RED);
            }
            if (blueTeam.contains(id)) {
                return new CoreDisplay.Style(plugin.getConfig().getString("duel.blue-prefix", "&9&lB &9"),
                        net.kyori.adventure.text.format.NamedTextColor.BLUE);
            }
            return null;
        });
    }

    public Location getRedSpawn() {
        return redTeamSpawn;
    }

    public Location getBlueSpawn() {
        return blueTeamSpawn;
    }

    public int getKitSize() {
        return kit.size();
    }

    public int getTeamSize() {
        return teamSize;
    }

    /** A number in duel.yml (team-size, countdown, match-duration). */
    public int getSetting(String key, int def) {
        return duelConfig.getInt(key, def);
    }

    /** Saves a number in duel.yml and applies it. */
    public void setSetting(String key, int value) {
        duelConfig.set(key, value);
        saveDuelConfig();
        loadConfig();
    }

    public boolean isLobby() {
        return state == GameState.LOBBY;
    }

    public Set<UUID> getRedTeam() {
        return java.util.Collections.unmodifiableSet(redTeam);
    }

    public Set<UUID> getBlueTeam() {
        return java.util.Collections.unmodifiableSet(blueTeam);
    }

    /** Puts a player in a team ({@code red} true = red, false = blue), or none ({@code null}). Lobby only. */
    public boolean assign(Player player, Boolean red) {
        if (state != GameState.LOBBY) return false;
        UUID id = player.getUniqueId();
        redTeam.remove(id);
        blueTeam.remove(id);
        if (red != null) (red ? redTeam : blueTeam).add(id);
        saveTeams();
        plugin.getDisplay().refreshName(player);
        return true;
    }

    /** Empties both teams. Lobby only. */
    public boolean clearTeams() {
        if (state != GameState.LOBBY) return false;
        clearAllTeams();
        saveTeams();
        return true;
    }

    /**
     * Random teams of {@link #getTeamSize()} (1 = 1v1, 2 = 2v2...) from {@code players}, shuffled.
     * Returns how many were placed; 0 if there aren't enough players for one match.
     */
    public int randomTeams(List<Player> players) {
        if (state != GameState.LOBBY) return 0;
        List<Player> pool = new ArrayList<>(players);
        java.util.Collections.shuffle(pool);
        int perTeam = Math.max(1, teamSize);
        if (pool.size() < perTeam * 2) return 0;
        clearAllTeams();
        for (int i = 0; i < perTeam * 2; i++) {
            Player p = pool.get(i);
            (i % 2 == 0 ? blueTeam : redTeam).add(p.getUniqueId());
            plugin.getDisplay().refreshName(p);
        }
        saveTeams();
        return perTeam * 2;
    }

    public void setSpawn(Player player) {
        spawn = player.getLocation();
        saveLocation("spawn", spawn);
        player.sendMessage(Text.c(("&aSpawn set")));
    }

    public void setRedSpawn(Player player) {
        redTeamSpawn = player.getLocation();
        saveLocation("red-spawn", redTeamSpawn);
        player.sendMessage(Text.c(("&cRed team spawn set")));
    }

    public void setBlueSpawn(Player player) {
        blueTeamSpawn = player.getLocation();
        saveLocation("blue-spawn", blueTeamSpawn);
        player.sendMessage(Text.c(("&9Blue team spawn set")));
    }

    public void setTeamSize(CommandSender sender, int size) {
        if (size < 1 || size > 10) {
            sender.sendMessage(Text.c(("&cTeam size must be between 1 and 10")));
            return;
        }
        teamSize = size;
        duelConfig.set("team-size", size);
        saveDuelConfig();
        sender.sendMessage(Text.c(("&aTeam size set to &e" + size)));
    }

    public void setMatchDuration(CommandSender sender, int minutes) {
        if (minutes < 1 || minutes > 60) {
            sender.sendMessage(Text.c(("&cMatch duration must be between 1 and 60 minutes")));
            return;
        }
        matchDuration = minutes * 60; // Convert minutes to seconds
        duelConfig.set("match-duration", matchDuration);
        saveDuelConfig();
        sender.sendMessage(Text.c(("&aMatch duration set to &e" + minutes + " &aminutes")));
    }

    public void setCountdown(CommandSender sender, int seconds) {
        if (seconds < 3 || seconds > 30) {
            sender.sendMessage(Text.c(("&cCountdown must be between 3 and 30 seconds")));
            return;
        }
        countdownTime = seconds;
        duelConfig.set("countdown", seconds);
        saveDuelConfig();
        sender.sendMessage(Text.c(("&aCountdown set to &e" + seconds + " &aseconds")));
    }

    public void setKit(Player player) {
        kit.clear();

        // Add all items from player's inventory and armor to the kit
        List<ItemStack> allItems = new ArrayList<>();

        // Add inventory contents
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() != Material.AIR) {
                allItems.add(item.clone());
            }
        }

        if (allItems.isEmpty()) {
            player.sendMessage(Text.c(("&cYour inventory is empty")));
            return;
        }

        kit.addAll(allItems);

        // Save kit to config
        duelConfig.set("kit", kit);
        saveDuelConfig();

        player.sendMessage(Text.c(("&aKit set with &e" + kit.size() + " &aitems from your inventory")));
    }

    public void clearKit(CommandSender sender) {
        kit.clear();
        duelConfig.set("kit", null);
        saveDuelConfig();
        sender.sendMessage(Text.c(("&aKit cleared")));
    }

    public void showKit(CommandSender sender) {
        if (kit.isEmpty()) {
            sender.sendMessage(Text.c(("&cKit is empty")));
            return;
        }
        sender.sendMessage(Text.c(("&6Duel Kit:")));
        for (int i = 0; i < kit.size(); i++) {
            ItemStack item = kit.get(i);
            sender.sendMessage(Text.c(("&7" + (i + 1) + ". &e" + item.getType().name() + " &7x" + item.getAmount())));
        }
    }

    public void setTeams(CommandSender sender, String[] args) {
        if (state != GameState.LOBBY) {
            sender.sendMessage(Text.c(("&cCannot set teams during an active match")));
            return;
        }

        // Parse command: /duel setteams <name1> <name2> <name3> <name4>
        // First half goes to blue team, second half goes to red team
        if (args.length < 2) {
            sender.sendMessage(Text.c(("&cUsage: /duel setteams <player1> <player2> ... <playerN>")));
            sender.sendMessage(Text.c(("&7Example: /duel setteams Steve Alex Notch Herobrine")));
            sender.sendMessage(Text.c(("&7First half of players -> &9Blue Team&7, Second half -> &cRed Team")));
            return;
        }

        if (args.length % 2 != 0) {
            sender.sendMessage(Text.c(("&cYou must provide an even number of players")));
            sender.sendMessage(Text.c(("&7Example: 2 players (1 blue, 1 red) or 4 players (2 blue, 2 red)")));
            return;
        }

        // Clear old teams
        clearAllTeams();

        int halfPoint = args.length / 2;
        int blueAdded = 0;
        int redAdded = 0;

        // First half goes to blue team
        for (int i = 0; i < halfPoint; i++) {
            Player player = Bukkit.getPlayer(args[i]);
            if (player != null) {
                blueTeam.add(player.getUniqueId());
                plugin.getDisplay().refreshName(player);
                player.sendMessage(Text.c(("&aYou have been added to the &9Blue Team")));
                blueAdded++;
            } else {
                sender.sendMessage(Text.c(("&cPlayer not found: " + args[i])));
            }
        }

        // Second half goes to red team
        for (int i = halfPoint; i < args.length; i++) {
            Player player = Bukkit.getPlayer(args[i]);
            if (player != null) {
                redTeam.add(player.getUniqueId());
                plugin.getDisplay().refreshName(player);
                player.sendMessage(Text.c(("&aYou have been added to the &cRed Team")));
                redAdded++;
            } else {
                sender.sendMessage(Text.c(("&cPlayer not found: " + args[i])));
            }
        }

        // Save teams to config
        saveTeams();

        sender.sendMessage(Text.c(("&aTeams set: &9Blue Team (&e" + blueAdded + "&9) &7| &cRed Team (&e" + redAdded + "&c)")));
    }

    private void clearAllTeams() {
        redTeam.clear();
        blueTeam.clear();
        plugin.getDisplay().refreshNames();
    }

    public void start(CommandSender sender) {
        if (state != GameState.LOBBY) {
            sender.sendMessage(Text.c(("&cMatch already running")));
            return;
        }

        if (redTeamSpawn == null || blueTeamSpawn == null) {
            sender.sendMessage(Text.c(("&cSet team spawns first")));
            return;
        }


        if (redTeam.isEmpty() || blueTeam.isEmpty()) {
            sender.sendMessage(Text.c(("&cBoth teams must have at least 1 player")));
            return;
        }

        if (kit.isEmpty()) {
            sender.sendMessage(Text.c(("&cSet a kit first with /duel setkit")));
            return;
        }

        // Check if all red team players are online
        List<String> offlineRedPlayers = new ArrayList<>();
        for (UUID uuid : redTeam) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) {
                offlineRedPlayers.add(Bukkit.getOfflinePlayer(uuid).getName());
            }
        }

        // Check if all blue team players are online
        List<String> offlineBluePlayers = new ArrayList<>();
        for (UUID uuid : blueTeam) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) {
                offlineBluePlayers.add(Bukkit.getOfflinePlayer(uuid).getName());
            }
        }

        // If any players are offline, show error and return
        if (!offlineRedPlayers.isEmpty() || !offlineBluePlayers.isEmpty()) {
            sender.sendMessage(Text.c(("&cCannot start match - some players are offline:")));
            if (!offlineRedPlayers.isEmpty()) {
                sender.sendMessage(Text.c(("&cRed Team: &7" + String.join(", ", offlineRedPlayers))));
            }
            if (!offlineBluePlayers.isEmpty()) {
                sender.sendMessage(Text.c(("&9Blue Team: &7" + String.join(", ", offlineBluePlayers))));
            }
            return;
        }

        // Backup teams before starting (so we can restore them after match)
        redTeamBackup.clear();
        redTeamBackup.addAll(redTeam);
        blueTeamBackup.clear();
        blueTeamBackup.addAll(blueTeam);

        state = GameState.COUNTDOWN;
        startCountdown();
    }

    private void startCountdown() {
        final int[] countdown = {countdownTime};
        currentCountdown = countdownTime;
        countdownPaused = false;

        Bukkit.broadcast(Text.c(("")));
        Bukkit.broadcast(Text.c(("&6Duel Match Starting")));
        Bukkit.broadcast(Text.c(("&cRed Team &7vs &9Blue Team")));
        Bukkit.broadcast(Text.c(("")));

        // Teleport and prepare players immediately during countdown
        for (UUID uuid : new HashSet<>(redTeam)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                preparePlayerForCountdown(p, redTeamSpawn);
            }
        }

        for (UUID uuid : new HashSet<>(blueTeam)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                preparePlayerForCountdown(p, blueTeamSpawn);
            }
        }

        countdownTask = new BukkitRunnable() {
            @Override
            public void run() {
                // Check if countdown is paused
                if (countdownPaused) {
                    return; // Don't decrement, just wait
                }

                if (countdown[0] <= 0) {
                    startMatch();
                    cancel();
                    return;
                }

                currentCountdown = countdown[0];
                String title = ("&e" + countdown[0]);
                String subtitle = ("&7Get ready for battle");

                // Only show title and sound to players in the match
                for (UUID uuid : redTeam) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null && p.isOnline()) {
                        p.showTitle(Text.title(title, subtitle, 5, 20, 5));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f);
                    }
                }

                for (UUID uuid : blueTeam) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null && p.isOnline()) {
                        p.showTitle(Text.title(title, subtitle, 5, 20, 5));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f);
                    }
                }

                Bukkit.broadcast(Text.c(("&eMatch starting in &c" + countdown[0] + " &eseconds")));
                countdown[0]--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void preparePlayerForCountdown(Player player, Location spawnLoc) {
        player.teleport(spawnLoc);
        player.setGameMode(GameMode.ADVENTURE);
        player.setHealth(20);
        player.setFoodLevel(20);
        player.setFireTicks(0);
        player.getInventory().clear();

        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }

        // Give kit and equip armor properly
        for (ItemStack item : kit) {
            ItemStack clone = item.clone();
            String itemName = clone.getType().name();

            // Check if item is armor and equip it directly
            if (itemName.endsWith("_HELMET")) {
                player.getInventory().setHelmet(clone);
            } else if (itemName.endsWith("_CHESTPLATE")) {
                player.getInventory().setChestplate(clone);
            } else if (itemName.endsWith("_LEGGINGS")) {
                player.getInventory().setLeggings(clone);
            } else if (itemName.endsWith("_BOOTS")) {
                player.getInventory().setBoots(clone);
            } else {
                // Regular item, add to inventory
                player.getInventory().addItem(clone);
            }
        }

        // Freeze player with slowness
        player.addPotionEffect(new org.bukkit.potion.PotionEffect(
            org.bukkit.potion.PotionEffectType.SLOWNESS,
            Integer.MAX_VALUE,
            255,
            false,
            false
        ));

        player.addPotionEffect(new org.bukkit.potion.PotionEffect(
            org.bukkit.potion.PotionEffectType.JUMP_BOOST,
            Integer.MAX_VALUE,
            250,
            false,
            false
        ));
    }

    private void startMatch() {
        state = GameState.RUNNING;
        matchStartTime = System.currentTimeMillis();
        matchKills.clear();
        winnerTeam = "";
        loserTeam = "";

        Bukkit.broadcast(Text.c(("")));
        Bukkit.broadcast(Text.c(("&aMatch Started!")));
        Bukkit.broadcast(Text.c(("&7Fight!")));
        Bukkit.broadcast(Text.c(("")));

        // Unfreeze red team and switch to survival (remove offline players)
        for (UUID uuid : new HashSet<>(redTeam)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) {
                redTeam.remove(uuid);
                continue;
            }
            unfreezePlayer(p);
        }

        // Unfreeze blue team and switch to survival (remove offline players)
        for (UUID uuid : new HashSet<>(blueTeam)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) {
                blueTeam.remove(uuid);
                continue;
            }
            unfreezePlayer(p);
        }

        // Play ender dragon sound for ALL players
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.0f);
        }

        startGameLoop();
    }

    private void unfreezePlayer(Player player) {
        player.setGameMode(GameMode.SURVIVAL);

        // Remove freeze effects
        player.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
        player.removePotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST);

        playerHealth.put(player.getUniqueId(), 20);

        String title = ("&aFIGHT!");
        String subtitle = ("&7Defeat the enemy team");
        player.showTitle(Text.title(title, subtitle, 10, 40, 10));
    }

    private void makeSpectator(Player player) {
        if (!plugin.getSpectators().place(player)) {
            // Don't teleport - keep player where they are for smooth transition
            Event.spectate(player);
        }
        player.getInventory().clear();

        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }


        player.sendMessage(Text.c(("&7You are now spectating")));
    }

    private void startGameLoop() {
        gameTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    cancel();
                    return;
                }

                // Check if match time expired
                long elapsed = (System.currentTimeMillis() - matchStartTime) / 1000;
                if (elapsed >= matchDuration) {
                    endMatch("draw");
                    cancel();
                    return;
                }

                // Check if one team is eliminated
                if (redTeam.isEmpty()) {
                    endMatch("blue");
                    cancel();
                    return;
                }
                if (blueTeam.isEmpty()) {
                    endMatch("red");
                    cancel();
                    return;
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void handleDeath(Player player) {
        if (state != GameState.RUNNING) return;

        UUID uuid = player.getUniqueId();
        if ((redTeam.contains(uuid) || blueTeam.contains(uuid)) && plugin.getStats() != null) {
            plugin.getStats().add(uuid, me.khqled.event.stats.EventStats.Mode.DUEL, "deaths");
        }

        if (redTeam.contains(uuid)) {
            redTeam.remove(uuid);
            spectators.add(uuid);

            Bukkit.broadcast(Text.c(("&c" + player.getName() + " &7was eliminated!")));
            Bukkit.broadcast(Text.c(("&cRed Team: &e" + redTeam.size() + " &7remaining")));

            player.sendMessage(Text.c(("")));
            player.sendMessage(Text.c(("&cYou have been eliminated!")));
            player.sendMessage(Text.c(("&7You are now spectating")));
            player.sendMessage(Text.c(("")));

            if (redTeam.isEmpty()) {
                endMatch("blue");
            }
        } else if (blueTeam.contains(uuid)) {
            blueTeam.remove(uuid);
            spectators.add(uuid);

            Bukkit.broadcast(Text.c(("&9" + player.getName() + " &7was eliminated!")));
            Bukkit.broadcast(Text.c(("&9Blue Team: &e" + blueTeam.size() + " &7remaining")));

            player.sendMessage(Text.c(("")));
            player.sendMessage(Text.c(("&cYou have been eliminated!")));
            player.sendMessage(Text.c(("&7You are now spectating")));
            player.sendMessage(Text.c(("")));

            if (blueTeam.isEmpty()) {
                endMatch("red");
            }
        }
    }

    public void handleQuit(Player player) {
        UUID uuid = player.getUniqueId();

        // Handle quit during countdown
        if (state == GameState.COUNTDOWN) {
            if (redTeam.contains(uuid) || blueTeam.contains(uuid)) {
                // Pause the countdown
                countdownPaused = true;

                Bukkit.broadcast(Text.c(("")));
                Bukkit.broadcast(Text.c(("&c" + player.getName() + " &7left during countdown")));
                Bukkit.broadcast(Text.c(("&eCountdown paused - waiting for player to rejoin...")));
                Bukkit.broadcast(Text.c(("")));

                // Send pause message to all players in match
                for (UUID teamUuid : redTeam) {
                    Player p = Bukkit.getPlayer(teamUuid);
                    if (p != null && p.isOnline()) {
                        p.showTitle(Text.title(("&c⏸ PAUSED"), ("&7Waiting for player to rejoin"), 10, 100, 10));
                    }
                }
                for (UUID teamUuid : blueTeam) {
                    Player p = Bukkit.getPlayer(teamUuid);
                    if (p != null && p.isOnline()) {
                        p.showTitle(Text.title(("&c⏸ PAUSED"), ("&7Waiting for player to rejoin"), 10, 100, 10));
                    }
                }
            }
            return;
        }

        // Handle quit during match
        if (state != GameState.RUNNING) return;

        if (redTeam.contains(uuid)) {
            redTeam.remove(uuid);

            // Check if it's 1v1
            int totalPlayers = redTeamBackup.size() + blueTeamBackup.size();
            if (totalPlayers == 2) {
                // 1v1 - other team wins
                Bukkit.broadcast(Text.c(("&c" + player.getName() + " &7left the match!")));
                endMatch("blue");
            } else {
                // More than 1v1 - eliminate the player
                Bukkit.broadcast(Text.c(("&c" + player.getName() + " &7left the match and was eliminated!")));

                if (redTeam.isEmpty()) {
                    endMatch("blue");
                }
            }
        } else if (blueTeam.contains(uuid)) {
            blueTeam.remove(uuid);

            // Check if it's 1v1
            int totalPlayers = redTeamBackup.size() + blueTeamBackup.size();
            if (totalPlayers == 2) {
                // 1v1 - other team wins
                Bukkit.broadcast(Text.c(("&9" + player.getName() + " &7left the match!")));
                endMatch("red");
            } else {
                // More than 1v1 - eliminate the player
                Bukkit.broadcast(Text.c(("&9" + player.getName() + " &7left the match and was eliminated!")));

                if (blueTeam.isEmpty()) {
                    endMatch("red");
                }
            }
        }
    }

    public void handleRejoin(Player player) {
        UUID uuid = player.getUniqueId();

        // Handle rejoin during countdown
        if (state == GameState.COUNTDOWN && countdownPaused) {
            if (redTeam.contains(uuid) || blueTeam.contains(uuid)) {
                Bukkit.broadcast(Text.c(("")));
                Bukkit.broadcast(Text.c(("&a" + player.getName() + " &7rejoined!")));
                Bukkit.broadcast(Text.c(("&eRestarting countdown from the beginning...")));
                Bukkit.broadcast(Text.c(("")));

                // Cancel current countdown
                if (countdownTask != null) {
                    countdownTask.cancel();
                    countdownTask = null;
                }

                // Restart countdown from beginning (stay in COUNTDOWN state, just restart timer)
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        startCountdown();
                    }
                }.runTaskLater(plugin, 20L); // Wait 1 second before restarting
            }
        }
    }

    public void handleLateJoin(Player player) {
        // Make late joiners spectators
        spectators.add(player.getUniqueId());

        new BukkitRunnable() {
            @Override
            public void run() {
                if (player.isOnline()) {
                    makeSpectator(player);
                    player.sendMessage(Text.c(("&cThe match has already started")));
                    player.sendMessage(Text.c(("&7You have been placed in spectator mode")));
                }
            }
        }.runTaskLater(plugin, 5L);
    }

    /** True for the fighters of the match being played (both teams, dead or alive). */
    public boolean wasInMatch(UUID id) {
        return state != GameState.LOBBY && (redTeamBackup.contains(id) || blueTeamBackup.contains(id));
    }

    /** A kill in a match (the killer's stat). */
    public void recordKill(Player killer) {
        matchKills.merge(killer.getUniqueId(), 1, Integer::sum);
        if (plugin.getStats() != null) plugin.getStats().add(killer.getUniqueId(), me.khqled.event.stats.EventStats.Mode.DUEL, "kills");
    }

    /** "Steve, Alex" for a team ({@code color} before each name). */
    private static String names(Set<UUID> team, String color) {
        List<String> out = new ArrayList<>();
        for (UUID id : team) out.add(color + name(id));
        return out.isEmpty() ? "&7nobody" : String.join("&7, ", out);
    }

    private static String name(UUID id) {
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    private Map<String, Integer> killsOf(Set<UUID> team) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (UUID id : team) out.put(name(id), matchKills.getOrDefault(id, 0));
        return out;
    }

    /** Matches, wins, losses, draws and win streaks for both teams. */
    private void recordMatch(String winner) {
        if (plugin.getStats() != null) {
            int duration = (int) Math.max(0, (System.currentTimeMillis() - matchStartTime) / 1000);
            plugin.getStats().saveMatch(new me.khqled.event.stats.DuelMatch(System.currentTimeMillis(), duration,
                    Math.max(redTeamBackup.size(), blueTeamBackup.size()), killsOf(redTeamBackup), killsOf(blueTeamBackup), winner));
        }
        var stats = plugin.getStats();
        if (stats == null) return;
        Set<UUID> all = new HashSet<>(redTeamBackup);
        all.addAll(blueTeamBackup);
        for (UUID id : all) {
            stats.add(id, me.khqled.event.stats.EventStats.Mode.DUEL, "matches");
            if (winner.equals("draw")) {
                stats.add(id, me.khqled.event.stats.EventStats.Mode.DUEL, "draws");
                continue;
            }
            boolean won = winner.equals("red") == redTeamBackup.contains(id);
            stats.add(id, me.khqled.event.stats.EventStats.Mode.DUEL, won ? "wins" : "losses");
            stats.streak(id, me.khqled.event.stats.EventStats.Mode.DUEL, won);
        }
        stats.roundEnded(all);
    }

    private void endMatch(String winner) {
        state = GameState.ENDED;

        if (gameTask != null) {
            gameTask.cancel();
            gameTask = null;
        }

        Bukkit.broadcast(Text.c(("")));
        Bukkit.broadcast(Text.c(("&6&lMatch Ended!")));
        Bukkit.broadcast(Text.c(("")));

        if (winner.equals("draw")) {
            winnerTeam = "Draw";
            loserTeam = "Draw";
            Bukkit.broadcast(Text.c(("&eResult: &7Draw - Time expired")));
            Bukkit.broadcast(Text.c((names(redTeamBackup, "&c") + " &7vs " + names(blueTeamBackup, "&9"))));
        } else if (winner.equals("red")) {
            winnerTeam = "Red";
            loserTeam = "Blue";
            Bukkit.broadcast(Text.c(("&cRed Team &aWins! &8- &f" + names(redTeamBackup, "&f"))));
            Bukkit.broadcast(Text.c(("&7Against: " + names(blueTeamBackup, "&9"))));
        } else if (winner.equals("blue")) {
            winnerTeam = "Blue";
            loserTeam = "Red";
            Bukkit.broadcast(Text.c(("&9Blue Team &aWins! &8- &f" + names(blueTeamBackup, "&f"))));
            Bukkit.broadcast(Text.c(("&7Against: " + names(redTeamBackup, "&c"))));
        }

        Bukkit.broadcast(Text.c(("")));
        recordMatch(winner);
        celebrate(winner);
    }

    /**
     * A few seconds (duel.celebration-seconds) before everyone goes back: the winners who are
     * still standing can't be hurt and play their win effect; every other fighter watches them
     * in spectator mode.
     */
    private void celebrate(String winner) {
        int seconds = Math.max(1, plugin.getConfig().getInt("duel.celebration-seconds", 5));
        boolean draw = winner.equals("draw");
        Set<UUID> winningTeam = draw ? Set.of() : winner.equals("red") ? redTeamBackup : blueTeamBackup;
        Set<UUID> standing = draw ? Set.of() : new HashSet<>(winner.equals("red") ? redTeam : blueTeam);

        List<Player> alive = new ArrayList<>();
        for (UUID id : standing) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) alive.add(p);
        }
        Location stage = alive.isEmpty() ? null : alive.get(0).getLocation();

        Set<UUID> fighters = new HashSet<>(redTeamBackup);
        fighters.addAll(blueTeamBackup);
        for (UUID id : fighters) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            boolean won = winningTeam.contains(id);
            if (standing.contains(id)) {
                p.setInvulnerable(true);
                p.showTitle(Text.title("&6VICTORY!", "&eYour team won the duel", 5, seconds * 20, 10));
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                try {
                    me.khqled.core.api.CoreAPI.getInstance().getCosmeticsAPI().playWinEffect(p, seconds);
                } catch (Throwable ignored) {
                    // core's cosmetics are off
                }
                continue;
            }
            // Everyone else watches the winners in spectator mode (where the winners stand).
            Event.spectate(p);
            if (stage != null) p.teleport(stage.clone().add(0, 2, 0));
            if (draw) p.showTitle(Text.title("&eDRAW", "&7Time ran out", 5, seconds * 20, 10));
            else if (won) p.showTitle(Text.title("&6VICTORY!", "&eYour team won the duel", 5, seconds * 20, 10));
            else p.showTitle(Text.title("&cDEFEAT", "&7Better luck next time", 5, seconds * 20, 10));
        }

        if (celebrationTask != null) celebrationTask.cancel();
        celebrationTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            celebrationTask = null;
            for (UUID id : standing) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.setInvulnerable(false);
            }
            resetMatch();
        }, seconds * 20L);
    }

    public void stop(CommandSender sender) {
        if (state == GameState.LOBBY) {
            sender.sendMessage(Text.c(("&cNo match running")));
            return;
        }

        Bukkit.broadcast(Text.c(("&cMatch stopped by admin")));
        resetMatch();
        sender.sendMessage(Text.c(("&aMatch stopped")));
    }

    private void resetMatch() {
        state = GameState.LOBBY;
        if (celebrationTask != null) {
            celebrationTask.cancel();
            celebrationTask = null;
            // Stopped mid-celebration: nobody stays unhurtable
            for (UUID id : redTeamBackup) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.setInvulnerable(false);
            }
            for (UUID id : blueTeamBackup) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.setInvulnerable(false);
            }
        }

        if (gameTask != null) {
            gameTask.cancel();
            gameTask = null;
        }

        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }

        // Reset all players to spectator mode and teleport to spawn
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.getSpectators().place(p)) {
                // Adventure spectators: back to the spectator spawn, spread out
                p.setHealth(20);
                p.setFoodLevel(20);
                for (PotionEffect effect : p.getActivePotionEffects()) p.removePotionEffect(effect.getType());
                continue;
            }
            if (spawn != null) {
                p.teleport(spawn);
            }
            p.setGameMode(GameMode.SPECTATOR);
            p.setHealth(20);
            p.setFoodLevel(20);
            p.setFireTicks(0);
            p.getInventory().clear();
            p.setAllowFlight(true);
            p.setFlying(true);

            for (PotionEffect effect : p.getActivePotionEffects()) {
                p.removePotionEffect(effect.getType());
            }
        }

        // Restore teams from backup (so offline players removed during match are restored)
        redTeam.clear();
        redTeam.addAll(redTeamBackup);
        blueTeam.clear();
        blueTeam.addAll(blueTeamBackup);

        spectators.clear();
        playerHealth.clear();
        winnerTeam = "";
        loserTeam = "";
    }

    public void cleanup() {
        if (gameTask != null) {
            gameTask.cancel();
            gameTask = null;
        }
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }

    }

    // Getters for PlaceholderAPI
    public boolean isRunning() {
        return state == GameState.RUNNING || state == GameState.COUNTDOWN;
    }

    public boolean isInCountdown() {
        return state == GameState.COUNTDOWN;
    }

    public boolean isInMatch(UUID uuid) {
        return redTeam.contains(uuid) || blueTeam.contains(uuid);
    }

    public boolean isPlayerInMatch(UUID uuid) {
        return redTeam.contains(uuid) || blueTeam.contains(uuid);
    }

    public boolean isRedTeam(UUID uuid) {
        return redTeam.contains(uuid);
    }

    public boolean isBlueTeam(UUID uuid) {
        return blueTeam.contains(uuid);
    }

    public boolean isSpectator(UUID uuid) {
        return spectators.contains(uuid);
    }

    public int getPlayerHealth(UUID uuid) {
        // Get actual current health from player
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) {
            return (int) Math.ceil(player.getHealth());
        }
        // Fallback to stored value if player is offline
        return playerHealth.getOrDefault(uuid, 0);
    }

    public String getMatchDurationFormatted() {
        if (state != GameState.RUNNING) return "00:00";
        long elapsed = (System.currentTimeMillis() - matchStartTime) / 1000;
        long remaining = Math.max(0, matchDuration - elapsed);
        int minutes = (int) (remaining / 60);
        int seconds = (int) (remaining % 60);
        return String.format("%02d:%02d", minutes, seconds);
    }

    public int getMatchDurationSeconds() {
        if (state != GameState.RUNNING) return 0;
        long elapsed = (System.currentTimeMillis() - matchStartTime) / 1000;
        return (int) Math.max(0, matchDuration - elapsed);
    }

    public String getWinner() {
        return winnerTeam.isEmpty() ? "None" : winnerTeam;
    }

    public String getLoser() {
        return loserTeam.isEmpty() ? "None" : loserTeam;
    }

    public int getRedTeamSize() {
        return redTeam.size();
    }

    public int getBlueTeamSize() {
        return blueTeam.size();
    }

    public String getState() {
        return state.name();
    }

    public List<String> getRedTeamPlayers() {
        List<String> players = new ArrayList<>();
        for (UUID uuid : redTeam) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) players.add(p.getName());
        }
        return players;
    }

    public List<String> getBlueTeamPlayers() {
        List<String> players = new ArrayList<>();
        for (UUID uuid : blueTeam) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) players.add(p.getName());
        }
        return players;
    }

    public Location getSpectatorSpawn() {
        return spectatorSpawn;
    }

    public Location getSpawn() {
        return spawn;
    }
}
