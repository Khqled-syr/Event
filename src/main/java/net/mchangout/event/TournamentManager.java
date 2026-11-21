package net.mchangout.event;

import me.khqled.core.utils.CC;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class TournamentManager {
    private final Event plugin;
    private File tournamentConfigFile;
    private FileConfiguration tournamentConfig;
    private Location spawn;
    private Location redTeamSpawn;
    private Location blueTeamSpawn;
    private Location spectatorSpawn;
    private final Set<UUID> redTeam = new HashSet<>();
    private final Set<UUID> blueTeam = new HashSet<>();
    private final Set<UUID> redTeamBackup = new HashSet<>();  // Backup to restore after match
    private final Set<UUID> blueTeamBackup = new HashSet<>(); // Backup to restore after match
    private final Set<UUID> spectators = new HashSet<>();
    private final Map<UUID, Integer> playerHealth = new HashMap<>();
    private GameState state = GameState.LOBBY;
    private BukkitTask gameTask;
    private BukkitTask countdownTask;
    private int teamSize = 1;
    private int countdownTime = 5;
    private int currentCountdown = 0; // Track current countdown value for pausing
    private boolean countdownPaused = false;
    private long matchStartTime;
    private int matchDuration = 300; // 5 minutes default
    private String winnerTeam = "";
    private String loserTeam = "";
    private final List<ItemStack> kit = new ArrayList<>();
    private Team redScoreboardTeam;
    private Team blueScoreboardTeam;

    enum GameState {
        LOBBY, COUNTDOWN, RUNNING, ENDED
    }

    public TournamentManager(Event plugin) {
        this.plugin = plugin;
        loadTournamentConfig();
        loadConfig();
        setupScoreboardTeams();
        loadTeams();
    }

    private void loadTournamentConfig() {
        tournamentConfigFile = new File(plugin.getDataFolder(), "tournament.yml");
        if (!tournamentConfigFile.exists()) {
            try {
                tournamentConfigFile.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        tournamentConfig = YamlConfiguration.loadConfiguration(tournamentConfigFile);
    }

    private void saveTournamentConfig() {
        try {
            tournamentConfig.save(tournamentConfigFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void loadConfig() {
        spawn = getLocationFromConfig("spawn");
        redTeamSpawn = getLocationFromConfig("red-spawn");
        blueTeamSpawn = getLocationFromConfig("blue-spawn");
        spectatorSpawn = getLocationFromConfig("spectator-spawn");
        teamSize = tournamentConfig.getInt("team-size", 1);
        countdownTime = tournamentConfig.getInt("countdown", 5);
        matchDuration = tournamentConfig.getInt("match-duration", 300);

        // Load kit from config
        if (tournamentConfig.contains("kit")) {
            kit.clear();
            List<?> kitList = tournamentConfig.getList("kit");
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
        if (!tournamentConfig.contains(path)) return null;
        String worldName = tournamentConfig.getString(path + ".world");
        if (worldName == null) return null;
        World world = Bukkit.getWorld(worldName);
        if (world == null) return null;
        double x = tournamentConfig.getDouble(path + ".x");
        double y = tournamentConfig.getDouble(path + ".y");
        double z = tournamentConfig.getDouble(path + ".z");
        float yaw = (float) tournamentConfig.getDouble(path + ".yaw");
        float pitch = (float) tournamentConfig.getDouble(path + ".pitch");
        return new Location(world, x, y, z, yaw, pitch);
    }

    private void saveLocation(String path, Location loc) {
        tournamentConfig.set(path + ".world", loc.getWorld().getName());
        tournamentConfig.set(path + ".x", loc.getX());
        tournamentConfig.set(path + ".y", loc.getY());
        tournamentConfig.set(path + ".z", loc.getZ());
        tournamentConfig.set(path + ".yaw", loc.getYaw());
        tournamentConfig.set(path + ".pitch", loc.getPitch());
        saveTournamentConfig();
    }

    private void loadTeams() {
        // Load red team
        if (tournamentConfig.contains("red-team")) {
            List<String> redTeamList = tournamentConfig.getStringList("red-team");
            for (String uuidStr : redTeamList) {
                try {
                    UUID uuid = UUID.fromString(uuidStr);
                    redTeam.add(uuid);
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) {
                        redScoreboardTeam.addEntry(p.getName());
                    }
                } catch (IllegalArgumentException ignored) {}
            }
        }

        // Load blue team
        if (tournamentConfig.contains("blue-team")) {
            List<String> blueTeamList = tournamentConfig.getStringList("blue-team");
            for (String uuidStr : blueTeamList) {
                try {
                    UUID uuid = UUID.fromString(uuidStr);
                    blueTeam.add(uuid);
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) {
                        blueScoreboardTeam.addEntry(p.getName());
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
        tournamentConfig.set("red-team", redTeamList);

        // Save blue team
        List<String> blueTeamList = new ArrayList<>();
        for (UUID uuid : blueTeam) {
            blueTeamList.add(uuid.toString());
        }
        tournamentConfig.set("blue-team", blueTeamList);

        saveTournamentConfig();
    }

    private void setupScoreboardTeams() {
        Scoreboard mainBoard = Bukkit.getScoreboardManager().getMainScoreboard();

        redScoreboardTeam = mainBoard.getTeam("tourney_red");
        if (redScoreboardTeam == null) {
            redScoreboardTeam = mainBoard.registerNewTeam("tourney_red");
        }
        redScoreboardTeam.prefix(Text.c(CC.s("&c&lR &c")));
        redScoreboardTeam.color(net.kyori.adventure.text.format.NamedTextColor.RED);

        blueScoreboardTeam = mainBoard.getTeam("tourney_blue");
        if (blueScoreboardTeam == null) {
            blueScoreboardTeam = mainBoard.registerNewTeam("tourney_blue");
        }
        blueScoreboardTeam.prefix(Text.c(CC.s("&9&lB &9")));
        blueScoreboardTeam.color(net.kyori.adventure.text.format.NamedTextColor.BLUE);
    }

    public void setSpawn(Player player) {
        spawn = player.getLocation();
        saveLocation("spawn", spawn);
        player.sendMessage(Text.c(CC.s("&aSpawn set")));
    }

    public void setRedSpawn(Player player) {
        redTeamSpawn = player.getLocation();
        saveLocation("red-spawn", redTeamSpawn);
        player.sendMessage(Text.c(CC.s("&cRed team spawn set")));
    }

    public void setBlueSpawn(Player player) {
        blueTeamSpawn = player.getLocation();
        saveLocation("blue-spawn", blueTeamSpawn);
        player.sendMessage(Text.c(CC.s("&9Blue team spawn set")));
    }

    public void setTeamSize(CommandSender sender, int size) {
        if (size < 1 || size > 10) {
            sender.sendMessage(Text.c(CC.s("&cTeam size must be between 1 and 10")));
            return;
        }
        teamSize = size;
        tournamentConfig.set("team-size", size);
        saveTournamentConfig();
        sender.sendMessage(Text.c(CC.s("&aTeam size set to &e" + size)));
    }

    public void setMatchDuration(CommandSender sender, int minutes) {
        if (minutes < 1 || minutes > 60) {
            sender.sendMessage(Text.c(CC.s("&cMatch duration must be between 1 and 60 minutes")));
            return;
        }
        matchDuration = minutes * 60; // Convert minutes to seconds
        tournamentConfig.set("match-duration", matchDuration);
        saveTournamentConfig();
        sender.sendMessage(Text.c(CC.s("&aMatch duration set to &e" + minutes + " &aminutes")));
    }

    public void setCountdown(CommandSender sender, int seconds) {
        if (seconds < 3 || seconds > 30) {
            sender.sendMessage(Text.c(CC.s("&cCountdown must be between 3 and 30 seconds")));
            return;
        }
        countdownTime = seconds;
        tournamentConfig.set("countdown", seconds);
        saveTournamentConfig();
        sender.sendMessage(Text.c(CC.s("&aCountdown set to &e" + seconds + " &aseconds")));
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
            player.sendMessage(Text.c(CC.s("&cYour inventory is empty")));
            return;
        }

        kit.addAll(allItems);

        // Save kit to config
        tournamentConfig.set("kit", kit);
        saveTournamentConfig();

        player.sendMessage(Text.c(CC.s("&aKit set with &e" + kit.size() + " &aitems from your inventory")));
    }

    public void clearKit(CommandSender sender) {
        kit.clear();
        tournamentConfig.set("kit", null);
        saveTournamentConfig();
        sender.sendMessage(Text.c(CC.s("&aKit cleared")));
    }

    public void showKit(CommandSender sender) {
        if (kit.isEmpty()) {
            sender.sendMessage(Text.c(CC.s("&cKit is empty")));
            return;
        }
        sender.sendMessage(Text.c(CC.s("&6Tournament Kit:")));
        for (int i = 0; i < kit.size(); i++) {
            ItemStack item = kit.get(i);
            sender.sendMessage(Text.c(CC.s("&7" + (i + 1) + ". &e" + item.getType().name() + " &7x" + item.getAmount())));
        }
    }

    public void setTeams(CommandSender sender, String[] args) {
        if (state != GameState.LOBBY) {
            sender.sendMessage(Text.c(CC.s("&cCannot set teams during an active match")));
            return;
        }

        // Parse command: /tournament setteams <name1> <name2> <name3> <name4>
        // First half goes to blue team, second half goes to red team
        if (args.length < 2) {
            sender.sendMessage(Text.c(CC.s("&cUsage: /tournament setteams <player1> <player2> ... <playerN>")));
            sender.sendMessage(Text.c(CC.s("&7Example: /tournament setteams Steve Alex Notch Herobrine")));
            sender.sendMessage(Text.c(CC.s("&7First half of players -> &9Blue Team&7, Second half -> &cRed Team")));
            return;
        }

        if (args.length % 2 != 0) {
            sender.sendMessage(Text.c(CC.s("&cYou must provide an even number of players")));
            sender.sendMessage(Text.c(CC.s("&7Example: 2 players (1 blue, 1 red) or 4 players (2 blue, 2 red)")));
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
                blueScoreboardTeam.addEntry(player.getName());
                player.sendMessage(Text.c(CC.s("&aYou have been added to the &9Blue Team")));
                blueAdded++;
            } else {
                sender.sendMessage(Text.c(CC.s("&cPlayer not found: " + args[i])));
            }
        }

        // Second half goes to red team
        for (int i = halfPoint; i < args.length; i++) {
            Player player = Bukkit.getPlayer(args[i]);
            if (player != null) {
                redTeam.add(player.getUniqueId());
                redScoreboardTeam.addEntry(player.getName());
                player.sendMessage(Text.c(CC.s("&aYou have been added to the &cRed Team")));
                redAdded++;
            } else {
                sender.sendMessage(Text.c(CC.s("&cPlayer not found: " + args[i])));
            }
        }

        // Save teams to config
        saveTeams();

        sender.sendMessage(Text.c(CC.s("&aTeams set: &9Blue Team (&e" + blueAdded + "&9) &7| &cRed Team (&e" + redAdded + "&c)")));
    }

    private void clearAllTeams() {
        // Clear team sets
        for (UUID uuid : redTeam) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                redScoreboardTeam.removeEntry(player.getName());
            }
        }
        for (UUID uuid : blueTeam) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                blueScoreboardTeam.removeEntry(player.getName());
            }
        }
        redTeam.clear();
        blueTeam.clear();
    }

    public void start(CommandSender sender) {
        if (state != GameState.LOBBY) {
            sender.sendMessage(Text.c(CC.s("&cMatch already running")));
            return;
        }

        if (redTeamSpawn == null || blueTeamSpawn == null) {
            sender.sendMessage(Text.c(CC.s("&cSet team spawns first")));
            return;
        }


        if (redTeam.isEmpty() || blueTeam.isEmpty()) {
            sender.sendMessage(Text.c(CC.s("&cBoth teams must have at least 1 player")));
            return;
        }

        if (kit.isEmpty()) {
            sender.sendMessage(Text.c(CC.s("&cSet a kit first with /tournament setkit")));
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
            sender.sendMessage(Text.c(CC.s("&cCannot start match - some players are offline:")));
            if (!offlineRedPlayers.isEmpty()) {
                sender.sendMessage(Text.c(CC.s("&cRed Team: &7" + String.join(", ", offlineRedPlayers))));
            }
            if (!offlineBluePlayers.isEmpty()) {
                sender.sendMessage(Text.c(CC.s("&9Blue Team: &7" + String.join(", ", offlineBluePlayers))));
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

        Bukkit.broadcast(Text.c(CC.s("")));
        Bukkit.broadcast(Text.c(CC.s("&6Tournament Match Starting")));
        Bukkit.broadcast(Text.c(CC.s("&cRed Team &7vs &9Blue Team")));
        Bukkit.broadcast(Text.c(CC.s("")));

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
                String title = CC.s("&e" + countdown[0]);
                String subtitle = CC.s("&7Get ready for battle");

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

                Bukkit.broadcast(Text.c(CC.s("&eMatch starting in &c" + countdown[0] + " &eseconds")));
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
        winnerTeam = "";
        loserTeam = "";

        Bukkit.broadcast(Text.c(CC.s("")));
        Bukkit.broadcast(Text.c(CC.s("&aMatch Started!")));
        Bukkit.broadcast(Text.c(CC.s("&7Fight!")));
        Bukkit.broadcast(Text.c(CC.s("")));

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

        String title = CC.s("&aFIGHT!");
        String subtitle = CC.s("&7Defeat the enemy team");
        player.showTitle(Text.title(title, subtitle, 10, 40, 10));
    }

    private void makeSpectator(Player player) {
        // Don't teleport - keep player where they are for smooth transition
        player.setGameMode(GameMode.SPECTATOR);
        player.getInventory().clear();

        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }


        player.sendMessage(Text.c(CC.s("&7You are now spectating")));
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

        if (redTeam.contains(uuid)) {
            redTeam.remove(uuid);
            spectators.add(uuid);

            Bukkit.broadcast(Text.c(CC.s("&c" + player.getName() + " &7was eliminated!")));
            Bukkit.broadcast(Text.c(CC.s("&cRed Team: &e" + redTeam.size() + " &7remaining")));

            player.sendMessage(Text.c(CC.s("")));
            player.sendMessage(Text.c(CC.s("&cYou have been eliminated!")));
            player.sendMessage(Text.c(CC.s("&7You are now spectating")));
            player.sendMessage(Text.c(CC.s("")));

            if (redTeam.isEmpty()) {
                endMatch("blue");
            }
        } else if (blueTeam.contains(uuid)) {
            blueTeam.remove(uuid);
            spectators.add(uuid);

            Bukkit.broadcast(Text.c(CC.s("&9" + player.getName() + " &7was eliminated!")));
            Bukkit.broadcast(Text.c(CC.s("&9Blue Team: &e" + blueTeam.size() + " &7remaining")));

            player.sendMessage(Text.c(CC.s("")));
            player.sendMessage(Text.c(CC.s("&cYou have been eliminated!")));
            player.sendMessage(Text.c(CC.s("&7You are now spectating")));
            player.sendMessage(Text.c(CC.s("")));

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

                Bukkit.broadcast(Text.c(CC.s("")));
                Bukkit.broadcast(Text.c(CC.s("&c" + player.getName() + " &7left during countdown")));
                Bukkit.broadcast(Text.c(CC.s("&eCountdown paused - waiting for player to rejoin...")));
                Bukkit.broadcast(Text.c(CC.s("")));

                // Send pause message to all players in match
                for (UUID teamUuid : redTeam) {
                    Player p = Bukkit.getPlayer(teamUuid);
                    if (p != null && p.isOnline()) {
                        p.showTitle(Text.title(CC.s("&c⏸ PAUSED"), CC.s("&7Waiting for player to rejoin"), 10, 100, 10));
                    }
                }
                for (UUID teamUuid : blueTeam) {
                    Player p = Bukkit.getPlayer(teamUuid);
                    if (p != null && p.isOnline()) {
                        p.showTitle(Text.title(CC.s("&c⏸ PAUSED"), CC.s("&7Waiting for player to rejoin"), 10, 100, 10));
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
                Bukkit.broadcast(Text.c(CC.s("&c" + player.getName() + " &7left the match!")));
                endMatch("blue");
            } else {
                // More than 1v1 - eliminate the player
                Bukkit.broadcast(Text.c(CC.s("&c" + player.getName() + " &7left the match and was eliminated!")));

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
                Bukkit.broadcast(Text.c(CC.s("&9" + player.getName() + " &7left the match!")));
                endMatch("red");
            } else {
                // More than 1v1 - eliminate the player
                Bukkit.broadcast(Text.c(CC.s("&9" + player.getName() + " &7left the match and was eliminated!")));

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
                Bukkit.broadcast(Text.c(CC.s("")));
                Bukkit.broadcast(Text.c(CC.s("&a" + player.getName() + " &7rejoined!")));
                Bukkit.broadcast(Text.c(CC.s("&eRestarting countdown from the beginning...")));
                Bukkit.broadcast(Text.c(CC.s("")));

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
                    player.sendMessage(Text.c(CC.s("&cThe match has already started")));
                    player.sendMessage(Text.c(CC.s("&7You have been placed in spectator mode")));
                }
            }
        }.runTaskLater(plugin, 5L);
    }

    private void endMatch(String winner) {
        state = GameState.ENDED;

        if (gameTask != null) {
            gameTask.cancel();
            gameTask = null;
        }

        Bukkit.broadcast(Text.c(CC.s("")));
        Bukkit.broadcast(Text.c(CC.s("&6&lMatch Ended!")));
        Bukkit.broadcast(Text.c(CC.s("")));

        if (winner.equals("draw")) {
            winnerTeam = "Draw";
            loserTeam = "Draw";
            Bukkit.broadcast(Text.c(CC.s("&eResult: &7Draw - Time expired")));
        } else if (winner.equals("red")) {
            winnerTeam = "Red";
            loserTeam = "Blue";
            Bukkit.broadcast(Text.c(CC.s("&cRed Team &aWins!")));
        } else if (winner.equals("blue")) {
            winnerTeam = "Blue";
            loserTeam = "Red";
            Bukkit.broadcast(Text.c(CC.s("&9Blue Team &aWins!")));
        }

        Bukkit.broadcast(Text.c(CC.s("")));

        // Reset players after 5 seconds
        new BukkitRunnable() {
            @Override
            public void run() {
                resetMatch();
            }
        }.runTaskLater(plugin, 100L);
    }

    public void stop(CommandSender sender) {
        if (state == GameState.LOBBY) {
            sender.sendMessage(Text.c(CC.s("&cNo match running")));
            return;
        }

        Bukkit.broadcast(Text.c(CC.s("&cMatch stopped by admin")));
        resetMatch();
        sender.sendMessage(Text.c(CC.s("&aMatch stopped")));
    }

    private void resetMatch() {
        state = GameState.LOBBY;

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

        // Unregister teams
        if (redScoreboardTeam != null) {
            redScoreboardTeam.unregister();
        }
        if (blueScoreboardTeam != null) {
            blueScoreboardTeam.unregister();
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
