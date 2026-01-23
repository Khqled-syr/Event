package net.mchangout.event;

import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.util.*;

public class DBDManager {
    private final Event plugin;
    private Location spawn;
    private Location gameStart;
    private UUID killer;
    private final Set<UUID> survivors = new HashSet<>();
    private final Map<UUID, Long> downedPlayers = new HashMap<>();
    private final Map<UUID, UUID> revivers = new HashMap<>();
    private final Map<UUID, Long> reviveStartTimes = new HashMap<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Map<Location, GeneratorState> generators = new HashMap<>();
    private final Map<Location, ArmorStand> generatorHolograms = new HashMap<>();
    private final Map<Location, Set<UUID>> playersOnGenerator = new HashMap<>();
    private final Map<UUID, BossBar> playerBossBars = new HashMap<>();
    private final Map<UUID, Location> playersWorkingOnGen = new HashMap<>();
    private final Map<UUID, Long> genStartTimes = new HashMap<>();
    private final Map<Location, Long> generatorLastWorkedOn = new HashMap<>();
    private BukkitTask generatorDecayTask;
    private GameState state = GameState.LOBBY;
    private BukkitTask gameTask;
    private BukkitTask actionBarTask;
    private BukkitTask tablistTask;
    private BukkitTask hpEnforcerTask;
    private int downTime;
    private int reviveTime;
    private int gameTimeMinutes;
    private int genRepairTime;
    private int gensRequired;
    private int minPlayers;
    private int killerFreezeTime;
    private boolean hideNameTags;
    private boolean killerFrozen;
    private Team hideTeam;
    private Location exitPortalPos1;
    private Location exitPortalPos2;
    private ArmorStand exitPortalHologram;
    private BukkitTask exitPortalTask;
    private final Set<UUID> escapedPlayers = new HashSet<>();
    private long gameStartTime;
    private final Map<UUID, Long> invulnerablePlayers = new HashMap<>();
    private final Map<UUID, ArmorStand> repairHolograms = new HashMap<>();
    private final Map<UUID, ArmorStand> reviveHolograms = new HashMap<>();
    private final Map<UUID, ArmorStand> healthHolograms = new HashMap<>();
    private final Set<UUID> hitSurvivors = new HashSet<>();
    private final Map<UUID, Integer> survivorHealth = new HashMap<>();
    private Location arenaCorner1;
    private Location arenaCorner2;
    private final Set<Location> medkitSpawnLocations = new HashSet<>();
    private final Map<Location, ArmorStand> medkitStands = new HashMap<>();
    private BukkitTask medkitSpawnTask;
    private final Map<UUID, UUID> carryingPlayers = new HashMap<>(); // carrier -> downed player
    private final Map<UUID, UUID> beingCarried = new HashMap<>(); // downed player -> carrier
    private int maxMedkitsInMap = 5;
    private int medkitSpawnInterval = 60;
    private BukkitTask autoStartTask;
    private boolean isCountingDown = false;
    private int survivorMaxHealth = 3;
    private final Map<UUID, Long> killerHitCooldowns = new HashMap<>();
    private long hitCooldownMs = 2000;
    private final Map<UUID, Long> medkitUseStart = new HashMap<>();
    private final Map<UUID, BukkitTask> medkitUseTasks = new HashMap<>();
    private static final int MEDKIT_USE_TIME_SECONDS = 4; // 4 seconds to use medkit
    private final Map<UUID, Long> lastHitTime = new HashMap<>();
    private final Map<UUID, BukkitTask> hideHPTasks = new HashMap<>();
    private static final long HP_VISIBILITY_MS = 3000;

    enum GameState {
        LOBBY, RUNNING, ENDED, COUNTDOWN
    }

    static class GeneratorState {
        double progress;
        boolean completed;

        GeneratorState() {
            this.progress = 0.0;
            this.completed = false;
        }
    }

    public DBDManager(Event plugin) {
        this.plugin = plugin;
        this.spawn = loadLocation("deadbydaylight.spawn");
        this.gameStart = loadLocation("deadbydaylight.gamestart");
        this.exitPortalPos1 = loadLocation("deadbydaylight.exitportal.pos1");
        this.exitPortalPos2 = loadLocation("deadbydaylight.exitportal.pos2");
        this.arenaCorner1 = loadLocation("deadbydaylight.arena.corner1");
        this.arenaCorner2 = loadLocation("deadbydaylight.arena.corner2");
        this.downTime = plugin.getConfig().getInt("deadbydaylight.down-time", 20);
        this.reviveTime = plugin.getConfig().getInt("deadbydaylight.revive-time", 5);
        this.gameTimeMinutes = plugin.getConfig().getInt("deadbydaylight.game-timer-minutes", 10);
        this.killerFreezeTime = plugin.getConfig().getInt("deadbydaylight.killer-freeze-time", 10);
        this.genRepairTime = plugin.getConfig().getInt("deadbydaylight.generator-repair-time", 30);
        this.gensRequired = plugin.getConfig().getInt("deadbydaylight.generators-required", 3);
        this.minPlayers = plugin.getConfig().getInt("deadbydaylight.min-players", 2);
        this.hideNameTags = plugin.getConfig().getBoolean("deadbydaylight.hide-nametags", true);
        this.maxMedkitsInMap = plugin.getConfig().getInt("deadbydaylight.max-medkits", 5);
        this.medkitSpawnInterval = plugin.getConfig().getInt("deadbydaylight.medkit-spawn-interval", 60);
        this.survivorMaxHealth = plugin.getConfig().getInt("deadbydaylight.survivor-max-health", 3);
        this.hitCooldownMs = plugin.getConfig().getLong("deadbydaylight.hit-cooldown-ms", 2000);
        setupTeam();
        loadGenerators();
    }

