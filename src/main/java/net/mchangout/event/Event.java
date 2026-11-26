package net.mchangout.event;

import me.khqled.core.utils.CC;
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
    private TournamentManager tournamentManager;
    private EventScoreboardManager scoreboardManager;
    private CoreDisplay display;
    private boolean hsEnabled;
    private boolean dbdEnabled;
    private boolean tournamentEnabled;
    private boolean autoTeleport;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        hsEnabled = getConfig().getBoolean("hideandseek.enabled", true);
        dbdEnabled = getConfig().getBoolean("deadbydaylight.enabled", true);
        tournamentEnabled = getConfig().getBoolean("tournament.enabled", true);
        autoTeleport = getConfig().getBoolean("auto-teleport-on-join", true);

        getServer().getPluginManager().registerEvents(this, this);

        // Sidebar, nametags and name tags all go through core (one scoreboard per player).
        display = new CoreDisplay(this);
        display.register();

        if (hsEnabled) {
            hsManager = new HSManager(this);
        }
        if (dbdEnabled) {
            dbdManager = new DBDManager(this);
        }
        if (tournamentEnabled) {
            tournamentManager = new TournamentManager(this);
        }

        // Register PlaceholderAPI expansion
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new EventPlaceholders(this).register();
            getLogger().info("PlaceholderAPI expansion registered!");
        }

        // Initialize scoreboard manager
        scoreboardManager = new EventScoreboardManager(this);
    }

    @Override
    public void onDisable() {
        if (hsManager != null) {
            hsManager.cleanup();
        }
        if (dbdManager != null) {
            dbdManager.cleanup();
        }
        if (tournamentManager != null) {
            tournamentManager.cleanup();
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

    public TournamentManager getTournamentManager() {
        return tournamentManager;
    }

    public boolean isHsEnabled() {
        return hsEnabled;
    }

    public boolean isDbdEnabled() {
        return dbdEnabled;
    }

    public boolean isTournamentEnabled() {
        return tournamentEnabled;
    }

    @Override
    public boolean onCommand(@NonNull CommandSender sender, Command command, @NonNull String label, String @NonNull [] args) {
        if (command.getName().equalsIgnoreCase("dbd")) {
            if (!sender.hasPermission("event.dbd")) {
                sender.sendMessage(Text.c("&c" + "You don't have permission to use this command!"));
                return true;
            }
            return handleDBDCommand(sender, args);
        }

        if (command.getName().equalsIgnoreCase("tournament") || command.getName().equalsIgnoreCase("tourney")) {
            if (!sender.hasPermission("event.tournament")) {
                sender.sendMessage(Text.c("&c" + "You don't have permission to use this command!"));
                return true;
            }
            return handleTournamentCommand(sender, args);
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
                // Check if tournament is enabled and no match is running
                if (tournamentEnabled && tournamentManager != null && !tournamentManager.isRunning()) {
                    // Set to spectator mode for tournament
                    p.setGameMode(GameMode.SPECTATOR);
                    Location tournamentSpawn = tournamentManager.getSpawn();
                    if (tournamentSpawn != null) {
                        p.teleport(tournamentSpawn);
                    }
                    p.playerListName(net.kyori.adventure.text.Component.text(p.getName()).color(net.kyori.adventure.text.format.NamedTextColor.YELLOW));
                } else if ((dbdManager == null || !dbdManager.isRunning()) && (hsManager == null || !hsManager.isRunning())) {
                    // Complete reset for players joining when no game is running
                    resetPlayerCompletely(p);
                    p.playerListName(net.kyori.adventure.text.Component.text(p.getName()).color(net.kyori.adventure.text.format.NamedTextColor.YELLOW));
                }
            }
        }, 5L);

        int playerCount = Bukkit.getOnlinePlayers().size();
        String countDisplay = formatPlayerCount(playerCount);

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(Text.c(""));
            player.sendMessage(Text.c("&a" + p.getName() + "&7" + " joined the game " + "&b" + countDisplay));
            player.sendMessage(Text.c(""));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5f, 1.0f);
        }

        if (tournamentEnabled && tournamentManager != null && tournamentManager.isRunning()) {
            tournamentManager.handleLateJoin(p);
        }

        // Handle tournament rejoin during countdown
        if (tournamentEnabled && tournamentManager != null && tournamentManager.isInCountdown()) {
            tournamentManager.handleRejoin(p);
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

        // Prevent Tournament spectators from damaging or taking damage
        if (tournamentEnabled && tournamentManager != null) {
            if (tournamentManager.isSpectator(damager.getUniqueId()) || tournamentManager.isSpectator(victim.getUniqueId())) {
                e.setCancelled(true);
                return;
            }

            // Handle tournament PvP - check if damage will kill player
            if (tournamentManager.isRunning() && tournamentManager.isInMatch(damager.getUniqueId()) && tournamentManager.isInMatch(victim.getUniqueId())) {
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
                    tournamentManager.handleDeath(victim);
                    victim.setGameMode(GameMode.SPECTATOR);
                    victim.setHealth(20); // Reset health to prevent weirdness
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

        // Tournament deaths are handled in damage event for smooth transition
        // Just prevent drops in case player dies from other causes (fall damage, etc)
        if (tournamentEnabled && tournamentManager != null && tournamentManager.isInMatch(player.getUniqueId())) {
            e.setKeepInventory(true);
            e.getDrops().clear();
            e.setKeepLevel(true);
            e.setDroppedExp(0);

            // Handle non-PvP death (fall, void, etc)
            if (!tournamentManager.isSpectator(player.getUniqueId())) {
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

                tournamentManager.handleDeath(player);

                org.bukkit.Bukkit.getScheduler().runTaskLater(this, () -> {
                    if (player.isOnline()) {
                        player.spigot().respawn();
                        player.setGameMode(GameMode.SPECTATOR);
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

        // Handle Tournament respawn - respawn them in spectator mode where they died
        if (tournamentEnabled && tournamentManager != null && tournamentManager.isSpectator(p.getUniqueId())) {
            org.bukkit.Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) {
                    p.setGameMode(GameMode.SPECTATOR);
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
        e.quitMessage(null);

        int playerCount = Bukkit.getOnlinePlayers().size() - 1;
        String countDisplay = formatPlayerCount(playerCount);

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.equals(p)) {
                player.sendMessage(Text.c(""));
                player.sendMessage(Text.c("&c" + p.getName() + "&7" + " left the game " + "&b" + countDisplay));
                player.sendMessage(Text.c(""));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.8f);
            }
        }

        if (tournamentEnabled && tournamentManager != null) {
            tournamentManager.handleQuit(p);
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

        // Prevent tournament players from moving during countdown
        if (tournamentEnabled && tournamentManager != null && tournamentManager.isInCountdown()) {
            if (tournamentManager.isPlayerInMatch(player.getUniqueId())) {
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
                getLogger().info("[EVENT] HS: " + clicker.getName() + " right-clicked " + clicked.getName());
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
                getLogger().info("[EVENT] HS: " + clicker.getName() + " left-clicked/attacked " + clicked.getName());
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

    @EventHandler
    public void onFoodLevelChange(org.bukkit.event.entity.FoodLevelChangeEvent e) {
        // Prevent hunger loss for all players
        e.setCancelled(true);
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

        if (command.getName().equalsIgnoreCase("hs")) {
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
        } else if (command.getName().equalsIgnoreCase("tournament")) {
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
            boolean success = getServer().dispatchCommand(getServer().getConsoleSender(), "entitysize player " + p.getName() + " 1.0");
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

    private boolean handleTournamentCommand(CommandSender sender, String[] args) {
        if (!tournamentEnabled) {
            sender.sendMessage(Text.c("&c" + "Tournament is disabled in config"));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(Text.c(("&e&l=== Tournament Commands ===")));
            sender.sendMessage(Text.c(("&6/tournament setspawn &7- &fSet the lobby spawn point")));
            sender.sendMessage(Text.c(("&6/tournament setredspawn &7- &fSet red team spawn location")));
            sender.sendMessage(Text.c(("&6/tournament setbluespawn &7- &fSet blue team spawn location")));
            sender.sendMessage(Text.c(("&6/tournament setteamsize <size> &7- &fSet max team size (1-10)")));
            sender.sendMessage(Text.c(("&6/tournament setduration <minutes> &7- &fSet match time limit in minutes")));
            sender.sendMessage(Text.c(("&6/tournament setcountdown <seconds> &7- &fSet pre-match countdown")));
            sender.sendMessage(Text.c(("&6/tournament setkit &7- &fSet your current inventory as the kit")));
            sender.sendMessage(Text.c(("&6/tournament clearkit &7- &fClear the current kit")));
            sender.sendMessage(Text.c(("&6/tournament showkit &7- &fDisplay the current kit")));
            sender.sendMessage(Text.c(("&6/tournament setteams <p1> <p2> ... &7- &fAssign players (1st half blue, 2nd half red)")));
            sender.sendMessage(Text.c(("&6/tournament start &7- &fStart the tournament match")));
            sender.sendMessage(Text.c(("&6/tournament stop &7- &fStop the current match")));
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "setspawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                tournamentManager.setSpawn((Player) sender);
                return true;

            case "setredspawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                tournamentManager.setRedSpawn((Player) sender);
                return true;

            case "setbluespawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                tournamentManager.setBlueSpawn((Player) sender);
                return true;

            case "setteamsize":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /tournament setteamsize <size>"));
                    return true;
                }
                try {
                    tournamentManager.setTeamSize(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;

            case "setduration":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /tournament setduration <minutes>"));
                    return true;
                }
                try {
                    tournamentManager.setMatchDuration(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;

            case "setcountdown":
                if (args.length < 2) {
                    sender.sendMessage(Text.c("&c" + "Usage: /tournament setcountdown <seconds>"));
                    return true;
                }
                try {
                    tournamentManager.setCountdown(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.c("&c" + "Invalid number"));
                }
                return true;

            case "setkit":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(Text.c("&c" + "Only players"));
                    return true;
                }
                tournamentManager.setKit((Player) sender);
                return true;

            case "clearkit":
                tournamentManager.clearKit(sender);
                return true;

            case "showkit":
                tournamentManager.showKit(sender);
                return true;

            case "setteams":
                if (args.length < 3) {
                    sender.sendMessage(Text.c("&c" + "Usage: /tournament setteams <player1> <player2> <player3> <player4>"));
                    sender.sendMessage(Text.c("&7" + "First half goes to Blue Team, second half goes to Red Team"));
                    return true;
                }
                // Pass all args except the first one (setteams) to the manager
                String[] teamArgs = new String[args.length - 1];
                System.arraycopy(args, 1, teamArgs, 0, args.length - 1);
                tournamentManager.setTeams(sender, teamArgs);
                return true;

            case "start":
                tournamentManager.start(sender);
                return true;

            case "stop":
                tournamentManager.stop(sender);
                return true;

            default:
                sender.sendMessage(Text.c("&c" + "Unknown subcommand. Use /tournament for help"));
                return true;
        }
    }
}
