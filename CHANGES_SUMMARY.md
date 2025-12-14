# Changes Summary

## December 14, 2025 - Role-Specific Scoreboards

### ✨ New Features
- **Role-Specific DBD Scoreboards**
  - Separate scoreboard for **Killers** (`dbd-killer`)
  - Separate scoreboard for **Survivors** (`dbd-survivor`)
  - Default scoreboard for **Spectators** (`dbd`)
  - Each role sees relevant information only
  
- **Killer Scoreboard Shows:**
  - Objective: "Eliminate all survivors!"
  - Generators completed (to track survivor progress)
  - Survivor counts (alive/downed/escaped)
  - No health display (not relevant for killer)

- **Survivor Scoreboard Shows:**
  - Health hearts display
  - Generator progress
  - Teammate status
  - Killer name

### 🐛 Bug Fixes
- **Fixed Empty Lines in Scoreboard**
  - Intentional empty lines from config.yml now display correctly
  - `hide-empty-lines` only hides lines that become empty after placeholder processing
  - Allows proper spacing between sections

- **Fixed Health Hearts Color Codes**
  - Heart symbols now display with proper colors (red/gray)
  - Changed from `&` to `§` color codes in placeholder output

### 🎨 Visual Enhancements
- **Improved DBD Scoreboard Design**
  - Added bold section headers with icons
  - Better spacing and organization
  - Heart icons for health display
  - Creative use of Unicode symbols (⚔, ⏱, ⚡, ♥, 👥, ↑, ↓, ★)
  - Cleaner layout with proper indentation

### ✨ New Features
- **Dynamic Health Hearts Display**
  - New placeholder: `%event_dbd_survivor_health_hearts%`
  - Shows health as colored heart symbols
  - Red hearts (❤) for current health
  - Gray hearts (❤) for lost health
  - Automatically scales with `/dbd setsurvivorhealth` value

### 📝 Example Design
```
⚔ DEAD BY DAYLIGHT ⚔

⏱ TIME
  05:30

♥ YOUR HEALTH
  ❤❤❤

⚡ GENERATORS
  2 / 5

👥 SURVIVORS
  ↑ Alive: 3
  ↓ Downed: 1
  ★ Escaped: 0

⚔ KILLER
  Notch
```

---

## December 14, 2025 - PlaceholderAPI & Dynamic Scoreboard Implementation

### 🎯 Major Features Added
1. **PlaceholderAPI Integration**
   - Complete PAPI expansion with 30+ placeholders
   - Support for both DBD and Hide & Seek games
   - Real-time data updates

2. **Dynamic Scoreboard System**
   - Configurable from config.yml
   - Automatic game detection (DBD/HS/Lobby)
   - Dynamic line hiding for empty placeholders
   - Preserves existing scoreboard features (health display, teams)
   - Color code support with `&` character

### 📝 Files Modified
- `Event.java` - Added manager getters and PlaceholderAPI registration
- `DBDManager.java` - Added getter methods for game stats
- `EventPlaceholders.java` - Uncommented and completed with all placeholders
- `config.yml` - Added comprehensive scoreboard configuration

### 📄 Files Created
- `EventScoreboardManager.java` - New scoreboard management system
- `PLACEHOLDERS_AND_SCOREBOARD_GUIDE.md` - Complete documentation

### 🔧 Technical Details
- Non-breaking changes - existing features fully preserved
- Efficient update system (configurable interval)
- Safe scoreboard handling to avoid conflicts
- Per-player placeholder support

### ✅ Testing Checklist
- [ ] PlaceholderAPI expansion registers on startup
- [ ] Scoreboard appears for all players
- [ ] Timer placeholders update correctly during game
- [ ] Empty lines hide when configured
- [ ] Health display still works (belowname)
- [ ] Team colors/prefixes still work
- [ ] Config reloads work properly

### 📋 Available Placeholders
#### DBD (19 placeholders)
- Game state, survivors alive/downed/escaped
- Generator progress, time remaining
- Player roles (killer/survivor/spectator)
- Player-specific data (health, downed status)

#### Hide & Seek (10 placeholders)
- Game state, hiders/seekers count
- Time remaining, player roles
- Total players in game

### 🚀 Usage
See `PLACEHOLDERS_AND_SCOREBOARD_GUIDE.md` for complete documentation including:
- All available placeholders with examples
- Scoreboard configuration guide
- Color codes reference
- Example configurations
- Troubleshooting tips