    private void setupTeam() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) return;
        Scoreboard scoreboard = manager.getMainScoreboard();

        // Clean up existing team first to prevent duplicates on reload
        Team existingTeam = scoreboard.getTeam("dbd_hide");
        if (existingTeam != null) {
            existingTeam.unregister();
        }

        hideTeam = scoreboard.registerNewTeam("dbd_hide");
        hideTeam.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        hideTeam.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
    }

    private void setupHealthObjective() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) return;

        for (Player p : Bukkit.getOnlinePlayers()) {
            Scoreboard scoreboard = manager.getNewScoreboard();

            org.bukkit.scoreboard.Objective healthObj = scoreboard.registerNewObjective("dbd_health", "dummy", net.kyori.adventure.text.Component.text("❤").color(net.kyori.adventure.text.format.NamedTextColor.RED));
            healthObj.setDisplaySlot(org.bukkit.scoreboard.DisplaySlot.BELOW_NAME);

            // Only show HP for survivors that were recently hit
            for (UUID survivorId : survivors) {
                Player survivor = Bukkit.getPlayer(survivorId);
                if (survivor != null && hitSurvivors.contains(survivorId)) {
                    int health = survivorHealth.getOrDefault(survivorId, survivorMaxHealth);
                    healthObj.getScore(survivor.getName()).setScore(health);
                }
            }

            if (killer != null && p.getUniqueId().equals(killer)) {
                Team hiddenTeam = scoreboard.registerNewTeam("hidden_survivors");
                hiddenTeam.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);

                for (UUID survivorId : survivors) {
                    Player survivor = Bukkit.getPlayer(survivorId);
                    if (survivor != null) {
                        if (!hitSurvivors.contains(survivorId)) {
                            hiddenTeam.addEntry(survivor.getName());
                        }
                    }
                }
            } else if (survivors.contains(p.getUniqueId())) {
                Team hiddenKillerTeam = scoreboard.registerNewTeam("hidden_killer");
                hiddenKillerTeam.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);

                Player killerPlayer = Bukkit.getPlayer(killer);
                if (killerPlayer != null) {
                    hiddenKillerTeam.addEntry(killerPlayer.getName());
                }
            }

            p.setScoreboard(scoreboard);
        }
    }

    private void updateKillerScoreboard() {
        if (killer == null) return;
        Player killerPlayer = Bukkit.getPlayer(killer);
        if (killerPlayer == null) return;

        Scoreboard scoreboard = killerPlayer.getScoreboard();
        if (scoreboard == null) return;

        Team hiddenTeam = scoreboard.getTeam("hidden_survivors");
        if (hiddenTeam == null) {
            hiddenTeam = scoreboard.registerNewTeam("hidden_survivors");
            hiddenTeam.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        }

        for (UUID survivorId : survivors) {
            Player survivor = Bukkit.getPlayer(survivorId);
            if (survivor != null) {
                if (hitSurvivors.contains(survivorId)) {
                    hiddenTeam.removeEntry(survivor.getName());
                } else {
                    if (!hiddenTeam.hasEntry(survivor.getName())) {
                        hiddenTeam.addEntry(survivor.getName());
                    }
                }
            }
        }
    }

    private Location loadLocation(String path) {
        String worldName = plugin.getConfig().getString(path + ".world");
        if (worldName == null) return null;
        World world = Bukkit.getWorld(worldName);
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

    public void setSpawn(Player p) {
        spawn = p.getLocation();
        saveLocation("deadbydaylight.spawn", spawn);
        p.sendMessage(ChatColor.GREEN + "DBD spawn set");
    }

    public void setGameStart(Player p) {
        gameStart = p.getLocation();
        saveLocation("deadbydaylight.gamestart", gameStart);
        p.sendMessage(ChatColor.GREEN + "DBD game start location set");
    }

    public void setDownTime(CommandSender sender, int seconds) {
        downTime = seconds;
        plugin.getConfig().set("deadbydaylight.down-time", seconds);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Down time set to " + seconds + " seconds");
    }

    public void setReviveTime(CommandSender sender, int seconds) {
        reviveTime = seconds;
        plugin.getConfig().set("deadbydaylight.revive-time", seconds);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Revive time set to " + seconds + " seconds");
    }

    public void setGameTimer(CommandSender sender, int minutes) {
        gameTimeMinutes = minutes;
        plugin.getConfig().set("deadbydaylight.game-timer-minutes", minutes);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Game timer set to " + minutes + " minutes");
    }

    public void setGenRepairTime(CommandSender sender, int seconds) {
        genRepairTime = seconds;
        plugin.getConfig().set("deadbydaylight.generator-repair-time", seconds);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Generator repair time set to " + seconds + " seconds");
    }

    public void setGensRequired(CommandSender sender, int count) {
        gensRequired = count;
        plugin.getConfig().set("deadbydaylight.generators-required", count);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Generators required set to " + count);
    }

    public void setMinPlayers(CommandSender sender, int count) {
        minPlayers = count;
        plugin.getConfig().set("deadbydaylight.min-players", count);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Minimum players set to " + count);
    }

    public void setKillerFreezeTime(CommandSender sender, int seconds) {
        killerFreezeTime = seconds;
        plugin.getConfig().set("deadbydaylight.killer-freeze-time", seconds);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Killer freeze time set to " + seconds + " seconds");
    }

    public void setSurvivorMaxHealth(CommandSender sender, int health) {
        survivorMaxHealth = health;
        plugin.getConfig().set("deadbydaylight.survivor-max-health", health);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Survivor max health set to " + health + " hits");
    }

    public void setHitCooldown(CommandSender sender, int milliseconds) {
        hitCooldownMs = milliseconds;
        plugin.getConfig().set("deadbydaylight.hit-cooldown-ms", milliseconds);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Killer hit cooldown set to " + milliseconds + " ms (" + (milliseconds / 1000.0) + " seconds)");
    }

    public void setExitPortalPos1(Player p) {
        exitPortalPos1 = p.getLocation();
        saveLocation("deadbydaylight.exitportal.pos1", exitPortalPos1);
        if (exitPortalHologram != null && !exitPortalHologram.isDead()) {
            exitPortalHologram.remove();
        }
        p.sendMessage(ChatColor.GREEN + "Exit portal position 1 set");
        if (exitPortalPos2 != null) {
            p.sendMessage(ChatColor.GRAY + "Portal area: " + getPortalVolume() + " blocks");
        } else {
            p.sendMessage(ChatColor.GRAY + "Now set position 2 with /dbd setexitportalpos2");
        }
    }

    public void setExitPortalPos2(Player p) {
        exitPortalPos2 = p.getLocation();
        saveLocation("deadbydaylight.exitportal.pos2", exitPortalPos2);
        if (exitPortalHologram != null && !exitPortalHologram.isDead()) {
            exitPortalHologram.remove();
        }
        p.sendMessage(ChatColor.GREEN + "Exit portal position 2 set");
        if (exitPortalPos1 != null) {
            p.sendMessage(ChatColor.GRAY + "Portal area: " + getPortalVolume() + " blocks");
            p.sendMessage(ChatColor.GRAY + "Portal will appear when all generators are repaired");
        } else {
            p.sendMessage(ChatColor.GRAY + "Now set position 1 with /dbd setexitportalpos1");
        }
    }

    public void setArenaCorner1(Player p) {
        arenaCorner1 = p.getLocation();
        saveLocation("deadbydaylight.arena.corner1", arenaCorner1);
        p.sendMessage(ChatColor.GREEN + "Arena corner 1 set");
        if (arenaCorner2 != null) {
            p.sendMessage(ChatColor.GRAY + "Arena volume: " + getArenaVolume() + " blocks");
        } else {
            p.sendMessage(ChatColor.GRAY + "Now set corner 2 with /dbd setarenacorner2");
        }
    }

    public void setArenaCorner2(Player p) {
        arenaCorner2 = p.getLocation();
        saveLocation("deadbydaylight.arena.corner2", arenaCorner2);
        p.sendMessage(ChatColor.GREEN + "Arena corner 2 set");
        if (arenaCorner1 != null) {
            p.sendMessage(ChatColor.GRAY + "Arena volume: " + getArenaVolume() + " blocks");
            p.sendMessage(ChatColor.GRAY + "Medkits will spawn randomly in this area");
        } else {
            p.sendMessage(ChatColor.GRAY + "Now set corner 1 with /dbd setarenacorner1");
        }
    }

    private int getArenaVolume() {
        if (arenaCorner1 == null || arenaCorner2 == null) return 0;
        double dx = Math.abs(arenaCorner1.getX() - arenaCorner2.getX());
        double dy = Math.abs(arenaCorner1.getY() - arenaCorner2.getY());
        double dz = Math.abs(arenaCorner1.getZ() - arenaCorner2.getZ());
        return (int) (dx * dy * dz);
    }

    private int getPortalVolume() {
        if (exitPortalPos1 == null || exitPortalPos2 == null) return 0;
        int dx = Math.abs(exitPortalPos1.getBlockX() - exitPortalPos2.getBlockX()) + 1;
        int dy = Math.abs(exitPortalPos1.getBlockY() - exitPortalPos2.getBlockY()) + 1;
        int dz = Math.abs(exitPortalPos1.getBlockZ() - exitPortalPos2.getBlockZ()) + 1;
        return dx * dy * dz;
    }

    public void addGenerator(Player p) {
        Location loc = p.getLocation().getBlock().getLocation();
        if (generators.containsKey(loc)) {
            p.sendMessage(ChatColor.RED + "Generator already exists here");
            return;
        }
        generators.put(loc, new GeneratorState());
        loc.getBlock().setType(Material.REDSTONE_LAMP);
        plugin.getConfig().set("deadbydaylight.generators." + loc.getWorld().getName() + "." +
            loc.getBlockX() + "." + loc.getBlockY() + "." + loc.getBlockZ(), true);
        plugin.saveConfig();
        createGeneratorHologram(loc);
        p.sendMessage(ChatColor.GREEN + "Generator added! Total: " + generators.size());
    }

    public void removeGenerator(Player p) {
        Location loc = p.getLocation().getBlock().getLocation();
        if (!generators.containsKey(loc)) {
            p.sendMessage(ChatColor.RED + "No generator here");
            return;
        }
        generators.remove(loc);
        loc.getBlock().setType(Material.AIR);
        removeGeneratorHologram(loc);
        plugin.getConfig().set("deadbydaylight.generators." + loc.getWorld().getName() + "." +
            loc.getBlockX() + "." + loc.getBlockY() + "." + loc.getBlockZ(), null);
        plugin.saveConfig();
        p.sendMessage(ChatColor.GREEN + "Generator removed! Total: " + generators.size());
    }

    public void clearGenerators(CommandSender sender) {
        for (Location loc : generators.keySet()) {
            loc.getBlock().setType(Material.AIR);
            removeGeneratorHologram(loc);
        }
        generators.clear();
        plugin.getConfig().set("deadbydaylight.generators", null);
        plugin.saveConfig();
        sender.sendMessage(ChatColor.GREEN + "All generators cleared");
    }

    private void loadGenerators() {
        if (plugin.getConfig().getConfigurationSection("deadbydaylight.generators") == null) return;

        for (String worldName : plugin.getConfig().getConfigurationSection("deadbydaylight.generators").getKeys(false)) {
            World world = Bukkit.getWorld(worldName);
            if (world == null) continue;

            for (String x : plugin.getConfig().getConfigurationSection("deadbydaylight.generators." + worldName).getKeys(false)) {
                for (String y : plugin.getConfig().getConfigurationSection("deadbydaylight.generators." + worldName + "." + x).getKeys(false)) {
                    for (String z : plugin.getConfig().getConfigurationSection("deadbydaylight.generators." + worldName + "." + x + "." + y).getKeys(false)) {
                        Location loc = new Location(world, Integer.parseInt(x), Integer.parseInt(y), Integer.parseInt(z));
                        generators.put(loc, new GeneratorState());
                        loc.getBlock().setType(Material.REDSTONE_LAMP);
                        createGeneratorHologram(loc);
                    }
                }
            }
        }
    }

    private void createGeneratorHologram(Location loc) {
        Location holoLoc = loc.clone().add(0.5, 1.5, 0.5);
        ArmorStand hologram = (ArmorStand) loc.getWorld().spawnEntity(holoLoc, EntityType.ARMOR_STAND);
        hologram.setVisible(false);
        hologram.setGravity(false);
        hologram.setCustomNameVisible(true);
        hologram.setCustomName(ChatColor.AQUA + "" + ChatColor.BOLD + "GENERATOR");
        hologram.setInvulnerable(true);
        hologram.setMarker(true);
        generatorHolograms.put(loc, hologram);
    }

    private void removeGeneratorHologram(Location loc) {
        ArmorStand hologram = generatorHolograms.remove(loc);
        if (hologram != null && !hologram.isDead()) {
            hologram.remove();
        }
    }

    private void updateGeneratorHologramVisibility() {
        for (Map.Entry<Location, ArmorStand> entry : generatorHolograms.entrySet()) {
            ArmorStand hologram = entry.getValue();
            GeneratorState gen = generators.get(entry.getKey());
            if (hologram != null && !hologram.isDead()) {
                if (gen != null && gen.completed) {
                    hologram.setCustomName(ChatColor.GREEN + "" + ChatColor.BOLD + "FIXED");
                } else {
                    hologram.setCustomName(ChatColor.AQUA + "" + ChatColor.BOLD + "GENERATOR");
                }

                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (killer != null && p.getUniqueId().equals(killer)) {
                        p.hideEntity(plugin, hologram);
                    } else if (survivors.contains(p.getUniqueId())) {
                        p.showEntity(plugin, hologram);
                    }
                }
            }
        }
    }

    private void createExitPortalHologram() {
        if (exitPortalPos1 == null || exitPortalPos2 == null) return;

        Location center = getPortalCenter();
        Location holoLoc = center.clone().add(0, 3, 0);
        exitPortalHologram = (ArmorStand) center.getWorld().spawnEntity(holoLoc, EntityType.ARMOR_STAND);
        exitPortalHologram.setVisible(false);
        exitPortalHologram.setGravity(false);
        exitPortalHologram.setCustomNameVisible(true);
        exitPortalHologram.setCustomName(ChatColor.GOLD + "" + ChatColor.BOLD + "ESCAPE");
        exitPortalHologram.setInvulnerable(true);
        exitPortalHologram.setMarker(true);

        for (UUID uuid : survivors) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.showEntity(plugin, exitPortalHologram);
            }
        }
    }

    private Location getPortalCenter() {
        if (exitPortalPos1 == null || exitPortalPos2 == null) return null;
        double x = (exitPortalPos1.getX() + exitPortalPos2.getX()) / 2.0;
        double y = (exitPortalPos1.getY() + exitPortalPos2.getY()) / 2.0;
        double z = (exitPortalPos1.getZ() + exitPortalPos2.getZ()) / 2.0;
        return new Location(exitPortalPos1.getWorld(), x, y, z);
    }

    private void showExitPortalToSurvivors() {
        if (exitPortalPos1 == null || exitPortalPos2 == null) {
            Bukkit.broadcastMessage(ChatColor.RED + "Exit portal not set! Use /dbd setexitportalpos1 and /dbd setexitportalpos2");
            plugin.getLogger().warning("Exit portal positions not set!");
            return;
        }

        plugin.getLogger().info("Showing exit portal between: " + exitPortalPos1.toString() + " and " + exitPortalPos2.toString());
        createExitPortalHologram();
        startExitPortalParticles();

        Bukkit.broadcastMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "All generators repaired!");
        Bukkit.broadcastMessage(ChatColor.YELLOW + "Exit portal is now open! Survivors: Escape to win!");

        for (UUID uuid : survivors) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.5f);
                p.playSound(p.getLocation(), Sound.BLOCK_END_PORTAL_SPAWN, 1.0f, 1.0f);
                p.sendMessage(ChatColor.GOLD + "Look for the glowing portal particles!");
            }
        }
    }

    private void startExitPortalParticles() {
        if (exitPortalPos1 == null || exitPortalPos2 == null) return;

        plugin.getLogger().info("Starting exit portal particles between: " + exitPortalPos1.toString() + " and " + exitPortalPos2.toString());

        exitPortalTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    plugin.getLogger().info("Stopping portal particles - game not running");
                    cancel();
                    return;
                }

                if (exitPortalPos1 == null || exitPortalPos2 == null) {
                    plugin.getLogger().warning("Exit portal positions became null!");
                    cancel();
                    return;
                }

                World world = exitPortalPos1.getWorld();
                if (world == null) return;

                double centerX = (exitPortalPos1.getX() + exitPortalPos2.getX()) / 2;
                double centerY = (exitPortalPos1.getY() + exitPortalPos2.getY()) / 2;
                double centerZ = (exitPortalPos1.getZ() + exitPortalPos2.getZ()) / 2;
                Location center = new Location(world, centerX, centerY, centerZ);

                boolean hasNearbyPlayer = !world.getNearbyPlayers(center, 32).isEmpty();
                if (!hasNearbyPlayer) return;

                double minX = Math.min(exitPortalPos1.getX(), exitPortalPos2.getX());
                double maxX = Math.max(exitPortalPos1.getX(), exitPortalPos2.getX());
                double minY = Math.min(exitPortalPos1.getY(), exitPortalPos2.getY());
                double maxY = Math.max(exitPortalPos1.getY(), exitPortalPos2.getY());
                double minZ = Math.min(exitPortalPos1.getZ(), exitPortalPos2.getZ());
                double maxZ = Math.max(exitPortalPos1.getZ(), exitPortalPos2.getZ());

                double spacing = 0.25;

                for (double x = minX; x <= maxX; x += spacing) {
                    world.spawnParticle(Particle.PORTAL, new Location(world, x, minY, minZ), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, x, maxY, maxZ), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, x, minY, maxZ), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, x, maxY, minZ), 3);
                }

                for (double y = minY; y <= maxY; y += spacing) {
                    world.spawnParticle(Particle.PORTAL, new Location(world, minX, y, minZ), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, minX, y, maxZ), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, maxX, y, minZ), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, maxX, y, maxZ), 3);
                }

                for (double z = minZ; z <= maxZ; z += spacing) {
                    world.spawnParticle(Particle.PORTAL, new Location(world, minX, minY, z), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, minX, maxY, z), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, maxX, minY, z), 3);
                    world.spawnParticle(Particle.PORTAL, new Location(world, maxX, maxY, z), 3);
                }

                for (int i = 0; i < 30; i++) {
                    double offsetX = (Math.random() - 0.5) * (maxX - minX);
                    double offsetY = (Math.random() - 0.5) * (maxY - minY);
                    double offsetZ = (Math.random() - 0.5) * (maxZ - minZ);
                    Location particleLoc = new Location(world, centerX + offsetX, centerY + offsetY, centerZ + offsetZ);
                    world.spawnParticle(Particle.PORTAL, particleLoc, 2);
                }

                checkPlayersNearPortal();
            }
        }.runTaskTimer(plugin, 0L, 5L);
    }

    private void checkPlayersNearPortal() {
        if (exitPortalPos1 == null || exitPortalPos2 == null) return;

        double minX = Math.min(exitPortalPos1.getBlockX(), exitPortalPos2.getBlockX());
        double maxX = Math.max(exitPortalPos1.getBlockX(), exitPortalPos2.getBlockX()) + 1;
        double minY = Math.min(exitPortalPos1.getBlockY(), exitPortalPos2.getBlockY());
        double maxY = Math.max(exitPortalPos1.getBlockY(), exitPortalPos2.getBlockY()) + 1;
        double minZ = Math.min(exitPortalPos1.getBlockZ(), exitPortalPos2.getBlockZ());
        double maxZ = Math.max(exitPortalPos1.getBlockZ(), exitPortalPos2.getBlockZ()) + 1;

        for (UUID uuid : new HashSet<>(survivors)) {
            if (escapedPlayers.contains(uuid)) continue;
            if (downedPlayers.containsKey(uuid)) continue;

            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;

            Location loc = p.getLocation();
            if (!loc.getWorld().equals(exitPortalPos1.getWorld())) continue;

            if (loc.getX() >= minX && loc.getX() < maxX &&
                loc.getY() >= minY && loc.getY() < maxY &&
                loc.getZ() >= minZ && loc.getZ() < maxZ) {
                handleExitPortalEntry(p);
            }
        }
    }

    public void start(CommandSender sender) {
        if (state == GameState.RUNNING) {
            if (sender != null) sender.sendMessage(ChatColor.RED + "Game already running");
            return;
        }
        if (gameStart == null) {
            if (sender != null) sender.sendMessage(ChatColor.RED + "Set game start location first");
            return;
        }

        cancelAutoStart();

        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.removeIf(p -> spectators.contains(p.getUniqueId()));

        if (players.size() < minPlayers) {
            if (sender != null) sender.sendMessage(ChatColor.RED + "Need at least " + minPlayers + " players");
            return;
        }

        state = GameState.RUNNING;
        killer = null;
        survivors.clear();
        downedPlayers.clear();
        revivers.clear();
        reviveStartTimes.clear();
        spectators.clear();
        playersWorkingOnGen.clear();
        genStartTimes.clear();
        escapedPlayers.clear();
        killerFrozen = true;

        for (GeneratorState gen : generators.values()) {
            gen.progress = 0.0;
            gen.completed = false;
        }
        updateGeneratorBlocks();

        Collections.shuffle(players);
        Player killerPlayer = players.get(0);
        killer = killerPlayer.getUniqueId();

        for (int i = 1; i < players.size(); i++) {
            survivors.add(players.get(i).getUniqueId());
        }

        for (Player p : players) {
            p.teleport(gameStart);
            p.setGameMode(GameMode.ADVENTURE);
            p.getInventory().clear();
            p.setHealth(20);
            p.setFoodLevel(20);

            // Set night time for darkness (no blindness - too heavy)
            p.setPlayerTime(18000, false);

            if (hideNameTags && hideTeam != null) {
                hideTeam.addEntry(p.getName());
            }
        }

        killerPlayer.getInventory().addItem(new ItemStack(Material.IRON_SWORD));
        killerPlayer.sendMessage(ChatColor.RED + "You are the KILLER! Hunt down the survivors!");
        killerPlayer.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS, killerFreezeTime * 20, 255, false, false));
        killerPlayer.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST, killerFreezeTime * 20, 200, false, false));
        killerPlayer.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.BLINDNESS, killerFreezeTime * 20, 0, false, false));
        killerPlayer.sendMessage(ChatColor.GRAY + "You are frozen for " + killerFreezeTime + " seconds! Survivors are hiding...");

        // Hide killer nametag too
        if (hideNameTags && hideTeam != null) {
            hideTeam.addEntry(killerPlayer.getName());
        }

        new BukkitRunnable() {
            int timeLeft = killerFreezeTime;

            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    cancel();
                    return;
                }

                if (timeLeft <= 0) {
                    killerFrozen = false;

                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendMessage("");
                        p.sendMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + "THE KILLER IS FREE! RUN!");
                        p.sendMessage("");

                        if (survivors.contains(p.getUniqueId())) {
                            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.8f);
                        } else if (killer != null && p.getUniqueId().equals(killer)) {
                            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.8f, 1.2f);
                        }
                    }

                    cancel();
                    return;
                }

                // Send chat message to everyone showing countdown
                String countdownMessage = ChatColor.YELLOW + "Killer released in " + ChatColor.GOLD + timeLeft + ChatColor.YELLOW + (timeLeft == 1 ? " second" : " seconds");

                Player kp = Bukkit.getPlayer(killer);
                if (kp != null) {
                    kp.sendMessage(countdownMessage);
                    kp.playSound(kp.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.0f);
                }

                for (UUID survivorId : survivors) {
                    Player survivor = Bukkit.getPlayer(survivorId);
                    if (survivor != null) {
                        survivor.sendMessage(countdownMessage);
                        survivor.playSound(survivor.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.3f, 1.2f);
                    }
                }

                timeLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        for (UUID uuid : survivors) {
            Player survivor = Bukkit.getPlayer(uuid);
            if (survivor != null) {
                survivor.sendMessage(ChatColor.AQUA + "You are a SURVIVOR! Avoid the killer!");
                survivor.sendMessage(ChatColor.GREEN + "The killer is frozen for " + killerFreezeTime + " seconds. Hide quickly!");
            }
        }

        Bukkit.broadcastMessage(ChatColor.GOLD + "Dead by Daylight started!");
        Bukkit.broadcastMessage(ChatColor.YELLOW + "1 Killer vs " + survivors.size() + " Survivors");
        Bukkit.broadcastMessage(ChatColor.YELLOW + "Survivors: Survive for " + gameTimeMinutes + " minutes to win!");

        setupHealthObjective();
        updateGeneratorHologramVisibility();
        gameStartTime = System.currentTimeMillis();
        updateTablist();
        startActionBar();
        startTablistUpdater();
        startGameTimer();
        startMedkitSpawner();
        startHPEnforcer();
        startGeneratorDecay();

        for (UUID uuid : survivors) {
            survivorHealth.put(uuid, survivorMaxHealth);
        }
    }

    public void stop(CommandSender sender) {
        if (state != GameState.RUNNING && state != GameState.COUNTDOWN) {
            sender.sendMessage(ChatColor.RED + "No game running");
            return;
        }
        cancelAutoStart();
        endGame(ChatColor.YELLOW + "Game stopped by admin");
    }

    private void checkAutoStart() {
        if (state != GameState.LOBBY || isCountingDown) return;

        int online = (int) Bukkit.getOnlinePlayers().stream()
            .filter(p -> !spectators.contains(p.getUniqueId()))
            .count();

        if (online >= minPlayers && !isCountingDown) {
            startAutoStartCountdown();
        }
    }

    private void startAutoStartCountdown() {
        if (gameStart == null) return;

        isCountingDown = true;
        state = GameState.COUNTDOWN;

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage("");
            p.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "GAME STARTING IN 60 SECONDS!");
            p.sendMessage(ChatColor.GRAY + "Get ready...");
            p.sendMessage("");
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f);
        }

        autoStartTask = new BukkitRunnable() {
            int timeLeft = 60;

            @Override
            public void run() {
                int online = (int) Bukkit.getOnlinePlayers().stream()
                    .filter(p -> !spectators.contains(p.getUniqueId()))
                    .count();

                if (online < minPlayers) {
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
        if (autoStartTask != null && !autoStartTask.isCancelled()) {
            autoStartTask.cancel();
            autoStartTask = null;
        }
        isCountingDown = false;
        if (state == GameState.COUNTDOWN) {
            state = GameState.LOBBY;
        }
    }

    private void endGame(String reason) {
        state = GameState.ENDED;

        if (gameTask != null) {
            gameTask.cancel();
            gameTask = null;
        }
        if (actionBarTask != null) {
            actionBarTask.cancel();
            actionBarTask = null;
        }
        if (tablistTask != null) {
            tablistTask.cancel();
            tablistTask = null;
        }
        if (exitPortalTask != null) {
            exitPortalTask.cancel();
            exitPortalTask = null;
        }
        if (medkitSpawnTask != null) {
            medkitSpawnTask.cancel();
            medkitSpawnTask = null;
        }
        if (hpEnforcerTask != null) {
            hpEnforcerTask.cancel();
            hpEnforcerTask = null;
        }
        cancelAutoStart();

        for (BossBar bossBar : playerBossBars.values()) {
            if (bossBar != null) {
                bossBar.removeAll();
            }
        }
        playerBossBars.clear();

        clearAllMedkits();

        if (exitPortalHologram != null && !exitPortalHologram.isDead()) {
            exitPortalHologram.remove();
            exitPortalHologram = null;
        }

        for (ArmorStand hologram : repairHolograms.values()) {
            if (hologram != null && !hologram.isDead()) {
                hologram.remove();
            }
        }
        repairHolograms.clear();

        for (ArmorStand hologram : reviveHolograms.values()) {
            if (hologram != null && !hologram.isDead()) {
                hologram.remove();
            }
        }
        reviveHolograms.clear();

        for (ArmorStand hologram : healthHolograms.values()) {
            if (hologram != null && !hologram.isDead()) {
                hologram.remove();
            }
        }
        healthHolograms.clear();

        for (GeneratorState gen : generators.values()) {
            gen.progress = 0.0;
            gen.completed = false;
        }

        for (Map.Entry<Location, ArmorStand> entry : generatorHolograms.entrySet()) {
            ArmorStand hologram = entry.getValue();
            if (hologram != null && !hologram.isDead()) {
                hologram.setCustomName(ChatColor.AQUA + "" + ChatColor.BOLD + "GENERATOR");
            }
        }

        playersOnGenerator.clear();
        playersWorkingOnGen.clear();
        genStartTimes.clear();
        generatorLastWorkedOn.clear();

        // Cleanup carrying system
        for (UUID carrierUUID : new HashSet<>(carryingPlayers.keySet())) {
            Player carrier = Bukkit.getPlayer(carrierUUID);
            if (carrier != null) {
                carrier.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
                carrier.eject(); // Eject any passengers
            }
        }
        carryingPlayers.clear();
        beingCarried.clear();

        Bukkit.broadcastMessage(reason);

        // Close all inventories first to prevent taking items from spectator menu
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory() != null) {
                p.closeInventory();
            }
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            ScoreboardManager manager = Bukkit.getScoreboardManager();
            if (manager != null) {
                p.setScoreboard(manager.getMainScoreboard());
            }

            p.setGameMode(GameMode.ADVENTURE);
            p.getInventory().clear();
            p.setHealth(20);
            p.setFoodLevel(20);
            p.setAllowFlight(false);
            p.setFlying(false);
            p.setInvulnerable(false);
            p.setCollidable(true);

            // Reset pose
            p.setPose(org.bukkit.entity.Pose.STANDING, true);

            p.setWalkSpeed(0.2f);
            p.setFlySpeed(0.1f);

            p.getActivePotionEffects().forEach(effect -> p.removePotionEffect(effect.getType()));

            if (hideTeam != null) {
                hideTeam.removeEntry(p.getName());
            }

            p.setPlayerListName(ChatColor.YELLOW + p.getName());

            if (spawn != null) {
                p.teleport(spawn);
            }
        }

        killer = null;
        survivors.clear();
        downedPlayers.clear();
        revivers.clear();
        reviveStartTimes.clear();
        spectators.clear();
        invulnerablePlayers.clear();
        hitSurvivors.clear();
        escapedPlayers.clear();
        survivorHealth.clear();
        killerHitCooldowns.clear();
        lastHitTime.clear();

        // Cancel all hide HP tasks
        for (BukkitTask task : hideHPTasks.values()) {
            if (task != null) {
                task.cancel();
            }
        }
        hideHPTasks.clear();

        state = GameState.LOBBY;
    }

    private void startGameTimer() {
        gameTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    cancel();
                    return;
                }

                long elapsed = (System.currentTimeMillis() - gameStartTime) / 1000;
                long remaining = (gameTimeMinutes * 60) - elapsed;

                if (remaining <= 0) {
                    endGame(ChatColor.GREEN + "SURVIVORS WIN! They survived the time limit!");
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void startHPEnforcer() {
        hpEnforcerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    cancel();
                    return;
                }

                long currentTime = System.currentTimeMillis();
                for (UUID survivorId : new HashSet<>(survivors)) {
                    long lastHit = lastHitTime.getOrDefault(survivorId, 0L);
                    long timeSinceHit = currentTime - lastHit;
                    
                    // If more than 3 seconds since last hit, ensure they're hidden
                    if (timeSinceHit > HP_VISIBILITY_MS) {
                        if (hitSurvivors.contains(survivorId)) {
                            hitSurvivors.remove(survivorId);
                            hideHealthDisplay(survivorId);
                            updateKillerScoreboard();
                            
                            Player survivor = Bukkit.getPlayer(survivorId);
                            if (survivor != null) {
                                plugin.getLogger().info("[HP-ENFORCER] Forcefully hiding " + survivor.getName() + " (not hit for " + (timeSinceHit/1000.0) + "s)");
                            }
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L); // Run every second
    }

    private void startGeneratorDecay() {
        generatorDecayTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    cancel();
                    return;
                }

                long currentTime = System.currentTimeMillis();

                for (Map.Entry<Location, GeneratorState> entry : generators.entrySet()) {
                    Location genLoc = entry.getKey();
                    GeneratorState gen = entry.getValue();

                    // Skip completed generators
                    if (gen.completed) continue;

                    // Skip generators currently being worked on
                    Set<UUID> workingPlayers = playersOnGenerator.get(genLoc);
                    if (workingPlayers != null && !workingPlayers.isEmpty()) continue;

                    // Check if generator has been abandoned (no one worked on it for 3 seconds)
                    Long lastWorked = generatorLastWorkedOn.get(genLoc);
                    if (lastWorked == null) continue; // Never been worked on

                    long timeSinceLastWork = currentTime - lastWorked;
                    if (timeSinceLastWork < 3000) continue; // Give 3 seconds grace period

                    // Decay the generator progress
                    if (gen.progress > 0) {
                        // Decay rate: loses 10% per second (takes 10 seconds to fully decay)
                        double decayAmount = 0.10;
                        gen.progress = Math.max(0.0, gen.progress - decayAmount);

                        // Update hologram to show decay
                        updateGeneratorHologramVisibility();

                        // Visual feedback - smoke particles when decaying
                        if (gen.progress > 0 && gen.progress % 0.2 < 0.11) { // Every ~20% decay
                            genLoc.getWorld().spawnParticle(Particle.SMOKE,
                                genLoc.clone().add(0.5, 1, 0.5), 5, 0.3, 0.3, 0.3, 0.02);
                        }

                        // If fully decayed, remove from tracking
                        if (gen.progress <= 0) {
                            generatorLastWorkedOn.remove(genLoc);
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L); // Run every second (1 second = 20 ticks)
    }

    private void startMedkitSpawner() {
        if (arenaCorner1 == null || arenaCorner2 == null) {
            plugin.getLogger().warning("Arena corners not set - medkits will not spawn");
            return;
        }

        spawnInitialMedkits();

        medkitSpawnTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    cancel();
                    return;
                }

                if (medkitStands.size() < maxMedkitsInMap) {
                    spawnMedkit();
                }
            }
        }.runTaskTimer(plugin, medkitSpawnInterval * 20L, medkitSpawnInterval * 20L);
    }

    private void spawnInitialMedkits() {
        int initialCount = Math.min(3, maxMedkitsInMap);
        for (int i = 0; i < initialCount; i++) {
            spawnMedkit();
        }
    }

    private void spawnMedkit() {
        if (arenaCorner1 == null || arenaCorner2 == null) return;
        if (!arenaCorner1.getWorld().equals(arenaCorner2.getWorld())) return;

        World world = arenaCorner1.getWorld();
        double minX = Math.min(arenaCorner1.getX(), arenaCorner2.getX());
        double maxX = Math.max(arenaCorner1.getX(), arenaCorner2.getX());
        double minY = Math.min(arenaCorner1.getY(), arenaCorner2.getY());
        double maxY = Math.max(arenaCorner1.getY(), arenaCorner2.getY());
        double minZ = Math.min(arenaCorner1.getZ(), arenaCorner2.getZ());
        double maxZ = Math.max(arenaCorner1.getZ(), arenaCorner2.getZ());

        int attempts = 0;
        while (attempts < 20) {
            double x = minX + Math.random() * (maxX - minX);
            double z = minZ + Math.random() * (maxZ - minZ);
            double y = minY;

            for (double checkY = minY; checkY <= maxY; checkY++) {
                Location checkLoc = new Location(world, x, checkY, z);
                if (checkLoc.getBlock().getType().isSolid()) {
                    y = checkY + 1;
                }
            }

            Location spawnLoc = new Location(world, x, y, z);

            if (spawnLoc.getBlock().getType() == Material.AIR) {
                ArmorStand stand = (ArmorStand) world.spawnEntity(spawnLoc, EntityType.ARMOR_STAND);
                stand.setVisible(false);
                stand.setGravity(false);
                stand.setInvulnerable(true);
                stand.setCustomName(ChatColor.GREEN + "" + ChatColor.BOLD + "MEDKIT");
                stand.setCustomNameVisible(true);
                stand.setMarker(true);

                ItemStack medkit = new ItemStack(Material.GOLDEN_APPLE);
                stand.getEquipment().setHelmet(medkit);

                medkitStands.put(spawnLoc, stand);

                world.spawnParticle(Particle.HAPPY_VILLAGER, spawnLoc.clone().add(0, 0.5, 0), 10, 0.3, 0.3, 0.3, 0);
                break;
            }
            attempts++;
        }
    }

    private void removeMedkit(Location location) {
        ArmorStand stand = medkitStands.remove(location);
        if (stand != null && !stand.isDead()) {
            stand.getWorld().spawnParticle(Particle.HEART, stand.getLocation(), 5, 0.2, 0.2, 0.2, 0);
            stand.remove();
        }
    }

    private void clearAllMedkits() {
        for (ArmorStand stand : medkitStands.values()) {
            if (stand != null && !stand.isDead()) {
                stand.remove();
            }
        }
        medkitStands.clear();
    }

    public void handleMedkitPickup(Player player) {
        if (state != GameState.RUNNING) return;
        if (!survivors.contains(player.getUniqueId())) return;

        Location nearestMedkit = null;
        double nearestDistance = 2.0;

        for (Location medkitLoc : new HashSet<>(medkitStands.keySet())) {
            double distance = player.getLocation().distance(medkitLoc);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearestMedkit = medkitLoc;
            }
        }

        if (nearestMedkit != null) {
            ItemStack medkit = new ItemStack(Material.GOLDEN_APPLE);
            org.bukkit.inventory.meta.ItemMeta meta = medkit.getItemMeta();
            if (meta != null) {
            meta.setDisplayName(ChatColor.GREEN + "" + ChatColor.BOLD + "MEDKIT");
            meta.setLore(Arrays.asList(
                ChatColor.GRAY + "Right-click and hold SHIFT to heal",
                ChatColor.YELLOW + "Takes 4 seconds to use",
                ChatColor.RED + "Use when bleeding!"
            ));
                medkit.setItemMeta(meta);
            }

            player.getInventory().addItem(medkit);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.0f);
            player.sendMessage(ChatColor.GREEN + "You picked up a medkit! Right-click and hold SHIFT to heal.");
            removeMedkit(nearestMedkit);
        }
    }

    public void handleMedkitUse(Player player) {
        if (state != GameState.RUNNING) return;
        if (!survivors.contains(player.getUniqueId())) return;

        UUID uuid = player.getUniqueId();

        // Check if holding a medkit FIRST
        ItemStack heldItem = player.getInventory().getItemInMainHand();
        if (heldItem.getType() != Material.GOLDEN_APPLE ||
            !heldItem.hasItemMeta() ||
            !heldItem.getItemMeta().hasDisplayName() ||
            !heldItem.getItemMeta().getDisplayName().contains("MEDKIT")) {
            return; // Not holding a medkit, silently return
        }

        // Check if already using medkit
        if (medkitUseStart.containsKey(uuid)) {
            player.sendMessage(ChatColor.RED + "You are already using a medkit!");
            return;
        }

        // Check health
        Integer health = survivorHealth.getOrDefault(uuid, survivorMaxHealth);

        if (health >= survivorMaxHealth) {
            player.sendMessage(ChatColor.RED + "You are already at full health!");
            return;
        }

        // Now we know they're holding a medkit and need healing
        // Start medkit usage
        medkitUseStart.put(uuid, System.currentTimeMillis());
        player.sendMessage(ChatColor.YELLOW + "Using medkit... Hold SHIFT!");

        BukkitTask healingTask = new BukkitRunnable() {
                int ticksPassed = 0;
                final int totalTicks = MEDKIT_USE_TIME_SECONDS * 20; // 4 seconds = 80 ticks

                @Override
                public void run() {
                    // Check if player still exists and is in game
                    if (!medkitUseStart.containsKey(uuid) || state != GameState.RUNNING) {
                        cancel();
                        medkitUseTasks.remove(uuid);
                        return;
                    }

                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline()) {
                        medkitUseStart.remove(uuid);
                        medkitUseTasks.remove(uuid);
                        cancel();
                        return;
                    }

                    // Check if player stopped sneaking
                    if (!p.isSneaking()) {
                        p.sendMessage(ChatColor.RED + "Medkit usage cancelled! You stopped sneaking!");
                        medkitUseStart.remove(uuid);
                        medkitUseTasks.remove(uuid);
                        cancel();
                        return;
                    }

                    ticksPassed++;

                    // Visual feedback every 10 ticks (0.5 seconds)
                    if (ticksPassed % 10 == 0) {
                        p.spawnParticle(Particle.HEART, p.getLocation().add(0, 2, 0), 2, 0.3, 0.3, 0.3, 0);
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 0.3f, 1.5f);
                    }

                    // Progress bar in action bar
                    double progress = (double) ticksPassed / totalTicks;
                    int percentage = (int) (progress * 100);
                    int filled = (int) (progress * 20);

                    String bar = ChatColor.GREEN + "[";
                    for (int i = 0; i < 20; i++) {
                        bar += (i < filled) ? "█" : "░";
                    }
                    bar += "] " + ChatColor.YELLOW + percentage + "%";
                    p.sendActionBar(bar);

                    // Complete healing
                    if (ticksPassed >= totalTicks) {
                        Integer currentHealth = survivorHealth.getOrDefault(uuid, survivorMaxHealth);
                        survivorHealth.put(uuid, currentHealth + 1);

                        // Remove one medkit from inventory
                        ItemStack medkitItem = p.getInventory().getItemInMainHand();
                        medkitItem.setAmount(medkitItem.getAmount() - 1);

                        int newHealth = survivorHealth.get(uuid);
                        updateHealthDisplay(p, newHealth);

                        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
                        p.spawnParticle(Particle.TOTEM_OF_UNDYING, p.getLocation().add(0, 1, 0), 20, 0.5, 0.5, 0.5, 0.1);

                        if (newHealth >= survivorMaxHealth) {
                            p.sendMessage(ChatColor.GREEN + "Fully healed! Health: " + survivorMaxHealth + "/" + survivorMaxHealth);
                            p.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
                            p.removePotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST);
                        } else {
                            p.sendMessage(ChatColor.YELLOW + "+ Healing complete! Health: " + newHealth + "/" + survivorMaxHealth);
                            applySurvivorEffects(p, newHealth);
                        }

                        medkitUseStart.remove(uuid);
                        medkitUseTasks.remove(uuid);
                        cancel();
                    }
                }
            }.runTaskTimer(plugin, 0L, 1L);

            medkitUseTasks.put(uuid, healingTask);
    }

    // Cancel medkit usage if player takes damage or moves
    public void cancelMedkitUse(UUID uuid) {
        if (medkitUseStart.containsKey(uuid)) {
            medkitUseStart.remove(uuid);
            BukkitTask task = medkitUseTasks.remove(uuid);
            if (task != null) {
                task.cancel();
            }
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.sendMessage(ChatColor.RED + "Medkit usage interrupted!");
            }
        }
    }

    private void applySurvivorEffects(Player player, int health) {
        player.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
        player.removePotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST);

        if (health <= 2) {
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(
                org.bukkit.potion.PotionEffectType.SLOWNESS, Integer.MAX_VALUE, 0, false, false, false));
        }
    }

    private void updateHealthDisplay(Player player, int health) {
        UUID victimId = player.getUniqueId();

        // Only show health to killer if recently hit
        Player killerPlayer = Bukkit.getPlayer(killer);
        if (killerPlayer != null) {
            Scoreboard killerScoreboard = killerPlayer.getScoreboard();
            if (killerScoreboard != null) {
                org.bukkit.scoreboard.Objective healthObj = killerScoreboard.getObjective("dbd_health");
                if (healthObj != null) {
                    // Only show if killer recently hit this survivor
                    if (hitSurvivors.contains(victimId)) {
                        healthObj.getScore(player.getName()).setScore(health);

                        // Remove from hidden team to show nametag
                        Team hiddenTeam = killerScoreboard.getTeam("hidden_survivors");
                        if (hiddenTeam != null && hiddenTeam.hasEntry(player.getName())) {
                            hiddenTeam.removeEntry(player.getName());
                        }
                    }
                }
            }
        }

        // Show to other survivors
        for (UUID sId : survivors) {
            if (sId.equals(victimId)) continue; // Skip the victim themselves

            Player survivor = Bukkit.getPlayer(sId);
            if (survivor != null) {
                Scoreboard scoreboard = survivor.getScoreboard();
                if (scoreboard != null) {
                    org.bukkit.scoreboard.Objective healthObj = scoreboard.getObjective("dbd_health");
                    if (healthObj != null) {
                        healthObj.getScore(player.getName()).setScore(health);
                    }
                }
            }
        }
    }

    private void hideHealthDisplay(UUID survivorId) {
        Player survivor = Bukkit.getPlayer(survivorId);
        if (survivor == null) return;

        // Hide from killer's scoreboard
        Player killerPlayer = Bukkit.getPlayer(killer);
        if (killerPlayer == null) return;

        Scoreboard killerScoreboard = killerPlayer.getScoreboard();
        if (killerScoreboard == null) return;

        // Reset the HP score
        org.bukkit.scoreboard.Objective healthObj = killerScoreboard.getObjective("dbd_health");
        if (healthObj != null) {
            killerScoreboard.resetScores(survivor.getName());
        }

        // Add survivor to hidden team to hide nametag
        Team hiddenTeam = killerScoreboard.getTeam("hidden_survivors");
        if (hiddenTeam == null) {
            hiddenTeam = killerScoreboard.registerNewTeam("hidden_survivors");
            hiddenTeam.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        }

        if (!hiddenTeam.hasEntry(survivor.getName())) {
            hiddenTeam.addEntry(survivor.getName());
        }
    }

    private void startActionBar() {
        actionBarTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    cancel();
                    return;
                }

                long elapsed = (System.currentTimeMillis() - gameStartTime) / 1000;
                long remaining = (gameTimeMinutes * 60) - elapsed;
                int minutes = (int) (remaining / 60);
                int seconds = (int) (remaining % 60);

                int aliveSurvivors = 0;
                int downedSurvivors = 0;
                for (UUID uuid : survivors) {
                    if (downedPlayers.containsKey(uuid)) {
                        downedSurvivors++;
                    } else {
                        aliveSurvivors++;
                    }
                }

                int completedGens = 0;
                for (GeneratorState gen : generators.values()) {
                    if (gen.completed) completedGens++;
                }

                for (Player p : Bukkit.getOnlinePlayers()) {
                    String bar = ChatColor.YELLOW + String.format("Time: %d:%02d ", minutes, seconds);
                    bar += ChatColor.GREEN + "Alive: " + aliveSurvivors + " ";
                    bar += ChatColor.RED + "Downed: " + downedSurvivors + " ";
                    bar += ChatColor.AQUA + "Gens: " + completedGens + "/" + generators.size();
                    p.sendActionBar(bar);
                }

                updateHealthHolograms();
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    private void updateHealthHolograms() {
        // Health is now displayed automatically by the scoreboard health objective
        // No need for armor stands anymore - the health shows below player names
    }

    private void removeHealthHologram(UUID playerId) {
        ArmorStand hologram = healthHolograms.remove(playerId);
        if (hologram != null && !hologram.isDead()) {
            hologram.remove();
        }
    }

    private void startTablistUpdater() {
        // Disabled - PlaceholderAPI handles name formatting via %event_playername%
        // No need to constantly update tab list names
    }

    private void updateTablist() {
        // Disabled - PlaceholderAPI handles name formatting via %event_playername%
        // Tab list plugins will use the placeholder automatically
    }

    public boolean handleDamage(Player damager, Player victim) {
        // If game is not running, don't handle damage
        if (state != GameState.RUNNING) {
            return false;
        }

        // If damager is not the killer, don't handle damage
        if (!damager.getUniqueId().equals(killer)) {
            return false;
        }

        if (killerFrozen) {
            damager.sendMessage(ChatColor.RED + "You are still frozen! Wait for the countdown to end.");
            return true;
        }

        // If victim is not a survivor, don't handle damage
        if (!survivors.contains(victim.getUniqueId())) {
            return false;
        }

        // If victim is already downed, don't handle damage
        if (downedPlayers.containsKey(victim.getUniqueId())) {
            return true;
        }

        // Cancel medkit usage if victim was using one
        cancelMedkitUse(victim.getUniqueId());

        // Check killer hit cooldown
        UUID killerId = damager.getUniqueId();
        if (killerHitCooldowns.containsKey(killerId)) {
            long timeLeft = hitCooldownMs - (System.currentTimeMillis() - killerHitCooldowns.get(killerId));
            if (timeLeft > 0) {
                damager.sendMessage(ChatColor.RED + "Cooldown! Wait " + String.format("%.1f", timeLeft / 1000.0) + "s");
                return true;
            } else {
                killerHitCooldowns.remove(killerId);
            }
        }

        // Check invulnerability (revived players are protected for 3 seconds)
        if (invulnerablePlayers.containsKey(victim.getUniqueId())) {
            long invulnStart = invulnerablePlayers.get(victim.getUniqueId());
            long elapsed = System.currentTimeMillis() - invulnStart;
            long timeLeft = 3000 - elapsed;

            if (timeLeft > 0) {
                damager.sendMessage(ChatColor.YELLOW + victim.getName() + " is invulnerable! " + String.format("%.1f", timeLeft / 1000.0) + "s remaining");
                damager.playSound(damager.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 0.5f);
                return true; // Cancel damage
            } else {
                // Invulnerability expired, remove it
                invulnerablePlayers.remove(victim.getUniqueId());
            }
        }

        if (damager.getInventory().getItemInMainHand().getType() == Material.IRON_SWORD) {
            float attackCooldown = damager.getAttackCooldown();
            if (attackCooldown < 0.9f) {
                return true;
            }

            // Apply hit cooldown
            killerHitCooldowns.put(killerId, System.currentTimeMillis());
            damager.addPotionEffect(new org.bukkit.potion.PotionEffect(
                org.bukkit.potion.PotionEffectType.MINING_FATIGUE, 40, 6, false, false, true));

            // Remove cooldown after 2 seconds
            new BukkitRunnable() {
                @Override
                public void run() {
                    killerHitCooldowns.remove(killerId);
                    if (damager.isOnline() && state == GameState.RUNNING) {
                        damager.removePotionEffect(org.bukkit.potion.PotionEffectType.MINING_FATIGUE);
                    }
                }
            }.runTaskLater(plugin, 40L);

            hitSurvivors.add(victim.getUniqueId());
            updateKillerScoreboard();

            UUID victimId = victim.getUniqueId();

            // Track hit time for HP visibility
            lastHitTime.put(victimId, System.currentTimeMillis());

            // Cancel existing hide task if any
            BukkitTask existingTask = hideHPTasks.remove(victimId);
            if (existingTask != null) {
                existingTask.cancel();
            }

            // Schedule hiding HP and name after 3 seconds
            BukkitTask hideTask = new BukkitRunnable() {
                @Override
                public void run() {
                    if (state == GameState.RUNNING) {
                        long timeSinceHit = System.currentTimeMillis() - lastHitTime.getOrDefault(victimId, 0L);
                        if (timeSinceHit >= HP_VISIBILITY_MS) {
                            hitSurvivors.remove(victimId);
                            hideHealthDisplay(victimId);
                            updateKillerScoreboard();

                            // Debug logging
                            Player survivor = Bukkit.getPlayer(victimId);
                            if (survivor != null) {
                                plugin.getLogger().info("[HP-HIDE] Hiding HP/name for " + survivor.getName() + " after 3 seconds");
                            }
                        }
                    }
                    hideHPTasks.remove(victimId);
                }
            }.runTaskLater(plugin, 60L); // 3 seconds

            hideHPTasks.put(victimId, hideTask);

            int currentHealth = survivorHealth.getOrDefault(victimId, survivorMaxHealth);
            currentHealth--;
            survivorHealth.put(victimId, currentHealth);

            updateHealthDisplay(victim, currentHealth);

            victim.getWorld().spawnParticle(Particle.BLOCK, victim.getLocation().add(0, 1, 0), 20,
                0.3, 0.5, 0.3, Material.REDSTONE_BLOCK.createBlockData());
            victim.playSound(victim.getLocation(), Sound.ENTITY_PLAYER_HURT, 1.0f, 1.0f);

            if (currentHealth <= 0) {
                downPlayer(victim);
            } else {
                applySurvivorEffects(victim, currentHealth);
                victim.sendMessage(ChatColor.RED + "Hit by killer! Health: " + currentHealth + "/" + survivorMaxHealth);
                damager.sendMessage(ChatColor.GREEN + "Hit! Survivor health: " + currentHealth + "/" + survivorMaxHealth);
            }

            return true;
        }

        // If killer doesn't have sword or conditions not met, don't handle damage
        return false;
    }

    private void downPlayer(Player victim) {
        UUID victimUUID = victim.getUniqueId();

        if (downedPlayers.containsKey(victimUUID)) {
            killPlayer(victim);
            return;
        }

        // Cleanup carrying system - drop if being carried
        if (beingCarried.containsKey(victimUUID)) {
            UUID carrierUUID = beingCarried.remove(victimUUID);
            carryingPlayers.remove(carrierUUID);
            Player carrier = Bukkit.getPlayer(carrierUUID);
            if (carrier != null) {
                carrier.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
                carrier.eject();
                carrier.sendMessage(ChatColor.RED + victim.getName() + " was downed again!");
            }
        }
        // Can't be carrying someone if getting downed, but cleanup just in case
        if (carryingPlayers.containsKey(victimUUID)) {
            UUID downedUUID = carryingPlayers.remove(victimUUID);
            beingCarried.remove(downedUUID);
        }

        // Clear all existing effects first to prevent stacking
        for (org.bukkit.potion.PotionEffect effect : victim.getActivePotionEffects()) {
            victim.removePotionEffect(effect.getType());
        }

        downedPlayers.put(victimUUID, System.currentTimeMillis());

        victim.sendMessage("");
        victim.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "YOU'VE BEEN DOWNED!");
        victim.sendMessage(ChatColor.YELLOW + "Wait for a survivor to revive you!");
        victim.sendMessage("");
        victim.playSound(victim.getLocation(), Sound.ENTITY_PLAYER_DEATH, 1.0f, 0.7f);

        // Notify all players that someone was downed
        Set<UUID> survivorsCopy = new HashSet<>(survivors);
        UUID killerCopy = killer;
        List<Player> onlinePlayers = new ArrayList<>(Bukkit.getOnlinePlayers());

        for (Player p : onlinePlayers) {
            if (p.getUniqueId().equals(victim.getUniqueId())) continue;

            if (survivorsCopy.contains(p.getUniqueId())) {
                // Survivors get notification to help
                p.sendMessage("");
                p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + victim.getName() + " HAS BEEN DOWNED!");
                p.sendMessage(ChatColor.YELLOW + "Go help them before it's too late!");
                p.sendMessage("");
                p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1.0f, 0.8f);
            } else if (killerCopy != null && p.getUniqueId().equals(killerCopy)) {
                // Killer gets notification
                p.sendMessage("");
                p.sendMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + victim.getName() + " IS DOWN!");
                p.sendMessage("");
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_HURT, 0.8f, 1.5f);
            }
        }

        // Apply effects to completely freeze the player
        victim.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.GLOWING, Integer.MAX_VALUE, 0, false, false, false));
        victim.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS, Integer.MAX_VALUE, 255, false, false, false));
        victim.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.MINING_FATIGUE, Integer.MAX_VALUE, 255, false, false, false));
        victim.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST, Integer.MAX_VALUE, -10, false, false, false));
        victim.setWalkSpeed(0.0f);
        victim.setFlySpeed(0.0f);
        victim.setAllowFlight(false);
        victim.setFlying(false);

        updateTablist();

        // Check if there are any other alive survivors who can revive this player
        int aliveNotDownedSurvivors = 0;
        for (UUID survivorId : survivors) {
            if (!downedPlayers.containsKey(survivorId) && !spectators.contains(survivorId)) {
                aliveNotDownedSurvivors++;
            }
        }

        // If no alive survivors remain (all are downed/dead), end game
        if (aliveNotDownedSurvivors == 0) {
            // Kill all downed survivors
            for (UUID downedId : new HashSet<>(downedPlayers.keySet())) {
                Player downedPlayer = Bukkit.getPlayer(downedId);
                if (downedPlayer != null) {
                    killPlayer(downedPlayer);
                }
            }
            endGame(ChatColor.RED + "KILLER WINS! All survivors are down with no one to revive!");
            return;
        }

        // Use pose to lay down without swimming animation (prevents screen jumping)
        victim.setPose(org.bukkit.entity.Pose.SWIMMING, true);

        BukkitRunnable poseTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!downedPlayers.containsKey(victim.getUniqueId()) || state != GameState.RUNNING) {
                    cancel();
                    return;
                }
                // Keep pose enforced
                if (victim.getPose() != org.bukkit.entity.Pose.SWIMMING) {
                    victim.setPose(org.bukkit.entity.Pose.SWIMMING, true);
                }
            }
        };
        poseTask.runTaskTimer(plugin, 0L, 5L); // Check every 5 ticks instead of 1

        new BukkitRunnable() {
            int timeLeft = downTime;

            @Override
            public void run() {
                if (state != GameState.RUNNING || !downedPlayers.containsKey(victim.getUniqueId())) {
                    poseTask.cancel();
                    cancel();
                    return;
                }

                if (timeLeft <= 0) {
                    poseTask.cancel();
                    killPlayer(victim);
                    cancel();
                    return;
                }

                // Send title to downed player
                victim.sendTitle(ChatColor.RED + "DOWNED", ChatColor.YELLOW + "" + timeLeft + " seconds left", 0, 25, 5);

                // Send countdown to all players at certain intervals
                if (timeLeft == 10 || timeLeft == 5 || timeLeft == 3) {
                    Set<UUID> survivorsCopy = new HashSet<>(survivors);
                    Map<UUID, Long> downedCopy = new HashMap<>(downedPlayers);
                    List<Player> onlinePlayers = new ArrayList<>(Bukkit.getOnlinePlayers());

                    for (Player p : onlinePlayers) {
                        if (p.getUniqueId().equals(victim.getUniqueId())) continue;

                        if (survivorsCopy.contains(p.getUniqueId()) && !downedCopy.containsKey(p.getUniqueId())) {
                            p.sendMessage(ChatColor.RED + victim.getName() + " has " + ChatColor.YELLOW + timeLeft + " seconds " + ChatColor.RED + "left!");
                            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 2.0f);
                        }
                    }
                }

                // Last 3 seconds - more urgent notifications
                if (timeLeft <= 3) {
                    Set<UUID> survivorsCopy = new HashSet<>(survivors);
                    Map<UUID, Long> downedCopy = new HashMap<>(downedPlayers);
                    List<Player> onlinePlayers = new ArrayList<>(Bukkit.getOnlinePlayers());

                    for (Player p : onlinePlayers) {
                        if (p.getUniqueId().equals(victim.getUniqueId())) continue;

                        if (survivorsCopy.contains(p.getUniqueId()) && !downedCopy.containsKey(p.getUniqueId())) {
                            p.sendActionBar(ChatColor.DARK_RED + victim.getName() + " - " + timeLeft + "s left!");
                        }
                    }
                }

                timeLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void checkAllSurvivorsDown() {
        if (state != GameState.RUNNING) return;

        int downedCount = downedPlayers.size();
        int aliveNotDownedNotEscaped = 0;

        for (UUID survivorId : survivors) {
            if (!downedPlayers.containsKey(survivorId) && !escapedPlayers.contains(survivorId) && !spectators.contains(survivorId)) {
                aliveNotDownedNotEscaped++;
            }
        }

        // End game if 2+ players are down and no other survivors are alive (not escaped)
        if (downedCount >= 2 && aliveNotDownedNotEscaped == 0 && !survivors.isEmpty()) {
            // Kill all downed survivors
            for (UUID survivorId : new HashSet<>(downedPlayers.keySet())) {
                Player downedPlayer = Bukkit.getPlayer(survivorId);
                if (downedPlayer != null) {
                    killPlayer(downedPlayer);
                }
            }

            endGame(ChatColor.RED + "KILLER WINS! All survivors are down!");
        }
    }

    private void killPlayer(Player victim) {
        UUID victimUUID = victim.getUniqueId();

        survivors.remove(victimUUID);
        downedPlayers.remove(victimUUID);
        spectators.add(victimUUID);

        // Cleanup carrying system
        if (carryingPlayers.containsKey(victimUUID)) {
            UUID downedUUID = carryingPlayers.remove(victimUUID);
            beingCarried.remove(downedUUID);
            victim.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
            victim.eject();
        }
        if (beingCarried.containsKey(victimUUID)) {
            UUID carrierUUID = beingCarried.remove(victimUUID);
            carryingPlayers.remove(carrierUUID);
            Player carrier = Bukkit.getPlayer(carrierUUID);
            if (carrier != null) {
                carrier.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
                carrier.eject();
                carrier.sendMessage(ChatColor.RED + victim.getName() + " was eliminated!");
            }
        }

        // Reset pose to standing
        victim.setPose(org.bukkit.entity.Pose.STANDING, true);

        // Remove ALL effects
        victim.removePotionEffect(org.bukkit.potion.PotionEffectType.GLOWING);
        victim.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
        victim.removePotionEffect(org.bukkit.potion.PotionEffectType.MINING_FATIGUE);
        victim.removePotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST);

        victim.setWalkSpeed(0.2f);
        victim.setFlySpeed(0.1f);

        // Set to ADVENTURE mode with invisibility and flying (like HS)
        victim.setGameMode(GameMode.ADVENTURE);
        victim.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
        victim.setAllowFlight(true);
        victim.setFlying(true);

        // Give spectator compass
        giveSpectatorCompass(victim);

        // Hide their name in tab list
        hideTeam.addEntry(victim.getName());

        victim.sendMessage("");
        victim.sendMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + "YOU ARE DEAD!");
        victim.sendMessage(ChatColor.GRAY + "You are now spectating invisibly");
        victim.sendMessage(ChatColor.GRAY + "Right-click compass to teleport to players");
        victim.sendMessage("");
        victim.playSound(victim.getLocation(), Sound.ENTITY_WITHER_DEATH, 0.8f, 0.8f);

        updateTablist();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getUniqueId().equals(victim.getUniqueId())) {
                p.sendMessage("");
                p.sendMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + victim.getName() + " HAS BEEN ELIMINATED!");
                p.sendMessage("");
                p.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.5f, 1.0f);
            }
        }

        Set<UUID> survivorsCopy = new HashSet<>(survivors);
        Map<UUID, Long> downedCopy = new HashMap<>(downedPlayers);
        int aliveCount = 0;
        for (UUID uuid : survivorsCopy) {
            if (!downedCopy.containsKey(uuid)) {
                aliveCount++;
            }
        }

        if (aliveCount == 0) {
            endGame(ChatColor.RED + "KILLER WINS! All survivors eliminated!");
        }
    }

    public void handleShift(Player shifter) {
        if (state != GameState.RUNNING) return;
        if (!survivors.contains(shifter.getUniqueId())) return;
        if (downedPlayers.containsKey(shifter.getUniqueId())) return;

        // Can't shift if carrying someone
        if (carryingPlayers.containsKey(shifter.getUniqueId())) {
            shifter.sendMessage(ChatColor.RED + "You can't do this while carrying someone!");
            return;
        }

        boolean foundDowned = false;
        Set<UUID> downedKeys = new HashSet<>(downedPlayers.keySet());
        for (UUID downedUuid : downedKeys) {
            Player downed = Bukkit.getPlayer(downedUuid);
            if (downed == null) continue;

            if (shifter.getLocation().distance(downed.getLocation()) <= 2.0) {
                // Check if downed player is being carried by someone else
                if (beingCarried.containsKey(downedUuid)) {
                    shifter.sendMessage(ChatColor.RED + downed.getName() + " is being carried! They need to be put down first.");
                    foundDowned = true;
                    break;
                }

                if (!revivers.containsKey(downedUuid)) {
                    revivers.put(downedUuid, shifter.getUniqueId());
                    reviveStartTimes.put(downedUuid, System.currentTimeMillis());
                    startRevive(shifter, downed);
                }
                foundDowned = true;
                break;
            }
        }

        if (!foundDowned) {
            for (Map.Entry<Location, GeneratorState> entry : generators.entrySet()) {
                Location genLoc = entry.getKey();
                GeneratorState gen = entry.getValue();

                if (gen.completed) continue;

                if (shifter.getLocation().distance(genLoc.clone().add(0.5, 0.5, 0.5)) <= 3.0) {
                    if (!playersWorkingOnGen.containsKey(shifter.getUniqueId())) {
                        playersWorkingOnGen.put(shifter.getUniqueId(), genLoc);

                        playersOnGenerator.computeIfAbsent(genLoc, k -> new HashSet<>()).add(shifter.getUniqueId());

                        if (playersOnGenerator.get(genLoc).size() == 1) {
                            startGeneratorRepair(genLoc, gen);
                        }

                        shifter.sendMessage(ChatColor.GREEN + "Repairing generator... (" + playersOnGenerator.get(genLoc).size() + " player(s))");
                    }
                    return;
                }
            }
        }
    }

    private void startRevive(Player reviver, Player downed) {
        ArmorStand reviveHologram = downed.getWorld().spawn(
            downed.getLocation().add(0, 2.3, 0),
            ArmorStand.class
        );
        reviveHologram.setVisible(false);
        reviveHologram.setGravity(false);
        reviveHologram.setMarker(true);
        reviveHologram.setCustomNameVisible(true);
        reviveHologram.setInvulnerable(true);
        reviveHolograms.put(downed.getUniqueId(), reviveHologram);

        new BukkitRunnable() {
            int elapsed = 0;

            @Override
            public void run() {
                if (state != GameState.RUNNING) {
                    revivers.remove(downed.getUniqueId());
                    reviveStartTimes.remove(downed.getUniqueId());
                    removeReviveHologram(downed.getUniqueId());
                    cancel();
                    return;
                }

                if (!revivers.containsKey(downed.getUniqueId()) ||
                    !revivers.get(downed.getUniqueId()).equals(reviver.getUniqueId())) {
                    removeReviveHologram(downed.getUniqueId());
                    cancel();
                    return;
                }

                if (!reviver.isSneaking() || reviver.getLocation().distance(downed.getLocation()) > 2.0) {
                    revivers.remove(downed.getUniqueId());
                    reviveStartTimes.remove(downed.getUniqueId());
                    reviver.sendMessage(ChatColor.RED + "Revive cancelled!");
                    removeReviveHologram(downed.getUniqueId());
                    cancel();
                    return;
                }

                double progress = (double) elapsed / reviveTime;
                int percentage = (int) (progress * 100);

                String bar = ChatColor.GREEN + "[";
                int filled = (int) (progress * 20);
                for (int i = 0; i < 20; i++) {
                    bar += (i < filled) ? "■" : "□";
                }
                bar += "] " + percentage + "%";

                if (reviveHologram != null && !reviveHologram.isDead()) {
                    reviveHologram.teleport(downed.getLocation().add(0, 2.3, 0));
                    reviveHologram.setCustomName(ChatColor.GREEN + "Reviving... " + percentage + "%");
                }

                reviver.sendActionBar(ChatColor.YELLOW + "Reviving... " + bar);
                downed.sendActionBar(ChatColor.AQUA + "Being revived... " + bar);

                if (elapsed % 2 == 0) {
                    reviver.playSound(reviver.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.5f);
                    downed.getWorld().spawnParticle(Particle.HEART, downed.getLocation().add(0, 1, 0), 3, 0.3, 0.3, 0.3, 0.01);
                    downed.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, downed.getLocation().add(0, 1, 0), 2, 0.3, 0.3, 0.3, 0.01);
                }

                if (elapsed >= reviveTime) {
                    downedPlayers.remove(downed.getUniqueId());
                    revivers.remove(downed.getUniqueId());
                    reviveStartTimes.remove(downed.getUniqueId());
                    removeReviveHologram(downed.getUniqueId());

                    // Reset pose to standing
                    downed.setPose(org.bukkit.entity.Pose.STANDING, true);

                    // Remove ALL downed effects
                    downed.removePotionEffect(org.bukkit.potion.PotionEffectType.GLOWING);
                    downed.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
                    downed.removePotionEffect(org.bukkit.potion.PotionEffectType.MINING_FATIGUE);
                    downed.removePotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST);

                    downed.setWalkSpeed(0.2f);
                    downed.setFlySpeed(0.1f);
                    downed.setAllowFlight(false);
                    downed.setFlying(false);

                    downed.setHealth(Math.min(20, downed.getHealth() + 10));

                    downed.sendMessage("");
                    downed.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "YOU'VE BEEN REVIVED!");
                    downed.sendMessage(ChatColor.YELLOW + "Revived by " + reviver.getName());
                    downed.sendMessage(ChatColor.GRAY + "You are invulnerable for 3 seconds!");
                    downed.sendMessage("");
                    downed.playSound(downed.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);

                    reviver.sendMessage("");
                    reviver.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "REVIVE SUCCESSFUL!");
                    reviver.sendMessage(ChatColor.YELLOW + "You saved " + downed.getName());
                    reviver.sendMessage("");
                    reviver.playSound(reviver.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);

                    invulnerablePlayers.put(downed.getUniqueId(), System.currentTimeMillis());

                    // Add glowing effect for 3 seconds (60 ticks)
                    downed.addPotionEffect(new org.bukkit.potion.PotionEffect(
                        org.bukkit.potion.PotionEffectType.GLOWING, 60, 0, false, false, false));

                    new BukkitRunnable() {
                        int timeLeft = 3;
                        @Override
                        public void run() {
                            if (!invulnerablePlayers.containsKey(downed.getUniqueId())) {
                                cancel();
                                return;
                            }
                            if (timeLeft <= 0) {
                                invulnerablePlayers.remove(downed.getUniqueId());
                                downed.removePotionEffect(org.bukkit.potion.PotionEffectType.GLOWING);
                                downed.sendMessage(ChatColor.YELLOW + "You are no longer invulnerable!");
                                cancel();
                                return;
                            }

                            // Show action bar countdown
                            downed.sendActionBar(ChatColor.GOLD + "⚡ INVULNERABLE: " + timeLeft + "s ⚡");

                            // Spawn protection particles around player
                            downed.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING,
                                downed.getLocation().add(0, 1, 0), 3, 0.3, 0.5, 0.3, 0.01);

                            timeLeft--;
                        }
                    }.runTaskTimer(plugin, 0L, 20L);

                    downed.playSound(downed.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                    reviver.playSound(reviver.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                    downed.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, downed.getLocation().add(0, 1, 0), 30, 0.5, 0.5, 0.5, 0.1);

                    updateTablist();

                    cancel();
                    return;
                }

                elapsed++;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void removeReviveHologram(UUID playerId) {
        ArmorStand hologram = reviveHolograms.remove(playerId);
        if (hologram != null && !hologram.isDead()) {
            hologram.remove();
        }
    }

    private void removeRepairHologram(UUID playerId) {
        ArmorStand hologram = repairHolograms.remove(playerId);
        if (hologram != null && !hologram.isDead()) {
            hologram.remove();
        }
    }

    private void createOrUpdateRepairHologram(Player player, Location genLoc, double progress, int playerCount) {
        ArmorStand hologram = repairHolograms.get(player.getUniqueId());

        if (hologram == null || hologram.isDead()) {
            hologram = genLoc.getWorld().spawn(
                genLoc.clone().add(0.5, 2.5, 0.5),
                ArmorStand.class
            );
            hologram.setVisible(false);
            hologram.setGravity(false);
            hologram.setMarker(true);
            hologram.setCustomNameVisible(true);
            hologram.setInvulnerable(true);
            repairHolograms.put(player.getUniqueId(), hologram);
        }

        int percentage = (int) (progress * 100);
        String bar = ChatColor.AQUA + "[";
        int filled = (int) (progress * 10);
        for (int i = 0; i < 10; i++) {
            bar += (i < filled) ? "█" : "░";
        }
        bar += "] " + percentage + "%";

        hologram.teleport(genLoc.clone().add(0.5, 2.5, 0.5));
        hologram.setCustomName(bar + ChatColor.GRAY + " (" + playerCount + "p)");
    }

    public boolean isRunning() {
        return state == GameState.RUNNING;
    }

    public boolean isLobby() {
        return state == GameState.LOBBY;
    }

    public Location getSpawn() {
        return spawn;
    }

    public Location getGameStart() {
        return gameStart;
    }

    public boolean isSpectator(UUID uuid) {
        return spectators.contains(uuid);
    }

    public boolean hasEscaped(UUID uuid) {
        return escapedPlayers.contains(uuid);
    }

    public void handlePlayerJoin(Player player) {
        if (state == GameState.LOBBY) {
            player.setPlayerListName(ChatColor.YELLOW + player.getName());
            checkAutoStart();
        } else if (state == GameState.COUNTDOWN || state == GameState.RUNNING) {
            spectators.add(player.getUniqueId());

            // Make them a proper spectator (ADVENTURE + invisibility)
            player.setGameMode(GameMode.ADVENTURE);
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
            player.setAllowFlight(true);
            player.setFlying(true);
            player.setInvulnerable(true);

            // Give spectator compass
            giveSpectatorCompass(player);

            // Hide their nametag
            hideTeam.addEntry(player.getName());

            player.sendMessage("");
            player.sendMessage(ChatColor.YELLOW + "Game in progress. You are spectating.");
            player.sendMessage(ChatColor.GRAY + "Right-click compass to teleport to players");
            player.sendMessage("");

            if (gameStart != null) {
                player.teleport(gameStart);
            }
        }
    }

    public void handleLateJoin(Player player) {
        spectators.add(player.getUniqueId());

        if (gameStart != null) {
            player.teleport(gameStart);
        }

        player.setGameMode(GameMode.ADVENTURE);
        player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setInvulnerable(true);

        giveSpectatorCompass(player);

        hideTeam.addEntry(player.getName());

        player.sendMessage("");
        player.sendMessage(ChatColor.YELLOW + "Game in progress!");
        player.sendMessage(ChatColor.GRAY + "You are spectating invisibly");
        player.sendMessage(ChatColor.GRAY + "Right-click compass to teleport to players");
        player.sendMessage("");
    }

    public void handlePlayerRightClick(Player clicker, Player clicked) {
        if (state != GameState.RUNNING) return;
        if (!survivors.contains(clicker.getUniqueId())) return;
        if (downedPlayers.containsKey(clicker.getUniqueId())) return; // Can't carry while downed

        // Check if clicking on a downed player
        if (downedPlayers.containsKey(clicked.getUniqueId())) {
            // Check if already being carried by someone
            if (beingCarried.containsKey(clicked.getUniqueId())) {
                clicker.sendMessage(ChatColor.RED + clicked.getName() + " is already being carried!");
                return;
            }

            // Check if clicker is already carrying someone
            if (carryingPlayers.containsKey(clicker.getUniqueId())) {
                clicker.sendMessage(ChatColor.RED + "You are already carrying someone!");
                return;
            }

            // Start carrying
            startCarrying(clicker, clicked);
        }
    }

    private void startCarrying(Player carrier, Player downed) {
        UUID carrierUUID = carrier.getUniqueId();
        UUID downedUUID = downed.getUniqueId();

        // Track the carrying relationship
        carryingPlayers.put(carrierUUID, downedUUID);
        beingCarried.put(downedUUID, carrierUUID);

        // Mount the downed player on the carrier
        carrier.addPassenger(downed);

        // Apply slowness to carrier
        carrier.addPotionEffect(new org.bukkit.potion.PotionEffect(
            org.bukkit.potion.PotionEffectType.SLOWNESS,
            Integer.MAX_VALUE,
            2, // Slowness III
            false,
            false
        ));

        // Send messages
        carrier.sendMessage(ChatColor.YELLOW + "You are now carrying " + downed.getName() + "! Shift to drop them.");
        downed.sendMessage(ChatColor.AQUA + carrier.getName() + " is carrying you to safety!");

        // Play pickup sound
        carrier.playSound(carrier.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 0.8f);
        downed.playSound(downed.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 0.8f);

        // Cancel any revive in progress
        if (revivers.containsKey(downedUUID)) {
            UUID reviverUUID = revivers.remove(downedUUID);
            Player reviver = Bukkit.getPlayer(reviverUUID);
            if (reviver != null) {
                reviver.sendMessage(ChatColor.RED + "Revive cancelled! " + downed.getName() + " is being carried away.");
            }
            reviveStartTimes.remove(downedUUID);
            removeReviveHologram(downedUUID);
        }
    }

    private void stopCarrying(Player carrier) {
        UUID carrierUUID = carrier.getUniqueId();
        UUID downedUUID = carryingPlayers.remove(carrierUUID);

        if (downedUUID == null) return;

        beingCarried.remove(downedUUID);
        Player downed = Bukkit.getPlayer(downedUUID);

        if (downed != null) {
            // Dismount the downed player
            carrier.removePassenger(downed);

            // Teleport downed player slightly away to avoid re-mounting
            Location dropLocation = carrier.getLocation().clone();
            dropLocation.add(carrier.getLocation().getDirection().multiply(-1).setY(0).normalize());
            downed.teleport(dropLocation);

            downed.sendMessage(ChatColor.YELLOW + carrier.getName() + " put you down.");
        }

        // Remove slowness from carrier
        carrier.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);

        carrier.sendMessage(ChatColor.YELLOW + "You put down " + (downed != null ? downed.getName() : "the player") + ".");

        // Play drop sound
        carrier.playSound(carrier.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.2f);
    }

    public void handleBlockInteraction(Player player, Location location) {
        // This can be used for future block interactions if needed
    }

    public void handleShiftRelease(Player player) {
        if (state != GameState.RUNNING) return;
        if (!survivors.contains(player.getUniqueId())) return;
        if (downedPlayers.containsKey(player.getUniqueId())) return;

        // Check if player is carrying someone - if so, drop them
        if (carryingPlayers.containsKey(player.getUniqueId())) {
            stopCarrying(player);
            return;
        }

        revivers.remove(player.getUniqueId());

        Location genLoc = playersWorkingOnGen.remove(player.getUniqueId());
        genStartTimes.remove(player.getUniqueId());
        if (genLoc != null && playersOnGenerator.containsKey(genLoc)) {
            playersOnGenerator.get(genLoc).remove(player.getUniqueId());
            if (playersOnGenerator.get(genLoc).isEmpty()) {
                playersOnGenerator.remove(genLoc);
            }
            // Only send message if player was actually repairing
            removePlayerBossBar(player.getUniqueId());
            removeRepairHologram(player.getUniqueId());
            player.sendMessage(ChatColor.RED + "Generator repair cancelled!");
        }
    }

    public void handleDeath(Player player) {
        if (state != GameState.RUNNING) return;
        if (downedPlayers.containsKey(player.getUniqueId())) {
            killPlayer(player);
        }
    }

    public void handleQuit(UUID uuid) {
        if (state == GameState.COUNTDOWN) {
            spectators.remove(uuid);
            int online = (int) Bukkit.getOnlinePlayers().stream()
                .filter(p -> !spectators.contains(p.getUniqueId()) && !p.getUniqueId().equals(uuid))
                .count();

            if (online < minPlayers) {
                cancelAutoStart();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!p.getUniqueId().equals(uuid)) {
                        p.sendMessage("");
                        p.sendMessage(ChatColor.RED + "Auto-start cancelled - not enough players");
                        p.sendMessage("");
                    }
                }
            }
            return;
        }

        if (state != GameState.RUNNING) {
            spectators.remove(uuid);
            return;
        }

        Player player = Bukkit.getPlayer(uuid);

        removePlayerBossBar(uuid);
        removeRepairHologram(uuid);
        removeReviveHologram(uuid);
        removeHealthHologram(uuid);

        // Cleanup carrying system
        if (carryingPlayers.containsKey(uuid)) {
            UUID downedUUID = carryingPlayers.remove(uuid);
            beingCarried.remove(downedUUID);
            if (player != null) {
                player.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
                player.eject();
            }
        }
        if (beingCarried.containsKey(uuid)) {
            UUID carrierUUID = beingCarried.remove(uuid);
            carryingPlayers.remove(carrierUUID);
            Player carrier = Bukkit.getPlayer(carrierUUID);
            if (carrier != null) {
                carrier.removePotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS);
                carrier.eject();
                carrier.sendMessage(ChatColor.YELLOW + "The player you were carrying has disconnected.");
            }
        }

        if (playersWorkingOnGen.containsKey(uuid)) {
            Location genLoc = playersWorkingOnGen.remove(uuid);
            genStartTimes.remove(uuid);
            if (playersOnGenerator.containsKey(genLoc)) {
                playersOnGenerator.get(genLoc).remove(uuid);
                if (playersOnGenerator.get(genLoc).isEmpty()) {
                    playersOnGenerator.remove(genLoc);
                }
            }
        }

        if (killer != null && uuid.equals(killer)) {
            endGame(ChatColor.RED + "Killer left - Survivors win!");
            return;
        }

        if (survivors.contains(uuid)) {
            downedPlayers.remove(uuid);
            spectators.add(uuid);
            updateTablist();

            int aliveCount = 0;
            for (UUID survivorId : survivors) {
                if (!downedPlayers.containsKey(survivorId) && !spectators.contains(survivorId)) {
                    aliveCount++;
                }
            }

            if (aliveCount == 0) {
                endGame(ChatColor.RED + "All survivors eliminated or left!");
            }

            Bukkit.broadcastMessage(ChatColor.YELLOW + (player != null ? player.getName() : "A player") + " left the game!");
        }
    }

    public boolean isPlayerDowned(UUID uuid) {
        return downedPlayers.containsKey(uuid);
    }

    public boolean isKiller(UUID uuid) {
        return killer != null && killer.equals(uuid);
    }

    private void removePlayerBossBar(UUID playerId) {
        BossBar bossBar = playerBossBars.remove(playerId);
        if (bossBar != null) {
            bossBar.removeAll();
        }
    }

    private void handleExitPortalEntry(Player player) {
        UUID uuid = player.getUniqueId();
        if (!survivors.contains(uuid) || escapedPlayers.contains(uuid) || downedPlayers.containsKey(uuid)) {
            return;
        }

        escapedPlayers.add(uuid);
        spectators.add(uuid);

        player.sendTitle(ChatColor.GREEN + "" + ChatColor.BOLD + "YOU ESCAPED!",
            ChatColor.YELLOW + "You survived!", 10, 70, 20);
        player.sendMessage("");
        player.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "YOU ESCAPED!");
        player.sendMessage(ChatColor.YELLOW + "Congratulations! You survived!");
        player.sendMessage("");

        // Make them a proper spectator like dead players (ADVENTURE + invisibility)
        player.setGameMode(GameMode.ADVENTURE);
        player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false, false));
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setInvulnerable(true);

        // Give spectator compass
        giveSpectatorCompass(player);

        // Hide their nametag
        hideTeam.addEntry(player.getName());

        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation(), 50, 1, 1, 1, 0.1);

        updateTablist();

        int escapedCount = escapedPlayers.size();
        int downedCount = downedPlayers.size();
        int aliveNotEscaped = 0;
        for (UUID survivorId : survivors) {
            if (!escapedPlayers.contains(survivorId) && !downedPlayers.containsKey(survivorId) && !spectators.contains(survivorId)) {
                aliveNotEscaped++;
            }
        }

        if (aliveNotEscaped == 0 && downedCount > 0) {
            endGame(ChatColor.GREEN + "SURVIVORS WIN! " + escapedCount + " escaped!");
        } else if (aliveNotEscaped == 0 && downedCount == 0) {
            endGame(ChatColor.GREEN + "ALL SURVIVORS ESCAPED! Perfect victory!");
        }
    }

    private void updateGeneratorBlocks() {
        for (Map.Entry<Location, GeneratorState> entry : generators.entrySet()) {
            Location loc = entry.getKey();
            GeneratorState gen = entry.getValue();
            if (gen.completed) {
                loc.getBlock().setType(Material.REDSTONE_LAMP);
                loc.getBlock().setBlockData(Bukkit.createBlockData(Material.REDSTONE_LAMP, "[lit=true]"));
            } else {
                loc.getBlock().setType(Material.REDSTONE_LAMP);
            }
        }
    }

    private void startGeneratorRepair(Location genLoc, GeneratorState gen) {
        // Mark this generator as being worked on
        generatorLastWorkedOn.put(genLoc, System.currentTimeMillis());

        new BukkitRunnable() {
            double progress = gen.progress;

            @Override
            public void run() {
                if (state != GameState.RUNNING || gen.completed) {
                    cancel();
                    return;
                }

                Set<UUID> workingPlayers = playersOnGenerator.get(genLoc);
                if (workingPlayers == null || workingPlayers.isEmpty()) {
                    playersOnGenerator.remove(genLoc);
                    cancel();
                    return;
                }

                // Update last worked time
                generatorLastWorkedOn.put(genLoc, System.currentTimeMillis());

                for (UUID playerId : new HashSet<>(workingPlayers)) {
                    Player p = Bukkit.getPlayer(playerId);
                    if (p == null || !p.isSneaking() || p.getLocation().distance(genLoc.clone().add(0.5, 0.5, 0.5)) > 3.0) {
                        workingPlayers.remove(playerId);
                        playersWorkingOnGen.remove(playerId);
                        genStartTimes.remove(playerId);
                        removePlayerBossBar(playerId);
                        removeRepairHologram(playerId);
                        if (p != null) {
                            p.sendMessage(ChatColor.RED + "Stopped repairing generator!");
                        }
                    }
                }

                if (workingPlayers.isEmpty()) {
                    playersOnGenerator.remove(genLoc);
                    cancel();
                    return;
                }

                int playerCount = workingPlayers.size();
                double baseIncrement = 1.0 / genRepairTime;
                double totalIncrement = baseIncrement * playerCount;
                progress += totalIncrement;
                gen.progress = Math.min(progress, 1.0);

                for (UUID playerId : workingPlayers) {
                    Player p = Bukkit.getPlayer(playerId);
                    if (p != null) {
                        createOrUpdatePlayerBossBar(p, progress, playerCount);
                        createOrUpdateRepairHologram(p, genLoc, progress, playerCount);

                        if ((int) (progress * 100) % 10 == 0) {
                            p.playSound(p.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 0.5f, 1.0f);
                            genLoc.getWorld().spawnParticle(Particle.SMOKE, genLoc.clone().add(0.5, 1, 0.5), 3, 0.3, 0.3, 0.3, 0.01);
                        }
                    }
                }

                if (progress >= 1.0) {
                    gen.completed = true;
                    genLoc.getBlock().setType(Material.REDSTONE_LAMP);
                    genLoc.getBlock().setBlockData(Bukkit.createBlockData(Material.REDSTONE_LAMP, "[lit=true]"));

                    for (UUID playerId : workingPlayers) {
                        Player p = Bukkit.getPlayer(playerId);
                        if (p != null) {
                            p.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "GENERATOR REPAIRED!");
                            p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.5f);
                            removePlayerBossBar(playerId);
                            removeRepairHologram(playerId);
                        }
                    }

                    genLoc.getWorld().spawnParticle(Particle.EXPLOSION, genLoc.clone().add(0.5, 1, 0.5), 5, 0.5, 0.5, 0.5, 0.1);

                    updateGeneratorHologramVisibility();
                    playersOnGenerator.remove(genLoc);

                    int completedCount = 0;
                    for (GeneratorState g : generators.values()) {
                        if (g.completed) completedCount++;
                    }

                    if (completedCount >= gensRequired) {
                        showExitPortalToSurvivors();
                    }

                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void createOrUpdatePlayerBossBar(Player player, double progress, int playerCount) {
        BossBar bossBar = playerBossBars.get(player.getUniqueId());
        
        if (bossBar == null) {
            bossBar = Bukkit.createBossBar(
                "Repairing Generator",
                BarColor.BLUE,
                BarStyle.SOLID
            );
            bossBar.addPlayer(player);
            playerBossBars.put(player.getUniqueId(), bossBar);
        }
        
        int percentage = (int) (progress * 100);
        bossBar.setTitle(ChatColor.AQUA + "Repairing: " + percentage + "% " + ChatColor.GRAY + "(" + playerCount + " player" + (playerCount > 1 ? "s" : "") + ")");
        bossBar.setProgress(Math.min(1.0, Math.max(0.0, progress)));
    }

    public void cleanup() {
        if (gameTask != null && !gameTask.isCancelled()) {
            gameTask.cancel();
        }
        if (actionBarTask != null && !actionBarTask.isCancelled()) {
            actionBarTask.cancel();
        }
        if (tablistTask != null && !tablistTask.isCancelled()) {
            tablistTask.cancel();
        }
        if (exitPortalTask != null && !exitPortalTask.isCancelled()) {
            exitPortalTask.cancel();
        }
        if (medkitSpawnTask != null && !medkitSpawnTask.isCancelled()) {
            medkitSpawnTask.cancel();
        }
        if (hpEnforcerTask != null && !hpEnforcerTask.isCancelled()) {
            hpEnforcerTask.cancel();
        }
        if (generatorDecayTask != null && !generatorDecayTask.isCancelled()) {
            generatorDecayTask.cancel();
        }
        cancelAutoStart();

        for (ArmorStand hologram : generatorHolograms.values()) {
            if (hologram != null && !hologram.isDead()) {
                hologram.remove();
            }
        }
        generatorHolograms.clear();

        if (exitPortalHologram != null && !exitPortalHologram.isDead()) {
            exitPortalHologram.remove();
        }

        clearAllMedkits();

        // Clean up all players' scoreboards to prevent duplicates on reload
        for (Player p : Bukkit.getOnlinePlayers()) {
            Scoreboard playerBoard = p.getScoreboard();

            // Remove temporary teams
            Team hiddenSurvivors = playerBoard.getTeam("hidden_survivors");
            if (hiddenSurvivors != null) {
                try {
                    hiddenSurvivors.unregister();
                } catch (Exception e) {
                    // Ignore
                }
            }

            Team hiddenKiller = playerBoard.getTeam("hidden_killer");
            if (hiddenKiller != null) {
                try {
                    hiddenKiller.unregister();
                } catch (Exception e) {
                    // Ignore
                }
            }

            // Remove health objective
            org.bukkit.scoreboard.Objective healthObj = playerBoard.getObjective("dbd_health");
            if (healthObj != null) {
                try {
                    healthObj.unregister();
                } catch (Exception e) {
                    // Ignore
                }
            }
        }

        // Properly unregister the main hideTeam to prevent duplicates on reload
        if (hideTeam != null) {
            try {
                hideTeam.unregister();
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to unregister hideTeam: " + e.getMessage());
            }
            hideTeam = null;
        }
    }

    // Getter methods for PlaceholderAPI
    public GameState getState() {
        return state;
    }

    public int getSurvivorsAlive() {
        int count = 0;
        for (UUID survivorId : survivors) {
            if (!downedPlayers.containsKey(survivorId) && !spectators.contains(survivorId) && !escapedPlayers.contains(survivorId)) {
                count++;
            }
        }
        return count;
    }

    public int getSurvivorsDowned() {
        return downedPlayers.size();
    }

    public int getEscapedCount() {
        return escapedPlayers.size();
    }

    public int getGeneratorsCompleted() {
        int count = 0;
        for (GeneratorState gen : generators.values()) {
            if (gen.completed) count++;
        }
        return count;
    }

    public int getGeneratorsRequired() {
        return gensRequired;
    }

    public int getTotalSurvivors() {
        return survivors.size();
    }

    public boolean isSurvivor(UUID uuid) {
        return survivors.contains(uuid);
    }

    public String getTimeRemaining() {
        if (state != GameState.RUNNING) return "";
        long elapsed = (System.currentTimeMillis() - gameStartTime) / 1000;
        long remaining = (gameTimeMinutes * 60) - elapsed;
        if (remaining < 0) remaining = 0;

        long minutes = remaining / 60;
        long seconds = remaining % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    public int getTimeRemainingSeconds() {
        if (state != GameState.RUNNING) return 0;
        long elapsed = (System.currentTimeMillis() - gameStartTime) / 1000;
        long remaining = (gameTimeMinutes * 60) - elapsed;
        return (int) Math.max(0, remaining);
    }

    public String getKillerName() {
        if (killer == null) return "";
        Player killerPlayer = Bukkit.getPlayer(killer);
        return killerPlayer != null ? killerPlayer.getName() : "Unknown";
    }

    public int getSurvivorHealth(UUID uuid) {
        return survivorHealth.getOrDefault(uuid, survivorMaxHealth);
    }

    public int getSurvivorMaxHealth() {
        return survivorMaxHealth;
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
        if (killer != null && Bukkit.getPlayer(killer) != null && Bukkit.getPlayer(killer).isOnline()) {
            totalPlayers++;
        }
        for (UUID id : survivors) {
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

        // Add killer with their player head
        if (killer != null) {
            Player killerPlayer = Bukkit.getPlayer(killer);
            if (killerPlayer != null && killerPlayer.isOnline()) {
                org.bukkit.inventory.ItemStack item = new org.bukkit.inventory.ItemStack(org.bukkit.Material.PLAYER_HEAD);
                org.bukkit.inventory.meta.SkullMeta meta = (org.bukkit.inventory.meta.SkullMeta) item.getItemMeta();
                if (meta != null) {
                    meta.setOwningPlayer(killerPlayer);
                    meta.setDisplayName(ChatColor.RED + "Killer: " + ChatColor.YELLOW + killerPlayer.getName());
                    java.util.List<String> lore = new java.util.ArrayList<>();
                    lore.add(ChatColor.GRAY + "Click to teleport");
                    meta.setLore(lore);
                    item.setItemMeta(meta);
                }
                inv.addItem(item);
            }
        }

        // Add survivors with their player heads
        for (UUID survivorId : survivors) {
            Player survivor = Bukkit.getPlayer(survivorId);
            if (survivor != null && survivor.isOnline()) {
                org.bukkit.inventory.ItemStack item = new org.bukkit.inventory.ItemStack(org.bukkit.Material.PLAYER_HEAD);
                org.bukkit.inventory.meta.SkullMeta meta = (org.bukkit.inventory.meta.SkullMeta) item.getItemMeta();
                if (meta != null) {
                    meta.setOwningPlayer(survivor);
                    meta.setDisplayName(ChatColor.AQUA + "Survivor: " + ChatColor.YELLOW + survivor.getName());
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
}

