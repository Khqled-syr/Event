package net.mchangout.event;

import net.mchangout.core.utils.CC;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.util.*;

public class HSManager {

    public enum GameState {
        LOBBY, COUNTDOWN, HIDING, SEEKING
    }

    private final Event plugin;
    private GameState state = GameState.LOBBY;

    private Location spawn;
    private Location gameStart;
    private int seekerCount;
    private String seekerSizeKey;
    private String hiderSizeKey;
    private int hideTime;
    private int gameTimerMinutes;
    private double worldBorderStartSize;
    private double worldBorderEndSize;
    private int worldBorderShrinkTime;
    private double worldBorderDamage;
    private int hiderJumpBoostLevel;
    private boolean hiderSpeedEnabled;
    private int hiderSpeedLevel;
    private boolean seekerSpeedEnabled;
    private int seekerSpeedLevel;
    private int minPlayers;

    private final Set<UUID> seekers = new HashSet<>();
    private final Set<UUID> hiders = new HashSet<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Set<UUID> frozen = new HashSet<>();

    // Track door/trapdoor states for resetting after game
    private final Map<Location, Boolean> doorStates = new HashMap<>();

    private BukkitTask countdownTask;
    private BukkitTask gameTimerTask;
    private BukkitTask actionBarTask;
    private BukkitTask worldBorderTask;
    private BukkitTask autoStartTask;
    private Team hideTeam;
    private Team aliveTeam;
    private boolean entitySizeAvailable;
    private WorldBorder worldBorder;
    private long gameStartTime;
    private boolean isCountingDown = false;

    public HSManager(Event plugin) {
        this.plugin = plugin;
        loadConfig();
        setupScoreboard();
        setupEntitySize();
    }

    private void loadConfig() {
        seekerCount = plugin.getConfig().getInt("hideandseek.seeker-count", 1);
        hideTime = plugin.getConfig().getInt("hideandseek.hide-time", 10);
        gameTimerMinutes = plugin.getConfig().getInt("hideandseek.game-timer-minutes", 5);
        worldBorderStartSize = plugin.getConfig().getDouble("hideandseek.worldborder-start-size", 200.0);
        worldBorderEndSize = plugin.getConfig().getDouble("hideandseek.worldborder-end-size", 20.0);
        worldBorderShrinkTime = plugin.getConfig().getInt("hideandseek.worldborder-shrink-time", 300);
        worldBorderDamage = plugin.getConfig().getDouble("hideandseek.worldborder-damage", 3.0);
        hiderJumpBoostLevel = plugin.getConfig().getInt("hideandseek.hider-jump-boost-level", 1);
        hiderSpeedEnabled = plugin.getConfig().getBoolean("hideandseek.hider-speed-enabled", false);
        hiderSpeedLevel = plugin.getConfig().getInt("hideandseek.hider-speed-level", 1);
        seekerSpeedEnabled = plugin.getConfig().getBoolean("hideandseek.seeker-speed-enabled", false);
        seekerSpeedLevel = plugin.getConfig().getInt("hideandseek.seeker-speed-level", 1);
        minPlayers = plugin.getConfig().getInt("hideandseek.min-players", 2);
        seekerSizeKey = plugin.getConfig().getString("hideandseek.seeker-size", "1.0");
        hiderSizeKey = plugin.getConfig().getString("hideandseek.hider-size", "0.6");
        spawn = loadLocation("hideandseek.spawn");
        gameStart = loadLocation("hideandseek.game-start");
    }

    private Location loadLocation(String path) {
        if (!plugin.getConfig().isConfigurationSection(path)) return null;
        String worldName = plugin.getConfig().getString(path + ".world");
        World world = worldName != null ? Bukkit.getWorld(worldName) : null;
        if (world == null) return null;
        double x = plugin.getConfig().getDouble(path + ".x");
        double y = plugin.getConfig().getDouble(path + ".y");
        double z = plugin.getConfig().getDouble(path + ".z");
        float yaw = (float) plugin.getConfig().getDouble(path + ".yaw");
        float pitch = (float) plugin.getConfig().getDouble(path + ".pitch");
        return new Location(world, x, y, z, yaw, pitch);
    }

    private void saveLocation(String path, Location loc) {
        plugin.getConfig().set(path + ".world", loc.getWorld().getName());
        plugin.getConfig().set(path + ".x", loc.getX());
        plugin.getConfig().set(path + ".y", loc.getY());
        plugin.getConfig().set(path + ".z", loc.getZ());
        plugin.getConfig().set(path + ".yaw", loc.getYaw());
        plugin.getConfig().set(path + ".pitch", loc.getPitch());
        plugin.saveConfig();
    }

