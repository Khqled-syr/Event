# Tournament Quick Reference

## Quick Setup (First Time)
```
/tournament setspawn
/tournament setredspawn
/tournament setbluespawn
/tournament setspectatorspawn
/tournament setteamsize 1
/tournament setduration 300
/tournament addkit (hold item, repeat for each item)
```

## Starting a Match
```
Players: /tournament joinred or /tournament joinblue
Admin: /tournament start
```

## All Commands
```
/tournament help              - Show all commands
/tournament setspawn          - Set lobby spawn
/tournament setredspawn       - Set red team spawn
/tournament setbluespawn      - Set blue team spawn
/tournament setspectatorspawn - Set spectator spawn
/tournament setteamsize <#>   - Set team size (1-10)
/tournament setduration <#>   - Set match duration in seconds
/tournament setcountdown <#>  - Set countdown time in seconds
/tournament addkit            - Add held item to kit
/tournament clearkit          - Clear kit
/tournament showkit           - Show kit
/tournament joinred           - Join red team
/tournament joinblue          - Join blue team
/tournament start             - Start match
/tournament stop              - Stop match
```

## PlaceholderAPI (Top 10)
```
%event_playername%                       - Player name with team color
%event_tournament_match_duration%        - Time remaining (MM:SS)
%event_tournament_red_players%           - Red team alive
%event_tournament_blue_players%          - Blue team alive
%event_tournament_state%                 - Match state
%event_tournament_winner%                - Winner team
%event_tournament_red_team_list%         - Red team names
%event_tournament_blue_team_list%        - Blue team names
%event_tournament_is_red%                - true/false
%event_tournament_is_blue%               - true/false
```

## Color Codes
- Red Team: &c prefix "R [name]"
- Blue Team: &9 prefix "B [name]"
- Spectators: &7&o (gray italic)

## Match Flow
1. Players join teams (lobby only)
2. Admin starts match
3. Countdown displays (with titles and sounds)
4. Players teleport to spawns
5. Kit given to all players
6. Fight begins
7. Eliminated players become spectators
8. Match ends when one team eliminated or time expires
9. Winner announced
10. 5 second delay, then reset to lobby

## Config (config.yml)
```yaml
tournament:
  enabled: true
  team-size: 1
  countdown: 5
  match-duration: 300
```

## Permissions
- `event.tournament` - All tournament commands (default: op)

## Aliases
- `/tourney` = `/tournament`
