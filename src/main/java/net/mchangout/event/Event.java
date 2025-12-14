package net.mchangout.event;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class Event extends JavaPlugin implements Listener {

    private HSManager hsManager;
    private DBDManager dbdManager;
    private EventScoreboardManager scoreboardManager;
    private boolean hsEnabled;
    private boolean dbdEnabled;
    private boolean autoTeleport;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        hsEnabled = getConfig().getBoolean("hideandseek.enabled", true);
        dbdEnabled = getConfig().getBoolean("deadbydaylight.enabled", true);
        autoTeleport = getConfig().getBoolean("auto-teleport-on-join", true);

        getServer().getPluginManager().registerEvents(this, this);

        if (hsEnabled) {
            hsManager = new HSManager(this);
        }
        if (dbdEnabled) {
            dbdManager = new DBDManager(this);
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
        if (scoreboardManager != null) {
            scoreboardManager.cleanup();
        }
    }

    // Getter methods for managers
    public HSManager getHsManager() {
        return hsManager;
    }

    public DBDManager getDbdManager() {
        return dbdManager;
    }

    public boolean isHsEnabled() {
        return hsEnabled;
    }

    public boolean isDbdEnabled() {
        return dbdEnabled;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("dbd")) {
            if (!sender.hasPermission("event.dbd")) {
                sender.sendMessage(ChatColor.RED + "You don't have permission to use this command!");
                return true;
            }
            return handleDBDCommand(sender, args);
        }

        if (!command.getName().equalsIgnoreCase("hs")) return false;

        if (!sender.hasPermission("event.hs")) {
            sender.sendMessage(ChatColor.RED + "You don't have permission to use this command!");
            return true;
        }

        if (!hsEnabled) {
            sender.sendMessage(ChatColor.RED + "Hide and seek is disabled in config");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "=== Hide and Seek Commands ===");
            sender.sendMessage(ChatColor.GRAY + "/hs setspawn - Set spawn location");
            sender.sendMessage(ChatColor.GRAY + "/hs setgamestart - Set game start location");
            sender.sendMessage(ChatColor.GRAY + "/hs setseekers <count> - Set seeker count");
            sender.sendMessage(ChatColor.GRAY + "/hs setseekersize <size> - Set seeker size");
            sender.sendMessage(ChatColor.GRAY + "/hs sethidersize <size> - Set hider size");
            sender.sendMessage(ChatColor.GRAY + "/hs settimer <minutes> - Set game timer");
            sender.sendMessage(ChatColor.GRAY + "/hs sethidetime <seconds> - Set hide time");
            sender.sendMessage(ChatColor.GRAY + "/hs setminplayers <count> - Set min players");
            sender.sendMessage(ChatColor.GRAY + "/hs hiderjump <level> - Set hider jump boost");
            sender.sendMessage(ChatColor.GRAY + "/hs hiderspeed <on/off> <level> - Toggle hider speed");
            sender.sendMessage(ChatColor.GRAY + "/hs seekerspeed <on/off> <level> - Toggle seeker speed");
            sender.sendMessage(ChatColor.GRAY + "/hs worldborder <start> <end> <time> - Configure border");
            sender.sendMessage(ChatColor.GRAY + "/hs test - Test EntitySize");
            sender.sendMessage(ChatColor.GRAY + "/hs start - Start game");
            sender.sendMessage(ChatColor.GRAY + "/hs stop - Stop game");
            return true;
        }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "test":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                Player p = (Player) sender;
                sender.sendMessage(ChatColor.YELLOW + "Testing EntitySize plugin...");
                sender.sendMessage(ChatColor.GRAY + "Setting your size to 0.5...");
                boolean success = getServer().dispatchCommand(getServer().getConsoleSender(), "entitysize player " + p.getName() + " 0.5");
                sender.sendMessage(success ? ChatColor.GREEN + "Command executed! Check if you're smaller." : ChatColor.RED + "Command failed!");
                sender.sendMessage(ChatColor.GRAY + "Use '/entitysize player " + p.getName() + " 1.0' to reset");
                return true;
            case "setspawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                hsManager.setSpawn((Player) sender);
                return true;
            case "setgamestart":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                hsManager.setGameStart((Player) sender);
                return true;
            case "setseekers":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs setseekers <count>");
                    return true;
                }
                try {
                    hsManager.setSeekerCount(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "setseekersize":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs setseekersize <key>");
                    return true;
                }
                hsManager.setSeekerSize(sender, args[1]);
                return true;
            case "sethidersize":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs sethidersize <key>");
                    return true;
                }
                hsManager.setHiderSize(sender, args[1]);
                return true;
            case "settimer":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs settimer <minutes>");
                    return true;
                }
                try {
                    hsManager.setGameTimer(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "sethidetime":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs sethidetime <seconds>");
                    return true;
                }
                try {
                    hsManager.setHideTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "setminplayers":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs setminplayers <count>");
                    return true;
                }
                try {
                    hsManager.setMinPlayers(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "hiderjump":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs hiderjump <level>");
                    return true;
                }
                try {
                    hsManager.setHiderJumpBoost(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "hiderspeed":
                if (args.length < 3) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs hiderspeed <on/off> <level>");
                    return true;
                }
                try {
                    boolean enabled = args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true");
                    hsManager.setHiderSpeed(sender, enabled, Integer.parseInt(args[2]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "seekerspeed":
                if (args.length < 3) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs seekerspeed <on/off> <level>");
                    return true;
                }
                try {
                    boolean enabled = args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true");
                    hsManager.setSeekerSpeed(sender, enabled, Integer.parseInt(args[2]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "worldborder":
                if (args.length < 4) {
                    sender.sendMessage(ChatColor.RED + "Usage: /hs worldborder <start> <end> <shrinktime>");
                    return true;
                }
                try {
                    hsManager.setWorldBorder(sender, Double.parseDouble(args[1]), Double.parseDouble(args[2]), Integer.parseInt(args[3]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid numbers");
                }
                return true;
            case "start":
                hsManager.start(sender);
                return true;
            case "stop":
                hsManager.stop(sender);
                return true;
            default:
                sender.sendMessage(ChatColor.RED + "Unknown subcommand");
                return true;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        e.setJoinMessage(null);

        getServer().getScheduler().runTaskLater(this, () -> {
            if (p.isOnline() && (dbdManager == null || !dbdManager.isRunning()) && (hsManager == null || !hsManager.isRunning())) {
                p.playerListName(net.kyori.adventure.text.Component.text(p.getName()).color(net.kyori.adventure.text.format.NamedTextColor.YELLOW));
            }
        }, 5L);

        int playerCount = Bukkit.getOnlinePlayers().size();
        String countDisplay;

        if (dbdEnabled && dbdManager != null) {
            int minPlayers = getConfig().getInt("deadbydaylight.min-players", 2);
            countDisplay = "(" + playerCount + "/" + minPlayers + ")";
        } else if (hsEnabled && hsManager != null) {
            countDisplay = "(" + playerCount + ")";
        } else {
            countDisplay = "(" + playerCount + ")";
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage("");
            player.sendMessage(ChatColor.GREEN + p.getName() + ChatColor.GRAY + " joined the game " + ChatColor.AQUA + countDisplay);
            player.sendMessage("");
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5f, 1.0f);
        }

        if (hsEnabled && hsManager != null) {
            if (hsManager.isLobby()) {
                Location spawn = hsManager.getSpawn();
                if (autoTeleport && spawn != null && !hsManager.isSpectator(p.getUniqueId())) {
                    p.teleport(spawn);
                }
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

    @EventHandler
    public void onPlayerDamage(EntityDamageByEntityEvent e) {
        if (dbdEnabled && dbdManager != null) {
            if (e.getDamager() instanceof Player && e.getEntity() instanceof Player) {
                Player damager = (Player) e.getDamager();
                Player victim = (Player) e.getEntity();
                if (dbdManager.handleDamage(damager, victim)) {
                    e.setCancelled(true);
                }
            }
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        if (dbdEnabled && dbdManager != null) {
            dbdManager.handleDeath(e.getEntity());
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        e.setQuitMessage(null);

        int playerCount = Bukkit.getOnlinePlayers().size() - 1;
        String countDisplay;

        if (dbdEnabled && dbdManager != null) {
            int minPlayers = getConfig().getInt("deadbydaylight.min-players", 2);
            countDisplay = "(" + playerCount + "/" + minPlayers + ")";
        } else if (hsEnabled && hsManager != null) {
            countDisplay = "(" + playerCount + ")";
        } else {
            countDisplay = "(" + playerCount + ")";
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.equals(p)) {
                player.sendMessage("");
                player.sendMessage(ChatColor.RED + p.getName() + ChatColor.GRAY + " left the game " + ChatColor.AQUA + countDisplay);
                player.sendMessage("");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.8f);
            }
        }

        if (dbdEnabled && dbdManager != null) {
            dbdManager.handleQuit(e.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent e) {
        if (dbdEnabled && dbdManager != null) {
            Player player = e.getPlayer();
            if (dbdManager.isPlayerDowned(player.getUniqueId())) {
                Location from = e.getFrom();
                Location to = e.getTo();
                if (to != null && (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ())) {
                    e.setCancelled(true);
                    if (!player.isSwimming() || player.getPose() != org.bukkit.entity.Pose.SWIMMING) {
                        player.setSwimming(true);
                        player.setPose(org.bukkit.entity.Pose.SWIMMING, true);
                    }
                }
                return;
            }

            if (e.getTo() != null && e.getFrom().distanceSquared(e.getTo()) > 0.01) {
                dbdManager.handleMedkitPickup(player);
            }
        }
    }

    @EventHandler
    public void onPlayerDropItem(PlayerDropItemEvent e) {
        if (dbdEnabled && dbdManager != null) {
            if (dbdManager.isKiller(e.getPlayer().getUniqueId()) &&
                e.getItemDrop().getItemStack().getType() == org.bukkit.Material.IRON_SWORD) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onPlayerInteractEntity(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (dbdEnabled && dbdManager != null) {
            Player clicker = e.getPlayer();
            if (e.getRightClicked() instanceof Player) {
                Player clicked = (Player) e.getRightClicked();
                dbdManager.handlePlayerRightClick(clicker, clicked);
            }
        }
    }

    private boolean handleDBDCommand(CommandSender sender, String[] args) {
        if (!dbdEnabled) {
            sender.sendMessage(ChatColor.RED + "Dead by Daylight is disabled in config");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "=== Dead by Daylight Commands ===");
            sender.sendMessage(ChatColor.GRAY + "/dbd setspawn - Set spawn location");
            sender.sendMessage(ChatColor.GRAY + "/dbd setgamestart - Set game start location");
            sender.sendMessage(ChatColor.GRAY + "/dbd setexitportalpos1 - Set exit portal position 1");
            sender.sendMessage(ChatColor.GRAY + "/dbd setexitportalpos2 - Set exit portal position 2");
            sender.sendMessage(ChatColor.GRAY + "/dbd setarenacorner1 - Set arena corner 1 for medkit spawning");
            sender.sendMessage(ChatColor.GRAY + "/dbd setarenacorner2 - Set arena corner 2 for medkit spawning");
            sender.sendMessage(ChatColor.GRAY + "/dbd setdowntime <seconds> - Set down time");
            sender.sendMessage(ChatColor.GRAY + "/dbd setrevivetime <seconds> - Set revive time");
            sender.sendMessage(ChatColor.GRAY + "/dbd settimer <minutes> - Set game timer");
            sender.sendMessage(ChatColor.GRAY + "/dbd setminplayers <count> - Set min players");
            sender.sendMessage(ChatColor.GRAY + "/dbd setkillerfreezetime <seconds> - Set killer freeze time");
            sender.sendMessage(ChatColor.GRAY + "/dbd setsurvivorhealth <hits> - Set survivor max health");
            sender.sendMessage(ChatColor.GRAY + "/dbd sethitcooldown <milliseconds> - Set killer hit cooldown");
            sender.sendMessage(ChatColor.GRAY + "/dbd setgentime <seconds> - Set generator repair time");
            sender.sendMessage(ChatColor.GRAY + "/dbd setgensrequired <count> - Set generators needed");
            sender.sendMessage(ChatColor.GRAY + "/dbd addgen - Add generator at your location");
            sender.sendMessage(ChatColor.GRAY + "/dbd removegen - Remove generator at your location");
            sender.sendMessage(ChatColor.GRAY + "/dbd cleargens - Clear all generators");
            sender.sendMessage(ChatColor.GRAY + "/dbd start - Start game");
            sender.sendMessage(ChatColor.GRAY + "/dbd stop - Stop game");
            return true;
        }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "setspawn":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                dbdManager.setSpawn((Player) sender);
                return true;
            case "setgamestart":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                dbdManager.setGameStart((Player) sender);
                return true;
            case "setexitportalpos1":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                dbdManager.setExitPortalPos1((Player) sender);
                return true;
            case "setexitportalpos2":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                dbdManager.setExitPortalPos2((Player) sender);
                return true;
            case "setarenacorner1":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                dbdManager.setArenaCorner1((Player) sender);
                return true;
            case "setarenacorner2":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                dbdManager.setArenaCorner2((Player) sender);
                return true;
            case "setdowntime":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd setdowntime <seconds>");
                    return true;
                }
                try {
                    dbdManager.setDownTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "setrevivetime":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd setrevivetime <seconds>");
                    return true;
                }
                try {
                    dbdManager.setReviveTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "settimer":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd settimer <minutes>");
                    return true;
                }
                try {
                    dbdManager.setGameTimer(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "setgentime":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd setgentime <seconds>");
                    return true;
                }
                try {
                    dbdManager.setGenRepairTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "setgensrequired":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd setgensrequired <count>");
                    return true;
                }
                try {
                    dbdManager.setGensRequired(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "setminplayers":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd setminplayers <count>");
                    return true;
                }
                try {
                    dbdManager.setMinPlayers(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "setkillerfreezetime":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd setkillerfreezetime <seconds>");
                    return true;
                }
                try {
                    dbdManager.setKillerFreezeTime(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "setsurvivorhealth":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd setsurvivorhealth <hits>");
                    return true;
                }
                try {
                    dbdManager.setSurvivorMaxHealth(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "sethitcooldown":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /dbd sethitcooldown <milliseconds>");
                    return true;
                }
                try {
                    dbdManager.setHitCooldown(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number");
                }
                return true;
            case "addgen":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
                    return true;
                }
                dbdManager.addGenerator((Player) sender);
                return true;
            case "removegen":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players");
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
                sender.sendMessage(ChatColor.RED + "Unknown subcommand");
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
        }

        return completions;
    }
}