    private void setupScoreboard() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) return;
        Scoreboard scoreboard = manager.getMainScoreboard();

        // Clean up existing teams first to prevent duplicates on reload
        Team existingTeam = scoreboard.getTeam("hs_hide");
        if (existingTeam != null) {
            existingTeam.unregister();
        }
        Team existingAliveTeam = scoreboard.getTeam("hs_alive");
        if (existingAliveTeam != null) {
            existingAliveTeam.unregister();
        }

        // Team for hiders and spectators - can see each other even when invisible
        hideTeam = scoreboard.registerNewTeam("hs_hide");
        hideTeam.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        hideTeam.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
        hideTeam.setCanSeeFriendlyInvisibles(true); // Hiders can see invisible spectators

        // Team for alive players - nametags hidden from everyone
        aliveTeam = scoreboard.registerNewTeam("hs_alive");
        aliveTeam.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        aliveTeam.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
    }

    private void setupEntitySize() {
        Plugin p = Bukkit.getPluginManager().getPlugin("EntitySize");
        entitySizeAvailable = p != null && p.isEnabled();
        if (entitySizeAvailable) {
            plugin.getLogger().info("========================================");
            plugin.getLogger().info("EntitySize plugin FOUND - Using EntitySize");
            plugin.getLogger().info("Version: " + p.getDescription().getVersion());
            plugin.getLogger().info("Seeker size key: " + seekerSizeKey);
            plugin.getLogger().info("Hider size key: " + hiderSizeKey);
            plugin.getLogger().info("========================================");
        } else {
            plugin.getLogger().info("========================================");
            plugin.getLogger().info("EntitySize plugin NOT found");
            plugin.getLogger().info("Using Bukkit native SCALE attribute instead");
            plugin.getLogger().info("Seeker size: " + seekerSizeKey);
            plugin.getLogger().info("Hider size: " + hiderSizeKey);
            plugin.getLogger().info("========================================");
        }
    }

    public void setSpawn(Player player) {
        spawn = player.getLocation().clone();
        saveLocation("hideandseek.spawn", spawn);
        player.sendMessage(ChatColor.GREEN + "Spawn set");
    }

    public void setGameStart(Player player) {
        gameStart = player.getLocation().clone();
        saveLocation("hideandseek.game-start", gameStart);
        player.sendMessage(ChatColor.GREEN + "Game start location set");
    }

    public void setSeekerCount(CommandSender sender, int count) {
        seekerCount = count;
        plugin.getConfig().set("hideandseek.seeker-count", seekerCount);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Seeker count set to " + ChatColor.YELLOW + count);
    }

    public void setSeekerSize(CommandSender sender, String size) {
        seekerSizeKey = size;
        plugin.getConfig().set("hideandseek.seeker-size", seekerSizeKey);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Seeker size set to " + ChatColor.YELLOW + size);
    }

    public void setHiderSize(CommandSender sender, String size) {
        hiderSizeKey = size;
        plugin.getConfig().set("hideandseek.hider-size", size);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Hider size set to " + ChatColor.YELLOW + size);
    }

    public void setGameTimer(CommandSender sender, int minutes) {
        gameTimerMinutes = minutes;
        plugin.getConfig().set("hideandseek.game-timer-minutes", minutes);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Game timer set to " + ChatColor.YELLOW + minutes + " minutes");
    }

    public void setHideTime(CommandSender sender, int seconds) {
        hideTime = seconds;
        plugin.getConfig().set("hideandseek.hide-time", seconds);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Hide time set to " + ChatColor.YELLOW + seconds + " seconds");
    }

    public void setMinPlayers(CommandSender sender, int min) {
        minPlayers = min;
        plugin.getConfig().set("hideandseek.min-players", min);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Minimum players set to " + ChatColor.YELLOW + min);
    }

    public void setHiderJumpBoost(CommandSender sender, int level) {
        hiderJumpBoostLevel = level;
        plugin.getConfig().set("hideandseek.hider-jump-boost-level", level);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Hider jump boost level set to " + ChatColor.YELLOW + level);
    }

    public void setHiderSpeed(CommandSender sender, boolean enabled, int level) {
        hiderSpeedEnabled = enabled;
        hiderSpeedLevel = level;
        plugin.getConfig().set("hideandseek.hider-speed-enabled", enabled);
        plugin.getConfig().set("hideandseek.hider-speed-level", level);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Hider speed " + (enabled ? "enabled" : "disabled") + " (level " + level + ")");
    }

    public void setSeekerSpeed(CommandSender sender, boolean enabled, int level) {
        seekerSpeedEnabled = enabled;
        seekerSpeedLevel = level;
        plugin.getConfig().set("hideandseek.seeker-speed-enabled", enabled);
        plugin.getConfig().set("hideandseek.seeker-speed-level", level);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Seeker speed " + (enabled ? "enabled" : "disabled") + " (level " + level + ")");
    }

    public void setWorldBorder(CommandSender sender, double startSize, double endSize, int shrinkTime) {
        worldBorderStartSize = startSize;
        worldBorderEndSize = endSize;
        worldBorderShrinkTime = shrinkTime;
        plugin.getConfig().set("hideandseek.worldborder-start-size", startSize);
        plugin.getConfig().set("hideandseek.worldborder-end-size", endSize);
        plugin.getConfig().set("hideandseek.worldborder-shrink-time", shrinkTime);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "World border configured: " + startSize + " -> " + endSize + " over " + shrinkTime + "s");
    }

    public Location getSpawn() {
        return spawn;
    }

    public Location getGameStart() {
        return gameStart;
    }

    public boolean isLobby() {
        return state == GameState.LOBBY;
    }

    public void checkAutoStart() {
        if (state != GameState.LOBBY || isCountingDown) return;
        if (spawn == null || gameStart == null) return;

        int onlinePlayers = Bukkit.getOnlinePlayers().size();

        if (onlinePlayers >= minPlayers && !isCountingDown) {
            startAutoStartCountdown();
        }
    }

    private void startAutoStartCountdown() {
        if (gameStart == null) return;

        isCountingDown = true;
        state = GameState.COUNTDOWN;

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage("");
            p.sendMessage(ChatColor.GREEN  + "GAME STARTING IN 60 SECONDS!");
            p.sendMessage(ChatColor.GRAY + "Get ready...");
            p.sendMessage("");
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.5f);
        }

        autoStartTask = new BukkitRunnable() {
            int timeLeft = 60;

            @Override
            public void run() {
                int currentPlayers = Bukkit.getOnlinePlayers().size();

                if (currentPlayers < minPlayers) {
                    cancelAutoStart();
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendMessage("");
                        p.sendMessage(ChatColor.RED + "Auto-start cancelled - not enough players");
                        p.sendMessage("");
                    }
                    cancel();
                    return;
                }

                if (timeLeft == 30 || timeLeft == 15 || timeLeft == 10 || timeLeft == 5 || timeLeft == 3 || timeLeft == 2 || timeLeft == 1) {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendMessage("");
                        p.sendMessage(ChatColor.YELLOW + "" + ChatColor.BOLD + "STARTING IN " + timeLeft + " SECOND" + (timeLeft > 1 ? "S" : "") + "!");
                        p.sendMessage("");

                        float pitch = 1.0f;
                        if (timeLeft <= 3) pitch = 1.5f;
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, pitch);
                    }
                }

                if (timeLeft <= 0) {
                    cancel();
                    isCountingDown = false;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        try {
                            start(null);
                        } catch (Exception e) {
                            plugin.getLogger().warning("Failed to auto-start game: " + e.getMessage());
                            cancelAutoStart();
                        }
                    });
                    return;
                }

                timeLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void cancelAutoStart() {
        if (autoStartTask != null) {
            autoStartTask.cancel();
            autoStartTask = null;
        }
        isCountingDown = false;
        if (state == GameState.COUNTDOWN) {
            state = GameState.LOBBY;
        }
    }

    public boolean isRunning() {
        return state == GameState.HIDING || state == GameState.SEEKING;
    }

    private void scanAndSaveDoorStates() {
        doorStates.clear();

        if (gameStart == null || gameStart.getWorld() == null) {
            return;
        }

        World world = gameStart.getWorld();
        double radius = worldBorderStartSize / 2.0 + 20; // Scan a bit beyond the border
        int minX = (int) (gameStart.getX() - radius);
        int maxX = (int) (gameStart.getX() + radius);
        int minZ = (int) (gameStart.getZ() - radius);
        int maxZ = (int) (gameStart.getZ() + radius);
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();

        plugin.getLogger().info("Scanning doors/trapdoors in area...");
        int count = 0;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y < maxY; y++) {
                    Location loc = new Location(world, x, y, z);
                    org.bukkit.block.Block block = loc.getBlock();
                    org.bukkit.Material material = block.getType();

                    // Check if it's a door or trapdoor
                    if (isDoorOrTrapdoor(material)) {
                        org.bukkit.block.data.BlockData blockData = block.getBlockData();
                        boolean isOpen = false;

                        if (blockData instanceof org.bukkit.block.data.Openable) {
                            org.bukkit.block.data.Openable openable = (org.bukkit.block.data.Openable) blockData;
                            isOpen = openable.isOpen();
                        }

                        doorStates.put(loc.clone(), isOpen);
                        count++;
                    }
                }
            }
        }

        plugin.getLogger().info("Saved " + count + " door/trapdoor states");
    }

    private boolean isDoorOrTrapdoor(org.bukkit.Material material) {
        String name = material.name();
        return name.contains("DOOR") || name.contains("TRAPDOOR");
    }

    private void restoreDoorStates() {
        if (doorStates.isEmpty()) {
            return;
        }

        plugin.getLogger().info("Restoring " + doorStates.size() + " door/trapdoor states...");
        int restored = 0;

        for (Map.Entry<Location, Boolean> entry : doorStates.entrySet()) {
            Location loc = entry.getKey();
            boolean wasOpen = entry.getValue();

            org.bukkit.block.Block block = loc.getBlock();
            if (isDoorOrTrapdoor(block.getType())) {
                org.bukkit.block.data.BlockData blockData = block.getBlockData();

                if (blockData instanceof org.bukkit.block.data.Openable) {
                    org.bukkit.block.data.Openable openable = (org.bukkit.block.data.Openable) blockData;
                    if (openable.isOpen() != wasOpen) {
                        openable.setOpen(wasOpen);
                        block.setBlockData(openable);
                        restored++;
                    }
                }
            }
        }

        plugin.getLogger().info("Restored " + restored + " doors/trapdoors to their original state");
        doorStates.clear();
    }

    public void start(CommandSender sender) {
        if (state != GameState.LOBBY && state != GameState.COUNTDOWN) {
            if (sender != null) sender.sendMessage(CC.s("&cGame already running"));
            return;
        }

        // Cancel auto-start if it was running
        cancelAutoStart();

        if (spawn == null) {
            if (sender != null) sender.sendMessage(CC.s("&cSet spawn first with /hs setspawn"));
            return;
        }
        if (gameStart == null) {
            if (sender != null) sender.sendMessage(CC.s("&cSet game start location with /hs setgamestart"));
            return;
        }
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (players.size() < minPlayers) {
            if (sender != null) sender.sendMessage(CC.s("&cNot enough players (minimum: " + minPlayers + ")"));
            return;
        }
        Collections.shuffle(players);
        seekers.clear();
        hiders.clear();
        spectators.clear();
        frozen.clear();

        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            p.getInventory().clear();
            p.setGameMode(GameMode.ADVENTURE);
            p.setFoodLevel(20);
            if (i < seekerCount) {
                seekers.add(p.getUniqueId());
                if (seekerSpeedEnabled) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, seekerSpeedLevel - 1, false, false, false));
                }
                p.sendMessage("");
                p.sendMessage(CC.s("&cYou are a SEEKER"));
                p.sendMessage(CC.s("&7Wait for the countdown to finish"));
                p.sendMessage(CC.s("&7Then find all the hiders"));
                p.sendMessage("");
                p.sendTitle(CC.s("&cSEEKER"), CC.s("&7Find the hiders"), 10, 60, 10);
                // Seekers are NOT added to hideTeam so they can't see spectators
            } else {
                hiders.add(p.getUniqueId());
                p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, Integer.MAX_VALUE, hiderJumpBoostLevel - 1, false, false, false));
                if (hiderSpeedEnabled) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, hiderSpeedLevel - 1, false, false, false));
                }
                p.sendMessage("");
                p.sendMessage(CC.s("&bYou are a HIDER"));
                p.sendMessage(CC.s("&7Hide from the seekers"));
                p.sendMessage(CC.s("&7You are smaller to help you hide"));
                p.sendMessage("");
                p.sendTitle(CC.s("&bHIDER"), CC.s("&7Go hide now"), 10, 60, 10);
                // Add hiders to hideTeam so they can see spectators
                hideTeam.addEntry(p.getName());
            }
            // Add ALL players to aliveTeam to hide their nametags
            aliveTeam.addEntry(p.getName());
            p.teleport(gameStart);
            p.setPlayerListName("");
        }

        if (gameStart != null && gameStart.getWorld() != null) {
            gameStart.getWorld().setDifficulty(Difficulty.NORMAL);
            plugin.getLogger().info("Set world difficulty to NORMAL");
        }

        // Save door/trapdoor states before game starts
        scanAndSaveDoorStates();

        applySizes();
        state = GameState.HIDING;

        for (UUID id : seekers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                frozen.add(id);
                // Apply effects to freeze seekers and prevent damage
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, hideTime * 20 + 40, 10, false, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, hideTime * 20 + 40, 255, false, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, hideTime * 20 + 40, 255, false, false, false));
            }
        }

        if (countdownTask != null) countdownTask.cancel();
        countdownTask = new BukkitRunnable() {
            int t = hideTime;
            @Override
            public void run() {
                if (t <= 0) {
                    for (UUID id : seekers) {
                        frozen.remove(id);
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) {
                            p.removePotionEffect(PotionEffectType.BLINDNESS);
                            p.removePotionEffect(PotionEffectType.SLOWNESS);
                            p.removePotionEffect(PotionEffectType.WEAKNESS);
                            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.0f);
                        }
                    }
                    state = GameState.SEEKING;
                    gameStartTime = System.currentTimeMillis();
                    Bukkit.broadcastMessage(CC.s("&cSeekers released! Run hiders!"));

                    setupWorldBorder();
                    startGameTimer();
                    startActionBar();

                    cancel();
                    return;
                }
                String msg = CC.s("&eSeekers released in &c" + t + "&e seconds");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.sendMessage(msg);
                    if (t <= 5) {
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f + (t * 0.1f));
                    }
                }
                t--;
            }
        }.runTaskTimer(plugin, 20L, 20L);

        Bukkit.broadcastMessage(CC.s("&aHide and Seek started!"));
        Bukkit.broadcastMessage(CC.s("&bHiders go hide now!"));
    }

    private void setupWorldBorder() {
        if (gameStart == null) return;
        World world = gameStart.getWorld();
        if (world == null) return;

        worldBorder = world.getWorldBorder();
        worldBorder.setCenter(gameStart.getX(), gameStart.getZ());
        worldBorder.setSize(worldBorderStartSize);
        worldBorder.setSize(worldBorderEndSize, worldBorderShrinkTime);
        worldBorder.setDamageAmount(worldBorderDamage);

        plugin.getLogger().info("World border set - Center: " + gameStart.getX() + ", " + gameStart.getZ());
        plugin.getLogger().info("Starting size: " + worldBorderStartSize + " -> Ending size: " + worldBorderEndSize + " over " + worldBorderShrinkTime + " seconds");
        plugin.getLogger().info("Border damage: " + worldBorderDamage + " hearts per second");

        Bukkit.broadcastMessage(CC.s("&eWorld border is shrinking! Stay inside!"));

        // Start repeating task to damage players outside border (even when standing still)
        if (worldBorderTask != null) worldBorderTask.cancel();
        worldBorderTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.SEEKING) {
                    cancel();
                    return;
                }

                double centerX = worldBorder.getCenter().getX();
                double centerZ = worldBorder.getCenter().getZ();
                double radius = worldBorder.getSize() / 2.0;
                // Add a 5 block buffer zone - only damage if clearly outside
                double damageRadius = radius + 5.0;

                for (UUID id : hiders) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && p.isOnline()) {
                        Location loc = p.getLocation();
                        double distance = Math.sqrt(Math.pow(loc.getX() - centerX, 2) + Math.pow(loc.getZ() - centerZ, 2));

                        if (distance > damageRadius) {
                            p.damage(worldBorderDamage);
                            p.sendMessage(CC.s("&cYou're outside the world border! Get back inside!"));
                        }
                    }
                }

                for (UUID id : seekers) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && p.isOnline()) {
                        Location loc = p.getLocation();
                        double distance = Math.sqrt(Math.pow(loc.getX() - centerX, 2) + Math.pow(loc.getZ() - centerZ, 2));

                        if (distance > damageRadius) {
                            p.damage(worldBorderDamage);
                            p.sendMessage(CC.s("&cYou're outside the world border! Get back inside!"));
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L); // Check every second (20 ticks)
    }

    public void checkWorldBorderDamage(Player p, Location loc) {
        if (worldBorder == null || state == GameState.LOBBY) return;
        if (spectators.contains(p.getUniqueId())) return;

        double centerX = worldBorder.getCenter().getX();
        double centerZ = worldBorder.getCenter().getZ();
        double radius = worldBorder.getSize() / 2.0;
        // Add a 5 block buffer zone - only damage if clearly outside
        double damageRadius = radius + 5.0;

        double distance = Math.sqrt(Math.pow(loc.getX() - centerX, 2) + Math.pow(loc.getZ() - centerZ, 2));

        if (distance > damageRadius) {
            p.damage(worldBorderDamage);
            p.sendMessage(ChatColor.RED + "You're outside the world border! Get back inside!");
        }
    }

    private void startGameTimer() {
        if (gameTimerTask != null) gameTimerTask.cancel();

        int totalSeconds = gameTimerMinutes * 60;

        gameTimerTask = new BukkitRunnable() {
            int timeLeft = totalSeconds;

            @Override
            public void run() {
                if (state != GameState.SEEKING || hiders.isEmpty()) {
                    cancel();
                    return;
                }

                if (timeLeft <= 0) {
                    Bukkit.broadcastMessage(ChatColor.GOLD + "Time's up!");
                    Bukkit.broadcastMessage(ChatColor.AQUA + "Hiders win! They survived!");

                    for (UUID id : hiders) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) {
                            p.sendTitle(ChatColor.GOLD + "VICTORY!", ChatColor.AQUA + "You survived!", 10, 60, 20);
                            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                        }
                    }

                    new BukkitRunnable() {
                        @Override
                        public void run() {
                            stopGame(ChatColor.GRAY + "Game ended");
                        }
                    }.runTaskLater(plugin, 100L);

                    cancel();
                    return;
                }

                if (timeLeft == 60 || timeLeft == 30 || timeLeft == 10 || timeLeft <= 5) {
                    String timeMsg = ChatColor.YELLOW + "Time remaining: " + ChatColor.RED + timeLeft + ChatColor.YELLOW + " seconds";
                    Bukkit.broadcastMessage(timeMsg);

                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.5f);
                    }
                }

                timeLeft--;
            }
        }.runTaskTimer(plugin, 20L, 20L);

        Bukkit.broadcastMessage(ChatColor.YELLOW + "Game timer: " + ChatColor.GREEN + gameTimerMinutes + " minutes");
        Bukkit.broadcastMessage(ChatColor.GRAY + "Hiders win if they survive!");
    }

    private void startActionBar() {
        if (actionBarTask != null) actionBarTask.cancel();

        actionBarTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.SEEKING) {
                    cancel();
                    return;
                }

                int hidersAlive = hiders.size();
                String actionBarText = ChatColor.AQUA + "Hiders Alive: " + ChatColor.YELLOW + hidersAlive;

                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.sendActionBar(actionBarText);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    public void stop(CommandSender sender) {
        if (state == GameState.LOBBY) {
            sender.sendMessage(ChatColor.RED + "No game running");
            return;
        }
        stopGame(ChatColor.GRAY + "Game stopped");
        sender.sendMessage(ChatColor.YELLOW + "Game stopped");
    }

    private void stopGame(String msg) {
        if (state == GameState.LOBBY) return;
        Bukkit.broadcastMessage(msg);

        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (gameTimerTask != null) {
            gameTimerTask.cancel();
            gameTimerTask = null;
        }
        if (actionBarTask != null) {
            actionBarTask.cancel();
            actionBarTask = null;
        }
        if (worldBorderTask != null) {
            worldBorderTask.cancel();
            worldBorderTask = null;
        }
        cancelAutoStart();

        if (worldBorder != null && gameStart != null) {
            World world = gameStart.getWorld();
            if (world != null) {
                worldBorder.reset();
                plugin.getLogger().info("World border reset");
            }
            worldBorder = null;
        }

        // Close all inventories first to prevent taking items from spectator menu
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory() != null) {
                p.closeInventory();
            }
        }

        for (UUID id : seekers) {
            Player p = Bukkit.getPlayer(id);
            resetPlayer(p);
            if (p != null && spawn != null) p.teleport(spawn);
        }
        for (UUID id : hiders) {
            Player p = Bukkit.getPlayer(id);
            resetPlayer(p);
            if (p != null && spawn != null) p.teleport(spawn);
        }
        for (UUID id : spectators) {
            Player p = Bukkit.getPlayer(id);
            resetPlayer(p);
            if (p != null && spawn != null) p.teleport(spawn);
        }
        seekers.clear();
        hiders.clear();
        spectators.clear();
        frozen.clear();

        // Restore door/trapdoor states after game ends
        restoreDoorStates();

        state = GameState.LOBBY;

        // Check if we should auto-start again (only if plugin is still enabled)
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                checkAutoStart();
            }, 20L);
        }
    }

    private void resetPlayer(Player p) {
        if (p == null) return;
        hideTeam.removeEntry(p.getName());
        aliveTeam.removeEntry(p.getName());
        p.setPlayerListName(p.getName());

        // Clear inventory (removes compass and any other items)
        p.getInventory().clear();

        if (entitySizeAvailable) {
            String cmd = "entitysize player " + p.getName() + " 1.0";
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            plugin.getLogger().info("Reset size for " + p.getName() + " to 1.0");
        } else {
            resetPlayerScale(p);
        }

        // Reset step height to default
        resetStepHeight(p);

        p.removePotionEffect(PotionEffectType.BLINDNESS);
        p.removePotionEffect(PotionEffectType.INVISIBILITY);
        p.removePotionEffect(PotionEffectType.JUMP_BOOST);
        p.removePotionEffect(PotionEffectType.SPEED);
        p.removePotionEffect(PotionEffectType.SLOWNESS);
        p.removePotionEffect(PotionEffectType.WEAKNESS);
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.setFlying(false);
    }

    private void applySizes() {
        Set<UUID> seekersCopy = new HashSet<>(seekers);
        Set<UUID> hidersCopy = new HashSet<>(hiders);

        plugin.getLogger().info("Applying sizes - Seekers: " + seekersCopy.size() + ", Hiders: " + hidersCopy.size());

        new BukkitRunnable() {
            @Override
            public void run() {
                int seekerApplied = 0;
                int hiderApplied = 0;

                for (UUID id : seekersCopy) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && p.isOnline()) {
                        if (entitySizeAvailable) {
                            String cmd = "entitysize player " + p.getName() + " " + seekerSizeKey;
                            boolean success = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                            plugin.getLogger().info("Applied seeker size to " + p.getName() + ": " + seekerSizeKey + " - Success: " + success);
                        } else {
                            setPlayerScale(p, Double.parseDouble(seekerSizeKey));
                        }
                        seekerApplied++;
                    }
                }

                for (UUID id : hidersCopy) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && p.isOnline()) {
                        if (entitySizeAvailable) {
                            String cmd = "entitysize player " + p.getName() + " " + hiderSizeKey;
                            boolean success = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                            plugin.getLogger().info("Applied hider size to " + p.getName() + ": " + hiderSizeKey + " - Success: " + success);
                        } else {
                            setPlayerScale(p, Double.parseDouble(hiderSizeKey));
                        }

                        // Increase step height so hiders can walk up stairs without jumping
                        increaseStepHeight(p);

                        hiderApplied++;
                    }
                }

                plugin.getLogger().info("Size application complete - Seekers: " + seekerApplied + "/" + seekersCopy.size() + ", Hiders: " + hiderApplied + "/" + hidersCopy.size());
            }
        }.runTaskLater(plugin, 20L);
    }

    private void setPlayerScale(Player p, double scale) {
        try {
            AttributeInstance attr = p.getAttribute(Attribute.SCALE);
            if (attr != null) {
                attr.setBaseValue(scale);
                plugin.getLogger().info("Set scale for " + p.getName() + " to " + scale + " using Bukkit attributes");
            } else {
                plugin.getLogger().warning("SCALE attribute not available for " + p.getName());
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to set scale for " + p.getName() + ": " + e.getMessage());
        }
    }

    private void resetPlayerScale(Player p) {
        try {
            AttributeInstance attr = p.getAttribute(Attribute.SCALE);
            if (attr != null) {
                attr.setBaseValue(1.0);
                plugin.getLogger().info("Reset scale for " + p.getName() + " to 1.0");
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to reset scale for " + p.getName() + ": " + e.getMessage());
        }
    }

    private void increaseStepHeight(Player p) {
        try {
            AttributeInstance attr = p.getAttribute(Attribute.STEP_HEIGHT);
            if (attr != null) {
                // Set step height to 1.0 (default is 0.6) so they can walk up stairs without jumping
                attr.setBaseValue(1.0);
                plugin.getLogger().info("Increased step height for " + p.getName() + " to 1.0");
            } else {
                plugin.getLogger().warning("STEP_HEIGHT attribute not available for " + p.getName());
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to increase step height for " + p.getName() + ": " + e.getMessage());
        }
    }

    private void resetStepHeight(Player p) {
        try {
            AttributeInstance attr = p.getAttribute(Attribute.STEP_HEIGHT);
            if (attr != null) {
                // Reset to default step height (0.6)
                attr.setBaseValue(0.6);
                plugin.getLogger().info("Reset step height for " + p.getName() + " to 0.6");
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to reset step height for " + p.getName() + ": " + e.getMessage());
        }
    }

    public void handleMove(Player p, Location from, Location to) {
        if (state != GameState.HIDING) return;
        if (!seekers.contains(p.getUniqueId())) return;
        if (!frozen.contains(p.getUniqueId())) return;
        if (to != null && (from.getX() != to.getX() || from.getZ() != to.getZ())) {
            p.teleport(from);
        }
    }

    public boolean handleDamage(Player damager, Player victim) {
        // If game is not in seeking phase, don't handle damage
        if (state != GameState.SEEKING) {
            return false;
        }

        // If damager is not a seeker or victim is not a hider, don't handle damage
        if (!seekers.contains(damager.getUniqueId()) || !hiders.contains(victim.getUniqueId())) {
            return false;
        }

        hiders.remove(victim.getUniqueId());
        spectators.add(victim.getUniqueId());

        victim.teleport(gameStart);
        // Make spectator invisible - hiders can see them (same team + setCanSeeFriendlyInvisibles), seekers cannot
        victim.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
        victim.setGameMode(GameMode.ADVENTURE);
        victim.setAllowFlight(true);
        victim.setFlying(true);
        giveSpectatorCompass(victim);

        // Remove from aliveTeam and add to hideTeam so spectators are visible to remaining hiders
        aliveTeam.removeEntry(victim.getName());
        hideTeam.addEntry(victim.getName());
        victim.setPlayerListName("");

        victim.sendMessage("");
        victim.sendMessage(ChatColor.RED + "You were found!");
        victim.sendMessage(ChatColor.GRAY + "You are now spectating invisibly");
        victim.sendMessage(ChatColor.GRAY + "Right-click compass to teleport to players");
        victim.sendMessage("");
        victim.sendTitle(ChatColor.RED + "FOUND!", ChatColor.GRAY + "Spectating", 10, 40, 10);
        victim.playSound(victim.getLocation(), Sound.ENTITY_PLAYER_DEATH, 1.0f, 1.0f);

        damager.sendMessage(ChatColor.GREEN + "You found " + ChatColor.YELLOW + victim.getName());
        damager.playSound(damager.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);

        Bukkit.broadcastMessage(ChatColor.YELLOW + victim.getName() + ChatColor.GRAY + " was found!");

        if (hiders.isEmpty()) {
            Bukkit.broadcastMessage(ChatColor.RED + "Seekers win! All hiders found!");
            for (UUID id : seekers) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    p.sendTitle(ChatColor.GOLD + "VICTORY!", "", 10, 60, 20);
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                }
            }
            new BukkitRunnable() {
                @Override
                public void run() {
                    stopGame(ChatColor.GRAY + "Game ended");
                }
            }.runTaskLater(plugin, 100L);
        }
        return true;
    }

    public void handleQuit(UUID id) {
        seekers.remove(id);
        hiders.remove(id);
        spectators.remove(id);
        frozen.remove(id);
        if (state == GameState.SEEKING || state == GameState.HIDING) {
            if (seekers.isEmpty() || hiders.isEmpty()) {
                stopGame(ChatColor.RED + "Game ended - not enough players");
            }
        }
    }

    public void handleDeath(Player p) {
        if (state == GameState.LOBBY) return;
        UUID id = p.getUniqueId();

        boolean wasHider = hiders.contains(id);
        boolean wasSeeker = seekers.contains(id);

        if (!wasHider && !wasSeeker) return;

        // Remove from their team and add to spectators
        hiders.remove(id);
        seekers.remove(id);
        spectators.add(id);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (gameStart != null) {
                    p.teleport(gameStart);
                }

                // Make them spectator invisible - hiders can see them (same team), seekers cannot
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
                p.setGameMode(GameMode.ADVENTURE);
                p.setAllowFlight(true);
                p.setFlying(true);

                giveSpectatorCompass(p);

                // Remove from aliveTeam (no longer alive) and add to hideTeam (spectators visible to hiders)
                aliveTeam.removeEntry(p.getName());
                hideTeam.addEntry(p.getName());
                p.setPlayerListName("");

                p.sendMessage("");
                p.sendMessage(ChatColor.RED + "You died!");
                p.sendMessage(ChatColor.GRAY + "You are now spectating invisibly");
                p.sendMessage(ChatColor.GRAY + "Right-click compass to teleport to players");
                p.sendMessage("");
            }
        }.runTaskLater(plugin, 1L);

        // Broadcast death message
        if (wasHider) {
            Bukkit.broadcastMessage(ChatColor.YELLOW + p.getName() + ChatColor.GRAY + " died and is now spectating!");

            // Check if all hiders are gone
            if (hiders.isEmpty()) {
                Bukkit.broadcastMessage(ChatColor.RED + "Seekers win! All hiders are eliminated!");
                for (UUID seekerId : seekers) {
                    Player seeker = Bukkit.getPlayer(seekerId);
                    if (seeker != null) {
                        seeker.sendTitle(ChatColor.GOLD + "VICTORY!", "", 10, 60, 20);
                        seeker.playSound(seeker.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                    }
                }
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        stopGame(ChatColor.GRAY + "Game ended");
                    }
                }.runTaskLater(plugin, 100L);
            }
        } else if (wasSeeker) {
            Bukkit.broadcastMessage(ChatColor.YELLOW + p.getName() + ChatColor.GRAY + " (Seeker) died and is now spectating!");

            // Check if all seekers are gone - HIDERS WIN!
            if (seekers.isEmpty()) {
                Bukkit.broadcastMessage(ChatColor.AQUA + "Hiders win! All seekers are eliminated!");
                for (UUID hiderId : hiders) {
                    Player hider = Bukkit.getPlayer(hiderId);
                    if (hider != null) {
                        hider.sendTitle(ChatColor.GOLD + "VICTORY!", ChatColor.AQUA + "All seekers died!", 10, 60, 20);
                        hider.playSound(hider.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                    }
                }
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        stopGame(ChatColor.GRAY + "Game ended");
                    }
                }.runTaskLater(plugin, 100L);
            }
        }
    }

    public void handleRespawn(Player p) {
        if (state == GameState.LOBBY) return;
        UUID id = p.getUniqueId();
        if (!spectators.contains(id)) return;

        new BukkitRunnable() {
            @Override
            public void run() {
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
                p.setAllowFlight(true);
                p.setFlying(true);

                if (entitySizeAvailable) {
                    String cmd = "entitysize player " + p.getName() + " " + hiderSizeKey;
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                    plugin.getLogger().info("Reapplied hider size to spectator " + p.getName() + " after respawn: " + hiderSizeKey);
                } else {
                    setPlayerScale(p, Double.parseDouble(hiderSizeKey));
                }
            }
        }.runTaskLater(plugin, 5L);
    }

    private void giveSpectatorCompass(Player p) {
        p.getInventory().clear();
        org.bukkit.inventory.ItemStack compass = new org.bukkit.inventory.ItemStack(org.bukkit.Material.COMPASS);
        org.bukkit.inventory.meta.ItemMeta meta = compass.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.AQUA + "Teleport to Player");
            java.util.List<String> lore = new java.util.ArrayList<>();
            lore.add(ChatColor.GRAY + "Right-click to open menu");
            meta.setLore(lore);
            compass.setItemMeta(meta);
        }
        p.getInventory().setItem(0, compass);
    }

    public void handleCompassClick(Player spectator) {
        if (!spectators.contains(spectator.getUniqueId())) return;

        // Count total players
        int totalPlayers = 0;
        for (UUID id : seekers) {
            if (Bukkit.getPlayer(id) != null && Bukkit.getPlayer(id).isOnline()) totalPlayers++;
        }
        for (UUID id : hiders) {
            if (Bukkit.getPlayer(id) != null && Bukkit.getPlayer(id).isOnline()) totalPlayers++;
        }

        // Calculate dynamic inventory size (must be multiple of 9, min 9, max 54)
        int invSize = 9;
        if (totalPlayers > 0) {
            invSize = (int) Math.ceil(totalPlayers / 9.0) * 9;
            invSize = Math.min(54, Math.max(9, invSize));
        }

        // Create inventory GUI with dynamic size
        org.bukkit.inventory.Inventory inv = Bukkit.createInventory(null, invSize, ChatColor.DARK_GRAY + "Teleport to Player");

        // Add seekers with their player heads
        for (UUID seekerId : seekers) {
            Player seeker = Bukkit.getPlayer(seekerId);
            if (seeker != null && seeker.isOnline()) {
                org.bukkit.inventory.ItemStack item = new org.bukkit.inventory.ItemStack(org.bukkit.Material.PLAYER_HEAD);
                org.bukkit.inventory.meta.SkullMeta meta = (org.bukkit.inventory.meta.SkullMeta) item.getItemMeta();
                if (meta != null) {
                    meta.setOwningPlayer(seeker);
                    meta.setDisplayName(ChatColor.RED + "Seeker: " + ChatColor.YELLOW + seeker.getName());
                    java.util.List<String> lore = new java.util.ArrayList<>();
                    lore.add(ChatColor.GRAY + "Click to teleport");
                    meta.setLore(lore);
                    item.setItemMeta(meta);
                }
                inv.addItem(item);
            }
        }

        // Add hiders with their player heads
        for (UUID hiderId : hiders) {
            Player hider = Bukkit.getPlayer(hiderId);
            if (hider != null && hider.isOnline()) {
                org.bukkit.inventory.ItemStack item = new org.bukkit.inventory.ItemStack(org.bukkit.Material.PLAYER_HEAD);
                org.bukkit.inventory.meta.SkullMeta meta = (org.bukkit.inventory.meta.SkullMeta) item.getItemMeta();
                if (meta != null) {
                    meta.setOwningPlayer(hider);
                    meta.setDisplayName(ChatColor.AQUA + "Hider: " + ChatColor.YELLOW + hider.getName());
                    java.util.List<String> lore = new java.util.ArrayList<>();
                    lore.add(ChatColor.GRAY + "Click to teleport");
                    meta.setLore(lore);
                    item.setItemMeta(meta);
                }
                inv.addItem(item);
            }
        }

        spectator.openInventory(inv);
    }

    public void handleLateJoin(Player p) {
        if (state == GameState.LOBBY) return;

        UUID id = p.getUniqueId();

        // Remove from hiders/seekers if they were in the game before leaving
        boolean wasHider = hiders.remove(id);
        boolean wasSeeker = seekers.remove(id);
        frozen.remove(id);

        // Add to spectators
        spectators.add(id);

        if (gameStart != null) {
            p.teleport(gameStart);
        }

        // Make them spectator invisible - hiders can see them (same team), seekers cannot
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(true);
        p.setFlying(true);

        giveSpectatorCompass(p);

        // Remove from aliveTeam (if they were there) and add to hideTeam (spectators visible to hiders)
        aliveTeam.removeEntry(p.getName());
        hideTeam.addEntry(p.getName());
        p.setPlayerListName("");

        p.sendMessage("");
        p.sendMessage(ChatColor.YELLOW + "Game in progress!");
        p.sendMessage(ChatColor.GRAY + "You are spectating invisibly");
        p.sendMessage(ChatColor.GRAY + "Right-click compass to teleport to players");
        p.sendMessage("");
        p.sendTitle(ChatColor.YELLOW + "SPECTATING", ChatColor.GRAY + "Game in progress", 10, 60, 10);

        plugin.getLogger().info(p.getName() + " joined during game - set as spectator" +
            (wasHider ? " (was hider)" : wasSeeker ? " (was seeker)" : ""));

        // Check if game should end because all hiders or seekers are gone
        if (state == GameState.SEEKING && hiders.isEmpty()) {
            Bukkit.broadcastMessage(ChatColor.RED + "Seekers win! All hiders are eliminated!");

            for (UUID seekerId : seekers) {
                Player seeker = Bukkit.getPlayer(seekerId);
                if (seeker != null) {
                    seeker.sendTitle(ChatColor.GOLD + "VICTORY!", "", 10, 60, 20);
                    seeker.playSound(seeker.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                }
            }

            new BukkitRunnable() {
                @Override
                public void run() {
                    stopGame(ChatColor.GRAY + "Game ended");
                }
            }.runTaskLater(plugin, 100L);
        } else if ((state == GameState.SEEKING || state == GameState.HIDING) && seekers.isEmpty()) {
            Bukkit.broadcastMessage(ChatColor.AQUA + "Hiders win! All seekers left the game!");

            for (UUID hiderId : hiders) {
                Player hider = Bukkit.getPlayer(hiderId);
                if (hider != null) {
                    hider.sendTitle(ChatColor.GOLD + "VICTORY!", ChatColor.AQUA + "All seekers left!", 10, 60, 20);
                    hider.playSound(hider.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                }
            }

            new BukkitRunnable() {
                @Override
                public void run() {
                    stopGame(ChatColor.GRAY + "Game ended");
                }
            }.runTaskLater(plugin, 100L);
        }
    }

    public void cleanup() {
        stopGame(CC.s("&7Server shutting down"));

        // Properly unregister the team to prevent duplicates on reload
        if (hideTeam != null) {
            try {
                hideTeam.unregister();
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to unregister hideTeam: " + e.getMessage());
            }
            hideTeam = null;
        }
    }

    public GameState getState() {
        return state;
    }

    public int getHidersAlive() {
        return hiders.size();
    }

    public int getSeekersCount() {
        return seekers.size();
    }

    public int getTimeLeft() {
        if (state != GameState.SEEKING || gameStartTime == 0) return 0;
        long elapsed = (System.currentTimeMillis() - gameStartTime) / 1000;
        int totalTime = gameTimerMinutes * 60;
        return Math.max(0, totalTime - (int) elapsed);
    }

    public boolean isSeeker(UUID uuid) {
        return seekers.contains(uuid);
    }

    public boolean isHider(UUID uuid) {
        return hiders.contains(uuid);
    }

    public boolean isSpectator(UUID uuid) {
        return spectators.contains(uuid);
    }

    public int getTotalPlayers() {
        return seekers.size() + hiders.size();
    }
}
