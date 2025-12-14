# PlaceholderAPI and Scoreboard Implementation Guide

## Overview
This plugin now includes comprehensive PlaceholderAPI support and a dynamic scoreboard system that can be configured from `config.yml`. The scoreboard automatically shows/hides lines based on game state and supports all PlaceholderAPI placeholders including color codes.

## Features Implemented

### ✅ PlaceholderAPI Expansion
- Complete integration with PlaceholderAPI
- Works with any plugin that supports PAPI (e.g., FeatherBoard, CMI, etc.)
- All placeholders support both DBD and Hide & Seek games

### ✅ Dynamic Scoreboard
- Automatically updates every second (configurable)
- Different scoreboard layouts for DBD, Hide & Seek, and Lobby
- Supports PlaceholderAPI placeholders in scoreboard lines
- Hide empty lines option for cleaner display when timers aren't running
- Preserves existing scoreboard features (health display, teams, etc.)
- Color code support using `&` character

### ✅ Configuration-Based
- All scoreboard content editable from `config.yml`
- No code changes needed to modify scoreboard appearance
- Can enable/disable scoreboard system entirely

---

## Available Placeholders

### Dead by Daylight Placeholders
Use these placeholders anywhere PlaceholderAPI is supported:

| Placeholder | Description | Example Output |
|------------|-------------|----------------|
| `%event_dbd_state%` | Current game state | LOBBY, RUNNING, ENDED, COUNTDOWN |
| `%event_dbd_survivors_alive%` | Number of survivors alive | 3 |
| `%event_dbd_survivors_downed%` | Number of downed survivors | 1 |
| `%event_dbd_survivors_escaped%` | Number of escaped survivors | 0 |
| `%event_dbd_generators_completed%` | Generators completed | 2 |
| `%event_dbd_generators_required%` | Generators needed | 5 |
| `%event_dbd_generators_left%` | Generators remaining | 3 |
| `%event_dbd_time_left%` | Time remaining (MM:SS) | 05:30 |
| `%event_dbd_time_left_seconds%` | Time remaining in seconds | 330 |
| `%event_dbd_is_killer%` | Is player the killer? | true/false |
| `%event_dbd_is_survivor%` | Is player a survivor? | true/false |
| `%event_dbd_is_spectator%` | Is player spectating? | true/false |
| `%event_dbd_is_downed%` | Is player downed? | true/false |
| `%event_dbd_is_running%` | Is game running? | true/false |
| `%event_dbd_is_lobby%` | Is in lobby? | true/false |
| `%event_dbd_enabled%` | Is DBD enabled? | Enabled/Disabled |
| `%event_dbd_total_survivors%` | Total survivors in game | 4 |
| `%event_dbd_killer_name%` | Name of the killer | Steve |
| `%event_dbd_survivor_health%` | Player's health (if survivor) | 3 |
| `%event_dbd_survivor_health_hearts%` | Player's health as hearts (if survivor) | &c❤&c❤&7❤ |

### Hide and Seek Placeholders

| Placeholder | Description | Example Output |
|------------|-------------|----------------|
| `%event_hs_state%` | Current game state | LOBBY, HIDING, SEEKING |
| `%event_hs_hiders%` | Number of hiders alive | 5 |
| `%event_hs_seekers%` | Number of seekers | 2 |
| `%event_hs_time_left%` | Time remaining (MM:SS) | 03:45 |
| `%event_hs_time_left_seconds%` | Time remaining in seconds | 225 |
| `%event_hs_is_seeker%` | Is player a seeker? | true/false |
| `%event_hs_is_hider%` | Is player a hider? | true/false |
| `%event_hs_is_spectator%` | Is player spectating? | true/false |
| `%event_hs_enabled%` | Is HS enabled? | Enabled/Disabled |
| `%event_hs_players%` | Total players in game | 7 |

---

## Scoreboard Configuration

### Basic Structure
The scoreboard configuration is located in `config.yml` under the `scoreboard:` section.

```yaml
scoreboard:
  enabled: true                    # Enable/disable scoreboard system
  update-interval: 20              # Update frequency in ticks (20 = 1 second)
  
  lobby:                           # Scoreboard when no game is running
    title: "&6&lEVENT LOBBY"
    lines:
      - ""
      - "&e⚔ Available Games:"
      # ... more lines
  
  dbd:                             # DBD scoreboard
    title: "&c&lDEAD BY DAYLIGHT"
    hide-empty-lines: true         # Hide empty placeholder lines
    lines:
      - ""
      - "&f⏱ Time: &a%event_dbd_time_left%"
      # ... more lines
  
  hs:                              # Hide & Seek scoreboard
    title: "&e&lHIDE AND SEEK"
    lines:
      - ""
      - "&f⏱ Time Left: &a%event_hs_time_left%"
      # ... more lines
```

