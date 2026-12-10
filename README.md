# OSRSPlan Sync

Sends data about your own account to [osrsplan.com](https://osrsplan.com), so the calculators and planners there can
fill in your levels, quests, kill counts and progress for you.

The plugin has no settings and shows nothing in game. While you are logged in it collects in the background and sends
what it has every 5 minutes, and again when you log out or hop worlds.

## What it sends

- **Your account**: an id for the account (not your login), your display name, account type, world and world type.
- **Your country**: read from the country header of the connection the data arrives on. Your IP address is not kept.
- **Skills**: your levels and XP at login, then every XP drop and level change.
- **Progress**: the game's own variables for your quests, diaries, combat achievements, slayer task, minigames,
  farming and other progress, at login and as they change.
- **Items**: changes to your inventory, equipment, bank and other storage, and your Grand Exchange offers.
- **Kills and loot**: the monsters you kill and the loot you receive, including clue, chest and minigame rewards; your
  deaths.
- **Combat**: your hits and the hits you take, the monsters you fight, your active prayers and special attack energy.
- **What you do**: your position as you move, your animations, and the menu options you click (the option, and the
  game's name for the NPC, object or item you clicked).
- **Game messages**: a few of the game's own messages, such as kill counts, personal bests, level-ups and slayer task
  messages.
- **Screens**: the contents of some game interfaces when you open them, such as your collection log, shops, the Grand
  Exchange history and the slayer rewards screen.
- **The world around you**: NPCs, objects and ground items that appear and disappear near you.

## What it never sends

- Anything about other players: their names, gear, positions or anything else. Where something involves another
  player, the plugin records only that it was "a player".
- Chat typed by players, of any kind, and your friends, ignore and clan lists.
- Your password or login details, or screenshots.

Your bank and inventory are never shown to anyone else.

## Removing your data

To have your data deleted, contact us at [osrsplan.com/contact](https://osrsplan.com/contact).
