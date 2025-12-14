# Testing Checklist for Role-Specific Scoreboards

## ✅ Changes Made:
1. **Removed all Unicode symbols** (⚔, ⏱, ⚡, ♥, 👥, 🗡, ↑, ↓, ★)
2. **Fixed capitalization** - "Generators" instead of "GENERATORS", etc.
3. **Added debug logging** to help identify issues
4. **Role-specific scoreboards configured** in config.yml

---

## 🧪 How to Test:

### Step 1: Build & Install
```bash
# Build the plugin
./gradlew build

# Copy Event-1.0.jar from build/libs/ to your server's plugins folder
# Restart the server (NOT just reload!)
```

### Step 2: Start a DBD Game
```
/dbd setspawn
/dbd setgamestart
/dbd addgen (on a block)
/dbd start
```

### Step 3: Check Scoreboards

**As Killer:**
- Title should show: **KILLER** (in red)
- Should see: Time, Your Objective, Generators, Survivors
- Should NOT see: Health hearts

**As Survivor:**
- Title should show: **SURVIVOR** (in aqua/cyan)
- Should see: Time, Your Health (with hearts), Generators, Teammates, Killer
- Hearts should be colored (red for health, gray for lost health)

**As Spectator:**
- Title should show: **DEAD BY DAYLIGHT** (in red)
- Should see: Time, Generators, Survivors, Killer

---

## 🐛 Troubleshooting:

### Issue: Same scoreboard for everyone
**Possible causes:**
1. Server not restarted after plugin update
2. Config not saved properly
3. Game not actually started

**Solutions:**
- Stop server completely
- Delete old Event jar
- Copy new Event jar
- Start server
- Start a DBD game with `/dbd start`

### Issue: Health hearts showing as text
**Cause:** Color codes not translating

**Solution:** Already fixed in the code, rebuild plugin

### Issue: Empty lines not working
**Cause:** Was filtering out intentional empty lines

**Solution:** Already fixed in the code, rebuild plugin

---

## 📝 Config Structure

Your config should have these three sections:

```yaml
scoreboard:
  dbd:           # Spectators/default
  dbd-survivor:  # For survivors
  dbd-killer:    # For killers
```

Make sure:
- ✅ Indentation is correct (2 spaces)
- ✅ No tabs used
- ✅ Keys have dashes: `dbd-survivor` not `dbd_survivor`

---

## 🔍 Debug Info

When you start the server and game, check `logs/latest.log` for:
- `Killer scoreboard lines empty` - means config not loading
- `Survivor scoreboard lines empty` - means config not loading
- PlaceholderAPI expansion registered

---

## ✨ Expected Results:

### Killer Scoreboard:
```
KILLER

Time
  05:30

Your Objective
  Eliminate all survivors!

Generators
  2 / 5 completed

Survivors
  Alive: 3
  Downed: 1
  Escaped: 0
```

### Survivor Scoreboard:
```
SURVIVOR

Time
  05:30

Your Health
  ❤❤❤

Generators
  2 / 5

Teammates
  Alive: 3
  Downed: 1
  Escaped: 0

Killer
  Notch
```

---

## 📞 If Still Not Working:

1. Check server console for errors
2. Verify PlaceholderAPI is installed
3. Make sure you're testing IN a game (not lobby)
4. Try `/reload confirm` after config changes
5. Check that role detection is working:
   - Killer should have RED [KILLER] prefix
   - Survivors should be in AQUA team

