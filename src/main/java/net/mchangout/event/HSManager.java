package net.mchangout.event;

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
        LOBBY, HIDING, SEEKING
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

    private BukkitTask countdownTask;
    private BukkitTask gameTimerTask;
    private BukkitTask actionBarTask;
    private Team hideTeam;
    private boolean entitySizeAvailable;
    private WorldBorder worldBorder;
    private long gameStartTime;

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
        hideTeam = scoreboard.getTeam("hs_hide");
        if (hideTeam == null) hideTeam = scoreboard.registerNewTeam("hs_hide");
        hideTeam.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        hideTeam.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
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

    public boolean isRunning() {
        return state == GameState.HIDING || state == GameState.SEEKING;
    }

    public void start(CommandSender sender) {
        if (state != GameState.LOBBY) {
            sender.sendMessage(ChatColor.RED + "Game already running");
            return;
        }
        if (spawn == null) {
            sender.sendMessage(ChatColor.RED + "Set spawn first with /hs setspawn");
            return;
        }
        if (gameStart == null) {
            sender.sendMessage(ChatColor.RED + "Set game start location with /hs setgamestart");
            return;
        }
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (players.size() < minPlayers) {
            sender.sendMessage(ChatColor.RED + "Not enough players (minimum: " + minPlayers + ")");
            return;
        }
        Collections.shuffle(players);
        seekers.clear();
        hiders.clear();
        spectators.clear();
        frozen.clear();

        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            p.setGameMode(GameMode.ADVENTURE);
            p.setFoodLevel(20);
            p.setSaturation(20.0f);
            if (i < seekerCount) {
                seekers.add(p.getUniqueId());
                if (seekerSpeedEnabled) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, seekerSpeedLevel - 1, false, false, false));
                }
                p.sendMessage("");
                p.sendMessage(ChatColor.RED + "You are a SEEKER");
                p.sendMessage(ChatColor.GRAY + "Wait for the countdown to finish");
                p.sendMessage(ChatColor.GRAY + "Then find all the hiders");
                p.sendMessage("");
                p.sendTitle(ChatColor.RED + "SEEKER", ChatColor.GRAY + "Find the hiders", 10, 60, 10);
            } else {
                hiders.add(p.getUniqueId());
                p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, Integer.MAX_VALUE, hiderJumpBoostLevel - 1, false, false, false));
                if (hiderSpeedEnabled) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, hiderSpeedLevel - 1, false, false, false));
                }
                p.sendMessage("");
                p.sendMessage(ChatColor.AQUA + "You are a HIDER");
                p.sendMessage(ChatColor.GRAY + "Hide from the seekers");
                p.sendMessage(ChatColor.GRAY + "You are smaller to help you hide");
                p.sendMessage("");
                p.sendTitle(ChatColor.AQUA + "HIDER", ChatColor.GRAY + "Go hide now", 10, 60, 10);
            }
            p.teleport(gameStart);
            hideTeam.addEntry(p.getName());
            p.setPlayerListName("");
        }

        if (gameStart != null && gameStart.getWorld() != null) {
            gameStart.getWorld().setDifficulty(Difficulty.NORMAL);
            plugin.getLogger().info("Set world difficulty to NORMAL");
        }

        applySizes();
        state = GameState.HIDING;

        for (UUID id : seekers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                frozen.add(id);
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, hideTime * 20 + 20, 255, false, false, false));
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
                            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.0f);
                        }
                    }
                    state = GameState.SEEKING;
                    gameStartTime = System.currentTimeMillis();
                    Bukkit.broadcastMessage(ChatColor.RED + "Seekers released! Run hiders!");

                    setupWorldBorder();
                    startGameTimer();
                    startActionBar();

                    cancel();
                    return;
                }
                String msg = ChatColor.YELLOW + "Seekers released in " + ChatColor.RED + t + ChatColor.YELLOW + " seconds";
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.sendMessage(msg);
                    if (t <= 5) {
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f + (t * 0.1f));
                    }
                }
                t--;
            }
        }.runTaskTimer(plugin, 20L, 20L);

        Bukkit.broadcastMessage(ChatColor.GREEN + "Hide and Seek started!");
        Bukkit.broadcastMessage(ChatColor.AQUA + "Hiders go hide now!");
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

        Bukkit.broadcastMessage(ChatColor.YELLOW + "World border is shrinking! Stay inside!");
    }

    public void checkWorldBorderDamage(Player p, Location loc) {
        if (worldBorder == null || state == GameState.LOBBY) return;
        if (spectators.contains(p.getUniqueId())) return;

        double centerX = worldBorder.getCenter().getX();
        double centerZ = worldBorder.getCenter().getZ();
        double radius = worldBorder.getSize() / 2.0;

        double distance = Math.sqrt(Math.pow(loc.getX() - centerX, 2) + Math.pow(loc.getZ() - centerZ, 2));

        if (distance > radius) {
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

        if (worldBorder != null && gameStart != null) {
            World world = gameStart.getWorld();
            if (world != null) {
                worldBorder.reset();
                plugin.getLogger().info("World border reset");
            }
            worldBorder = null;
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
        state = GameState.LOBBY;
    }

    private void resetPlayer(Player p) {
        if (p == null) return;
        hideTeam.removeEntry(p.getName());
        p.setPlayerListName(p.getName());
        if (entitySizeAvailable) {
            String cmd = "entitysize player " + p.getName() + " 1.0";
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            plugin.getLogger().info("Reset size for " + p.getName() + " to 1.0");
        } else {
            resetPlayerScale(p);
        }
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        p.removePotionEffect(PotionEffectType.INVISIBILITY);
        p.removePotionEffect(PotionEffectType.JUMP_BOOST);
        p.removePotionEffect(PotionEffectType.SPEED);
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

    public void handleMove(Player p, Location from, Location to) {
        if (state != GameState.HIDING) return;
        if (!seekers.contains(p.getUniqueId())) return;
        if (!frozen.contains(p.getUniqueId())) return;
        if (to != null && (from.getX() != to.getX() || from.getZ() != to.getZ())) {
            p.teleport(from);
        }
    }

    public boolean handleDamage(Player damager, Player victim) {
        if (state != GameState.SEEKING) return true;
        if (!seekers.contains(damager.getUniqueId()) || !hiders.contains(victim.getUniqueId())) return true;

        hiders.remove(victim.getUniqueId());
        spectators.add(victim.getUniqueId());

        victim.teleport(gameStart);
        victim.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
        victim.setAllowFlight(true);
        victim.setFlying(true);
        victim.sendMessage("");
        victim.sendMessage(ChatColor.RED + "You were found!");
        victim.sendMessage(ChatColor.GRAY + "You are now spectating invisibly");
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
        if (!hiders.contains(id)) return;

        hiders.remove(id);
        spectators.add(id);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (gameStart != null) p.teleport(gameStart);
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
                p.setAllowFlight(true);
                p.setFlying(true);
                p.sendMessage("");
                p.sendMessage(ChatColor.RED + "You died!");
                p.sendMessage(ChatColor.GRAY + "You are now spectating invisibly");
                p.sendMessage("");
            }
        }.runTaskLater(plugin, 5L);

        Bukkit.broadcastMessage(ChatColor.YELLOW + p.getName() + ChatColor.GRAY + " died and is out!");

        if (hiders.isEmpty()) {
            Bukkit.broadcastMessage(ChatColor.RED + "Seekers win! All hiders found or died!");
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

    public void handleLateJoin(Player p) {
        if (state == GameState.LOBBY) return;

        spectators.add(p.getUniqueId());

        if (gameStart != null) {
            p.teleport(gameStart);
        }

        p.setGameMode(GameMode.ADVENTURE);
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
        p.setAllowFlight(true);
        p.setFlying(true);

        hideTeam.addEntry(p.getName());
        p.setPlayerListName("");

        p.sendMessage("");
        p.sendMessage(ChatColor.YELLOW + "Game in progress!");
        p.sendMessage(ChatColor.GRAY + "You are spectating invisibly");
        p.sendMessage("");
        p.sendTitle(ChatColor.YELLOW + "SPECTATING", ChatColor.GRAY + "Game in progress", 10, 60, 10);

        plugin.getLogger().info(p.getName() + " joined during game - set as spectator");
    }

    public void cleanup() {
        stopGame(ChatColor.GRAY + "Server shutting down");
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
