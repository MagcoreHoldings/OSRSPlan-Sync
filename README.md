# OSRSPlan Sync

Links RuneLite to your account on [OSRSPlan](https://osrsplan.com), a free site with calculators for Old School RuneScape.

- **Calculators fill in by themselves.** Your levels, quests, Achievement Diaries, Combat Achievements and account facts such as boss kills, clue counts and Slayer points are there when you open a calculator.
- **Your Grand Exchange trades are kept for you.** What you buy and sell shows up in your portfolio, with the profit after tax.
- **You decide what is sent.** Everything is off until you turn it on. What you share is private to your OSRSPlan account, and you can stop or delete it at any time.

You need a free OSRSPlan account.

## Link your character

1. Open the plugin's settings (the gear), tick **Link to OSRSPlan** and accept RuneLite's notice.
2. If you are not logged in to the game yet, log in to the character you want to link.
3. Your browser opens with a code. Sign in to OSRSPlan and check that the code is the same as in the plugin's panel.
4. Choose what to share and approve. That's it: the link stays when you close RuneLite, hop worlds or play another character.

You can also scan the QR code in the panel with your phone, or type the code at [osrsplan.com/connect](https://osrsplan.com/connect). Only approve a code you asked for yourself. The plugin never asks for your game password.

## What is sent

Nothing about your game is sent before you approve. After that, only what you turned on goes to osrsplan.com, and nowhere else.

- **Grand Exchange offers:** the item, price, amounts and coins of your own eight offer slots, when something changes.
- **Calculator progress:** your XP in every skill, quests and miniquests, Achievement Diary and Combat Achievement tasks, and account facts: account type and membership, combat level, quest points, kudos, spellbook, collection log count, boss and raid completions, clue counts, Slayer points, streak, task and unlocks, points and unlocks from minigames and activities, claimed rewards, fairy rings used, sea charting, the town your house is in, a few quest choices, and your boats and their parts. It is sent once when you log in, then at most once an hour and only when something changed. **Sync now** in the panel sends it right away.

It never sends your bank, inventory, worn items, chat, where you are standing, or anything about other players.

> This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers

## When your progress is sent

The panel shows when your progress was last sent and when the next automatic sync is due. Hopping worlds, logging out and in, or pausing does not make it send more often.

Just finished a quest or gained a level and want it in a calculator now? Choose **Sync now**. You can use it once a minute. It says **Up to date** when nothing has changed.

## Several characters or computers

Link each character once. A character you have not linked sends nothing. Main and Hardcore Worlds have a link each.

You can link the same character on as many computers as you like. The one you are logged in on sends, and nothing is counted twice. If you go back to a computer you used within the last hour, choose **Sync now** there to send your progress right away.

## Pause or unlink

- **Pause** in the panel stops sending until you choose **Resume** or restart RuneLite. Progress then goes on with its next hourly sync.
- Turn off **Sync Grand Exchange offers** or **Sync calculator progress** to stop only that part. To turn a part on again, disconnect and link once more.
- Untick **Link to OSRSPlan** or choose **Disconnect** to end the link. If you untick it at the login screen, every character on this computer is unlinked. You can also remove a computer under **Connections** in your OSRSPlan account.
- Unlinking does not delete what was already sent. You can delete that in your OSRSPlan account.

## If something looks wrong

- **Retry GE sync:** OSRSPlan could not be reached. Choose it to send the waiting offers.
- **Needs review:** some offers may have been missed, for example after a lost connection. Check your trades on OSRSPlan.
- **This world cannot be synced:** seasonal, Deadman, beta, tournament and similar worlds are left out. Grand Exchange offers also pause on PvP worlds. Sending goes on by itself on your next ordinary world.
- **A calculator shows old numbers:** progress goes out at most once an hour by itself. Choose **Sync now**, then open the calculator again.
- **The last progress sync did not get through:** OSRSPlan could not be reached. The panel shows when it is tried again, or choose **Sync now**.
- **A calculator does not show something:** the game has not told RuneLite yet. Some counts only arrive once you do that activity or open its window.

## What is kept on your computer

The plugin keeps one small key file for each linked character, in `.runelite/plugin-data/osrsplan-sync`. The key can only send to OSRSPlan or end the link. It is not your game login. Unlinking deletes it.

What each request holds is described in `PROTOCOL.md`, next to the plugin's source code.
