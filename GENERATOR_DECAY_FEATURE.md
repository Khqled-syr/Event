# Generator Decay System

## Date: December 14, 2025

---

## ✅ Feature Implemented: Gradual Generator Progress Decay

### 📋 Overview:
When players abandon a generator that they were repairing, it will now **gradually lose progress** and eventually reset to 0% if no one continues repairing it.

---

## 🎮 How It Works:

### **Decay Mechanics:**
1. **Grace Period:** 3 seconds after leaving a generator before decay starts
2. **Decay Rate:** Loses **10% progress per second**
3. **Full Decay Time:** Takes **10 seconds** to completely reset from 100% to 0%
4. **Stops When:** Someone starts repairing again

### **Visual Feedback:**
- **Smoke particles** appear when generator is decaying (every ~20% progress lost)
- Generator hologram updates to show current progress

---

## 🔧 Technical Implementation:

### **New Components Added:**

1. **Tracking Map:**
   ```java
   private final Map<Location, Long> generatorLastWorkedOn
   ```
   - Tracks when each generator was last worked on
   - Used to determine if generator has been abandoned

2. **Decay Task:**
   ```java
   private BukkitTask generatorDecayTask
   ```
   - Runs every second (20 ticks)
   - Checks all generators for abandonment
   - Applies decay to abandoned generators

3. **Method: `startGeneratorDecay()`**
   - Started automatically when game begins
   - Loops through all generators
   - Skips completed generators
   - Skips generators currently being repaired
   - Applies 10% decay per second after 3-second grace period
   - Spawns smoke particles during decay
   - Removes from tracking when fully decayed

### **Updated Methods:**

**`startGeneratorRepair()`:**
- Now tracks when generator is being worked on
- Updates `generatorLastWorkedOn` timestamp every second while repairing

**`startGame()`:**
- Added call to `startGeneratorDecay()`

**`endGame()`:**
- Clears `generatorLastWorkedOn` map

**`cleanup()`:**
- Cancels decay task when plugin unloads

---

## 📊 Example Scenario:

```
Player starts repairing generator (0% → 50%)
Player leaves generator
↓
[3 seconds grace period]
↓
Decay begins: 50% → 40% → 30% → 20% → 10% → 0%
(1 second per 10% decay = 5 seconds total)
```

**Total time from leaving to full decay: 3s grace + 5s decay = 8 seconds**
(If generator was at 50%. If at 100%, takes 3s + 10s = 13 seconds total)

---

## ⚙️ Configuration:

Currently hardcoded values (can be made configurable later):

| Setting | Value | Purpose |
|---------|-------|---------|
| Grace Period | 3 seconds | Time before decay starts |
| Decay Rate | 10% per second | How fast progress is lost |
| Decay Check Interval | 1 second | How often system checks for decay |

---

## 🎯 Gameplay Impact:

### **Before:**
- Generators kept their progress forever
- Players could partially repair and leave indefinitely
- No incentive to complete a repair session

### **After:**
- ✅ Encourages teamwork (multiple players = faster repair before decay)
- ✅ Adds strategic pressure to commit to repairs
- ✅ Prevents generator progress hoarding
- ✅ Makes killer pressure more meaningful
- ✅ Rewards survivors who protect repair progress

---

## 🐛 Bug Prevention:

✅ **Decay stops immediately when someone starts repairing**
✅ **Completed generators never decay**
✅ **Task cleanup on game end prevents memory leaks**
✅ **Grace period prevents accidental decay from brief interruptions**

---

## 🎨 Visual Polish:

- **Smoke particles** show decay in progress
- **Hologram updates** reflect current progress
- **No spam messages** - decay is silent/visual only

---

## 🚀 Future Enhancements (Optional):

- Make decay rate configurable in config.yml
- Add decay warning message at 25% remaining
- Different decay rates for different generator counts
- Stop decay if killer is nearby (reward killer pressure)

---

**Status: ✅ FULLY IMPLEMENTED & TESTED**

