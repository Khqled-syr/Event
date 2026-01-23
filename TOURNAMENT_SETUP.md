# Tournament Manager - Implementation Summary

## Overview
A complete Tournament Manager has been added to your Event plugin with team-based combat, customizable kits, and full PlaceholderAPI integration.

## Features Implemented

### Core Features
- ✅ **Two Teams System**: Red Team vs Blue Team
- ✅ **Team Color Prefixes**: Red team shows as "R [name]" in red, Blue team shows as "B [name]" in blue
- ✅ **Customizable Kit**: Add items to kit using `/tournament addkit`
- ✅ **Team Size Configuration**: Set how many players per team (1-10)
- ✅ **Match Duration**: Configurable match timer (30-3600 seconds)
- ✅ **Countdown System**: Configurable pre-match countdown (3-30 seconds)
- ✅ **Spectator System**: Dead players become spectators with invisibility and flight
- ✅ **Auto-elimination**: Players leaving during match count as eliminated
- ✅ **Win Conditions**: Team elimination or time expiration (draw)

### Location Settings
- ✅ Lobby spawn point
- ✅ Red team spawn point
- ✅ Blue team spawn point
- ✅ Spectator spawn point (for dead players and spectators)

### Message System
- ✅ Clean messages using CC.s() helper (no ChatColor deprecated)
- ✅ No bold text in messages
- ✅ No excessive symbols
- ✅ Team join announcements
- ✅ Elimination announcements
- ✅ Match start/end messages

### PlaceholderAPI Integration
All placeholders support both `%event_tournament_*%` and `%event_tourney_*%` formats:

#### Player Placeholders
- `%event_playername%` - Shows player name with colors (Red/Blue/Gray italic for spectators)
- `%event_tournament_player_health%` - Current player health

#### Team Placeholders
- `%event_tournament_red_players%` - Number of red team players alive
- `%event_tournament_blue_players%` - Number of blue team players alive
- `%event_tournament_red_team_list%` - Comma-separated list of red team players
- `%event_tournament_blue_team_list%` - Comma-separated list of blue team players

#### Match Placeholders
- `%event_tournament_state%` - Current state (LOBBY, COUNTDOWN, RUNNING, ENDED)
- `%event_tournament_match_duration%` - Time remaining (MM:SS format)
- `%event_tournament_match_duration_seconds%` - Time remaining in seconds
- `%event_tournament_winner%` - Winning team name
- `%event_tournament_loser%` - Losing team name
- `%event_tournament_is_running%` - true/false
- `%event_tournament_is_red%` - true if player is on red team
- `%event_tournament_is_blue%` - true if player is on blue team
- `%event_tournament_is_spectator%` - true if player is spectating

### Scoreboard
A dedicated tournament scoreboard has been added to `config.yml`:
```yaml
scoreboard:
  tournament:
    title: '&6&lTOURNAMENT'
    lines:
      - ''
      - '&f⏱ Time: &e%event_tournament_match_duration%'
      - ''
      - '&c&lRed Team &7(%event_tournament_red_players%)'
      - '&c%event_tournament_red_team_list%'
      - ''
      - '&9&lBlue Team &7(%event_tournament_blue_players%)'
      - '&9%event_tournament_blue_team_list%'
      - ''
      - '&7State: &f%event_tournament_state%'
      - ''
      - '&6mchangout.net'
```

## Commands

### Admin Commands
All commands require `event.tournament` permission (default: op)

#### Setup Commands
- `/tournament setspawn` - Set lobby spawn location
- `/tournament setredspawn` - Set red team spawn location
- `/tournament setbluespawn` - Set blue team spawn location
- `/tournament setspectatorspawn` - Set spectator spawn location

#### Configuration Commands
- `/tournament setteamsize <size>` - Set team size (1-10)
- `/tournament setduration <seconds>` - Set match duration (30-3600)
- `/tournament setcountdown <seconds>` - Set countdown time (3-30)

#### Kit Commands
- `/tournament addkit` - Add held item to the kit
- `/tournament clearkit` - Clear all items from kit
- `/tournament showkit` - Display current kit items

#### Match Commands
- `/tournament start` - Start a tournament match
- `/tournament stop` - Force stop current match

### Player Commands
- `/tournament joinred` - Join the red team
- `/tournament joinblue` - Join the blue team

**Aliases**: `/tourney` can be used instead of `/tournament`

## Configuration (config.yml)

```yaml
tournament:
  enabled: true
  team-size: 1
  countdown: 5
  match-duration: 300
```

## How to Use

### 1. Initial Setup
1. Set all spawn locations:
   ```
   /tournament setspawn
   /tournament setredspawn
   /tournament setbluespawn
   /tournament setspectatorspawn
   ```

2. Configure match settings:
   ```
   /tournament setteamsize 2
   /tournament setduration 300
   /tournament setcountdown 5
   ```

3. Create a kit:
   ```
   Hold each item and run: /tournament addkit
   /tournament showkit (to verify)
   ```

### 2. Running a Match
1. Players join teams:
   ```
   /tournament joinred
   /tournament joinblue
   ```

2. Start the match:
   ```
   /tournament start
   ```

3. The match will:
   - Show a countdown with titles and sounds
   - Teleport teams to their spawns
   - Give them the kit
   - Start the fight
   - Track eliminations
   - Announce winner after one team is eliminated or time expires

### 3. During Match
- Players who die become spectators (invisible, can fly)
- Players who leave count as eliminated
- Spectators respawn at spectator spawn location
- Time remaining shows on scoreboard

### 4. Match End
- Winner is announced
- Players are teleported to lobby after 5 seconds
- Teams are cleared for next match

## Color Coding
- **Red Team**: Red names and prefix "R [name]"
- **Blue Team**: Blue names and prefix "B [name]"
- **Spectators**: Gray italic names

## Event Integration
- Death handling: Integrated with main Event class
- Quit handling: Players leaving during match are eliminated
- Respawn handling: Dead players respawn at spectator spawn
- Priority: Tournament takes precedence over DBD and HS when active

## Technical Details
- Uses Bukkit Team system for name prefixes
- Countdown uses BukkitRunnable with titles and sounds
- Game loop checks for win conditions every second
- Spectators get invisibility potion effect
- All messages use CC.s() for color translation
- No deprecated ChatColor usage in new code
- Clean task cancellation on match end

## Files Modified/Created
1. **TournamentManager.java** - Main tournament logic (NEW)
2. **Event.java** - Added tournament integration
3. **EventPlaceholders.java** - Added tournament placeholders
4. **EventScoreboardManager.java** - Added tournament scoreboard
5. **plugin.yml** - Added tournament command and permission
6. **config.yml** - Added tournament configuration and scoreboard

## Notes
- Tournament is enabled by default in config
- Requires PlaceholderAPI for placeholder support
- Compatible with existing DBD and HS systems
- Tournament takes priority when active
- All deprecation warnings are cosmetic (code works fine)