### Color Codes
Use `&` followed by a character for colors:

| Code | Color | Code | Color |
|------|-------|------|-------|
| `&0` | Black | `&8` | Dark Gray |
| `&1` | Dark Blue | `&9` | Blue |
| `&2` | Dark Green | `&a` | Green |
| `&3` | Dark Aqua | `&b` | Aqua |
| `&4` | Dark Red | `&c` | Red |
| `&5` | Dark Purple | `&d` | Light Purple |
| `&6` | Gold | `&e` | Yellow |
| `&7` | Gray | `&f` | White |
| `&l` | **Bold** | `&m` | ~~Strikethrough~~ |
| `&n` | Underline | `&o` | *Italic* |
| `&r` | Reset | | |

### Dynamic Line Hiding
When `hide-empty-lines: true` is set for DBD, any line that becomes empty (e.g., when timer isn't running) will be automatically removed from the scoreboard. This creates a cleaner display.

**Example:**
- **In Lobby**: Timer line is empty → line is hidden
- **During Game**: Timer shows "05:30" → line is displayed

---

## Example Scoreboard Configurations

### Role-Specific DBD Scoreboards

The plugin now supports different scoreboards for Killers, Survivors, and Spectators!

#### Survivor Scoreboard
Shows health hearts and teammate status:
```yaml
dbd-survivor:
  title: "&b&l⚔ SURVIVOR ⚔"
  hide-empty-lines: true
  lines:
    - ""
    - "&f&l⏱ TIME"
    - "  &a%event_dbd_time_left%"
    - ""
    - "&c&l♥ YOUR HEALTH"
    - "  %event_dbd_survivor_health_hearts%"
    - ""
    - "&e&l⚡ GENERATORS"
    - "  &a%event_dbd_generators_completed% &7/ &e%event_dbd_generators_required%"
    - ""
    - "&b&l👥 TEAMMATES"
    - "  &a↑ Alive: &f%event_dbd_survivors_alive%"
    - "  &e↓ Downed: &f%event_dbd_survivors_downed%"
    - "  &2★ Escaped: &f%event_dbd_survivors_escaped%"
    - ""
    - "&4&l⚔ KILLER"
    - "  &c%event_dbd_killer_name%"
    - ""
```

#### Killer Scoreboard
Shows objective and survivor tracking:
```yaml
dbd-killer:
  title: "&4&l⚔ KILLER ⚔"
  hide-empty-lines: true
  lines:
    - ""
    - "&f&l⏱ TIME"
    - "  &a%event_dbd_time_left%"
    - ""
    - "&c&l🗡 YOUR OBJECTIVE"
    - "  &fEliminate all survivors!"
    - ""
    - "&e&l⚡ GENERATORS"
    - "  &c%event_dbd_generators_completed% &7/ &e%event_dbd_generators_required% &acompleted"
    - ""
    - "&b&l👥 SURVIVORS"
    - "  &a↑ Alive: &f%event_dbd_survivors_alive%"
    - "  &e↓ Downed: &f%event_dbd_survivors_downed%"
    - "  &2★ Escaped: &f%event_dbd_survivors_escaped%"
    - ""
```

### Default DBD Scoreboard (Spectators)
```yaml
dbd:
  title: "&c&l⚔ DEAD BY DAYLIGHT ⚔"
  hide-empty-lines: true
  lines:
    - ""
    - "&f&l⏱ TIME"
    - "  &a%event_dbd_time_left%"
    - ""
    - "&c&l♥ YOUR HEALTH"
    - "  %event_dbd_survivor_health_hearts%"
    - ""
    - "&e&l⚡ GENERATORS"
    - "  &a%event_dbd_generators_completed% &7/ &e%event_dbd_generators_required%"
    - ""
    - "&b&l👥 SURVIVORS"
    - "  &a↑ Alive: &f%event_dbd_survivors_alive%"
    - "  &e↓ Downed: &f%event_dbd_survivors_downed%"
    - "  &2★ Escaped: &f%event_dbd_survivors_escaped%"
    - ""
    - "&4&l⚔ KILLER"
    - "  &c%event_dbd_killer_name%"
    - ""
```

### Minimal DBD Scoreboard
```yaml
dbd:
  title: "&c&lDBD"
  hide-empty-lines: true
  lines:
    - "&f⏱ %event_dbd_time_left%"
    - "&a↑%event_dbd_survivors_alive% &c↓%event_dbd_survivors_downed%"
    - "&e⚡%event_dbd_generators_completed%/%event_dbd_generators_required%"
```

### Detailed DBD Scoreboard
```yaml
dbd:
  title: "&c&l⚔ DEAD BY DAYLIGHT ⚔"
  hide-empty-lines: true
  lines:
    - ""
    - "&f&l⏱ Time Remaining"
    - "  &a%event_dbd_time_left%"
    - ""
    - "&f&l👥 Survivors Status"
    - "  &a✓ Alive: %event_dbd_survivors_alive%"
    - "  &c✗ Downed: %event_dbd_survivors_downed%"
    - "  &e★ Escaped: %event_dbd_survivors_escaped%"
    - ""
    - "&f&l⚡ Generator Progress"
    - "  &e%event_dbd_generators_completed%&7/&e%event_dbd_generators_required% &fcompleted"
    - ""
    - "&f&l🔪 Killer"
    - "  &c%event_dbd_killer_name%"
    - ""
    - "&7mc.yourserver.net"
```

### Colorful Hide & Seek Scoreboard
```yaml
hs:
  title: "&e&l🔍 HIDE AND SEEK 🔍"
  lines:
    - ""
    - "&f⏱ &6Time: &a%event_hs_time_left%"
    - ""
    - "&e👁 Seekers: &c%event_hs_seekers%"
    - "&a🙈 Hiders: &e%event_hs_hiders%"
    - ""
    - "&7Phase: &f%event_hs_state%"
    - ""
```

---

## Technical Details

### How It Works
1. **Scoreboard Manager**: Runs a repeating task that updates all online players' scoreboards
2. **Game Detection**: Automatically detects which game (DBD/HS) is active and switches layouts
3. **Placeholder Processing**: Applies PlaceholderAPI to replace all placeholders with live values
4. **Preservation**: Uses the player's existing scoreboard to avoid conflicts with health displays and teams

### Important Notes
- ✅ **Does NOT break existing features**: Health display, team prefixes, and collision rules are preserved
- ✅ **Per-player placeholders**: Each player sees their own stats (e.g., their health, their role)
- ✅ **Automatic cleanup**: Scoreboard is properly cleaned up when plugin disables
- ✅ **Performance optimized**: Uses efficient update intervals and only updates when needed

### Compatibility
- ✅ Works with existing health display (belowname HP)
- ✅ Works with killer/survivor team colors
- ✅ Works with nametag visibility settings
- ✅ Compatible with other scoreboard plugins (if they use different objective names)

---

## Usage Examples

### In External Plugins
If you want to use these placeholders in other plugins (like holograms, tab lists, etc.):

**Hologram Example:**
```yaml
lines:
  - "&c&lDBD Stats"
  - "&fSurvivors: &a%event_dbd_survivors_alive%"
  - "&fGens: &e%event_dbd_generators_completed%/%event_dbd_generators_required%"
```

**Tab List Example:**
```yaml
header: "&c&lDEAD BY DAYLIGHT\n&7Time: %event_dbd_time_left%"
footer: "&aSurvivors: %event_dbd_survivors_alive% &7| &cDowned: %event_dbd_survivors_downed%"
```

**Chat Format Example:**
```yaml
# In chat plugin config
format: "%event_dbd_is_killer:&c[KILLER] :%%player_name%: %message%"
```

---

## Troubleshooting

### Scoreboard not showing?
1. Check if `scoreboard.enabled: true` in config.yml
2. Ensure PlaceholderAPI plugin is installed
3. Type `/papi ecloud download Event` if expansion not registered

### Placeholders showing as text?
1. Verify PlaceholderAPI is installed and running
2. Reload the plugin: `/reload confirm`
3. Check placeholder spelling (they're case-sensitive)

### Health display disappeared?
This shouldn't happen with the new implementation, but if it does:
1. Stop the game with `/dbd stop`
2. Reload the plugin
3. The scoreboard now preserves all existing objectives

### Empty lines not hiding?
1. Check `hide-empty-lines: true` is set for DBD
2. Ensure the line actually becomes empty (test with `/dbd start`)
3. Remember: This only works for DBD, not HS or Lobby

---

## Future Enhancements (Ideas)
- Animated scoreboard titles
- Conditional line display based on player role
- Scoreboard transitions/effects
- Per-game-mode placeholder prefixes
- Integration with other minigame modes

---

## Support
If you encounter any issues:
1. Check this guide first
2. Verify your config.yml syntax (use YAML validator)
3. Check server console for errors
4. Make sure PlaceholderAPI is up to date

**Created**: December 14, 2025
**Plugin Version**: 1.0
**Author**: Levaii

