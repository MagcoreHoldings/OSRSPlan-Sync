# OSRSPlan Sync

Links RuneLite to your account on [OSRSPlan](https://osrsplan.com), a free site with calculators for Old School RuneScape.

- **Calculators fill in by themselves.** Your levels, quests, Achievement Diaries, Combat Achievements and account facts such as boss kills, clue counts and Slayer points are there when you open a calculator.
- **Your Grand Exchange trades are kept for you.** What you buy and sell shows up in your portfolio, with the profit after tax.
- **You decide what is sent.** Everything is off until you turn it on. What you share is private to your OSRSPlan account, and you can stop or delete it at any time.

It needs a free OSRSPlan account. It never reads your bank, inventory, worn items, chat, where you are standing, or anything about other players.

## When it sends

With calculator progress enabled and approved, the plugin sends a snapshot once your character has loaded. It checks again every minute. A change to an Achievement Diary or Combat Achievement task list can prompt an earlier check. Changes within two seconds are grouped into one check. Only a changed snapshot is sent. A character stays linked after you close RuneLite, log out, hop worlds or play another character. The panel shows the last confirmed update for each permission in local time.

With GE offers enabled and approved, the plugin sends the opening state of all eight slots after login settles, then sends changes. When an offer completes, the game briefly reports it as full but still running; the plugin waits for the finished state and sends only that. If it does not arrive within a few game ticks, the plugin reads the slots again. It keeps up to 256 observations in memory, including the batch awaiting confirmation. After three temporary failures, GE offers show **Paused**. Wait for **Retry GE sync** to appear, then select it. This retries the same batch first. After an interruption or a full queue, the plugin marks a gap and sends the current slots again. **Needs review** means you should check the trades on OSRSPlan.

## Connect

1. Open the plugin's settings (the gear) and tick **Link to OSRSPlan**, the first option. RuneLite shows the notice below and asks you to confirm. The OSRSPlan panel opens and your browser opens with the code. If neither sharing option is on, both are turned on first, and you choose what to share on the approval page. If one is already on, only that one is requested.
2. If you are not logged in, the panel asks you to log in to the character you want to link. Your browser then opens by itself. Untick the setting or select **Cancel** to stop waiting. You can also start from the two-arrow panel with **Connect**, which does the same.
3. Use the browser that opens, scan the QR code on a second device, or visit [osrsplan.com/connect](https://osrsplan.com/connect) and enter the code. The QR is generated locally. All three options use the same request, valid for up to ten minutes.
4. Sign in on the website. Compare the code with your own panel, check the character, the game (main or Hardcore Worlds) and what will be sent. Approve only a request you started. Opening a link is not approval. Never enter a game password into the plugin.

The tick shows whether this character is linked or being linked. At the login screen it shows whether any character is linked on this computer. Untick it to disconnect; at the login screen that ends the link of every character on this computer. It goes off by itself when you cancel, decline or disconnect, when the code expires, and when the link was removed on OSRSPlan. The tick only shows the state: one that is copied from another computer or profile never opens a browser, makes a link or ends one. A settings page that is already open can show old ticks, so close and reopen it. All settings are off by default. Turning on a sharing option alone does not contact OSRSPlan; it opens the panel, where **Connect** is.

> This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers

## Several characters and several computers

Each character has its own link, and so has each market. Log in to a linked character and it goes on by itself; a character without a link sends nothing.

You can link the same character on as many computers as you like. Connect once on each. The computer where the character is logged in sends, and nothing is counted twice when you change. OSRSPlan lists the computers under Connections, each with its own **Disconnect**. The plugin does not send the name of your computer.

## What is stored on your computer

To stay linked, the plugin keeps one small file for each linked character in its own folder, `.runelite/plugin-data/osrsplan-sync`. It holds a renewal key for that one link. The key can only be used to send to OSRSPlan or to end the link. It is not your game login and it cannot read anything from your OSRSPlan account. The file name is a scrambled form of the account hash, and the hash itself is not in it. RuneLite does not copy this folder to your other computers, and the key is never written to settings or logs. The key changes each time it is used, about every 15 minutes while you play, so a copy of an old file stops working and ends the link.

To remove it, untick **Link to OSRSPlan** or select **Disconnect**. The file is deleted at once, also when you are offline. It is deleted too when the plugin learns that the link was removed on OSRSPlan. If you uninstall the plugin without disconnecting first, delete the folder yourself and remove the computer under Connections.

## Permissions and destinations

- **GE offers** (`ge:write`): slot, offer state and direction, item ID, listed unit price, total quantity, filled quantity and cumulative coins. An empty slot has only a slot number and state. Observation metadata identifies time, sequence, schema and a baseline, change or gap.
- **Calculator progress** (`progress:write`): current XP in all 24 skills, known quest and miniquest states, each Achievement Diary task and Combat Achievement task as done or not done, and the account facts below, with coverage, mapping revision, schema, sequence and observation time. What cannot be read is left out and never sent as not started, not done or 0. No XP history, bank, inventory, worn items, coins or chat. Progress alone needs no GE ledger.
- **Account facts** are part of calculator progress. They are the things OSRSPlan calculators otherwise ask you to type: account type and membership, combat level, quest points, kudos, spellbook, collection log count, boss and raid completions, clue counts, Slayer points, streak, task and unlocks, points and unlocks from minigames and activities, claimed diary and Combat Achievement rewards, fairy rings used, sea charting, house location, a few quest choices, and your boats and their parts.

The plugin only contacts `https://osrsplan.com`. **Connect**, or ticking **Link to OSRSPlan**, sends a form to `/api/oauth/device/code`, for example:

```text
client_id=osrsplan-runelite&scope=ge%3Awrite%20progress%3Awrite&consent_version=offers-xp24-v2
```

The browser and QR use `/connect/runelite` with the short code after `#`. Manual entry uses `/connect`. **Copy code** puts only the short code on your clipboard. The plugin polls `/api/oauth/token` with a separate device secret. No game data is uploaded until you approve. The same endpoint renews the access key, which lasts 15 minutes, and can narrow permissions. For each renewal the plugin makes the next renewal key, saves it, and sends it along with the present one, so a crash or a lost answer does not cost you the link. **Cancel** sends the device secret, if available, to `/api/oauth/revoke`; **Disconnect** sends the renewal key there instead. The Exchange link opens `/ge` without a key.

Uploads are HTTPS POST requests with a bearer token in the Authorization header. Each permission grants write access only. The website keeps the character, grant and ledger identifiers. The plugin needs neither website cookies nor game credentials. It does not read chat, equipment, the trade window, boosted levels, coordinates, world numbers or other players.

Every upload carries `turn`, a number that OSRSPlan gives with each answer. It shows which of your computers sends for the character at the moment. A new session starts with `0`, is told the right number, and then sends its opening state.

### `/api/ge/sync`

This example shows a partial purchase after the eight opening slots. `getSpent` is the raw cumulative coin counter, not a calculated price or an estimate of tax. IDs, prices, quantities, coin amounts and sequences are decimal strings. `observedAt` is the observation time in Unix seconds, not the time of a fill.

```json
{"turn":"7","observations":[{"schema":1,"observedAt":1700000000,"marker":"change","offer":{"slot":0,"state":"BUYING","itemId":"4151","unitPrice":"2050000","total":"5","filled":"2","getSpent":"4000000"},"sequence":"9"}]}
```

### `/api/progress/sync`

Here only one quest, one miniquest, six diary tasks, fifteen combat tasks and two facts were readable. A missing entry means unknown. `coverage` is `complete` when every entry of a list was read, `partial` when some were and `unknown` when none were.

`mappingRevision` names the numbering of the lists. In revision 3 there are 492 diary tasks, 655 combat tasks and 835 account facts:

- A combat task's `id` is the number the game gives it, from 0 to 654.
- A diary task's `id` is 100 times the number of the player variable that holds it, plus the bit: `120003` is bit 3 of variable 1200. The Easy, Medium and Hard tasks of the Karamja diary each have a varbit of their own, and their `id` is 10,000,000 plus its number: `10003566` is varbit 3566.
- A fact's `id` is its number in [FactLists.java](src/main/java/com/osrsplan/sync/FactLists.java), which also shows where the game keeps it. `value` is a whole number, or 1 for yes and 0 for no. The game leaves many values out until they are more than 0, so a 0 is sent only where it is known to mean 0. The combat level is worked out from your XP.

The game client holds zeros until the character's data arrives. If no quest, miniquest or task shows anything started, the task lists and the facts are left empty with coverage `unknown` until something does.
Progress has its own sequence, independent of the GE. The website keeps the latest snapshot rather than a training history.

```json
{"turn":"0","sequence":"1","observedAt":1700000000,"schema":1,"mappingRevision":"3","skills":[{"skill":"attack","xp":10000},{"skill":"defence","xp":10000},{"skill":"strength","xp":10000},{"skill":"hitpoints","xp":20000},{"skill":"ranged","xp":10000},{"skill":"prayer","xp":10000},{"skill":"magic","xp":10000},{"skill":"cooking","xp":10000},{"skill":"woodcutting","xp":10000},{"skill":"fletching","xp":10000},{"skill":"fishing","xp":10000},{"skill":"firemaking","xp":10000},{"skill":"crafting","xp":10000},{"skill":"smithing","xp":10000},{"skill":"mining","xp":10000},{"skill":"herblore","xp":10000},{"skill":"agility","xp":10000},{"skill":"thieving","xp":10000},{"skill":"slayer","xp":10000},{"skill":"farming","xp":10000},{"skill":"runecraft","xp":10000},{"skill":"hunter","xp":10000},{"skill":"construction","xp":10000},{"skill":"sailing","xp":10000}],"quests":{"coverage":"partial","entries":[{"id":"17","state":"finished"}]},"miniquests":{"coverage":"partial","entries":[{"id":"4","state":"in_progress"}]},"diaries":{"coverage":"partial","entries":[{"id":"120001","complete":false},{"id":"120002","complete":false},{"id":"120003","complete":true},{"id":"120004","complete":false},{"id":"120005","complete":false},{"id":"10003566","complete":true}]},"combat":{"coverage":"partial","entries":[{"id":"640","complete":true},{"id":"641","complete":false},{"id":"642","complete":false},{"id":"643","complete":false},{"id":"644","complete":false},{"id":"645","complete":false},{"id":"646","complete":false},{"id":"647","complete":false},{"id":"648","complete":false},{"id":"649","complete":false},{"id":"650","complete":false},{"id":"651","complete":false},{"id":"652","complete":false},{"id":"653","complete":false},{"id":"654","complete":false}]},"facts":{"coverage":"partial","entries":[{"id":"1","value":1},{"id":"3","value":35}]}}
```

## Pause, disconnect and delete

**Pause** stops submissions until you choose **Resume** or restart RuneLite. A logout, a world hop or a change of character or market stops an active link and discards pending work; the link goes on by itself when you are back on the linked character and market. It cancels a link that is still being made. The account hash is compared on your computer only and is never transmitted. It does not prove ownership of a website character.

RuneLite's `WorldType.HARDCORE_MAIN` identifies the separate Hardcore Worlds market. A Hardcore Ironman on an ordinary world still uses Main. Standard worlds can have membership, PvP, bounty, skill total and high-risk flags. GE sync pauses on PvP worlds even when calculator progress is available. Other flags, including Deadman, seasonal, beta, tournament, quest speedrunning, no-save and fresh start, block sync even when combined with a supported flag.

Turning off a permission stops it at once and takes it from the link. Turning off both ends the link. To add a permission, disconnect and approve a new request. Switching to a RuneLite profile with other settings only stops or starts sending, and the link keeps its permissions.

A link has no last day. It ends when you disconnect, when you remove it under Connections, when you delete the character or your OSRSPlan account, or when an old key is used again. **Disconnect** deletes the key from this computer and asks OSRSPlan to end the link. If the panel says that this was not confirmed, remove the computer under Connections on the website. Disconnecting is not deletion: delete saved progress or trade history separately on OSRSPlan. Disabling the plugin or closing RuneLite does not end a link.

## Local testing checklist

1. **Build offline.** With Gradle 8.10 and dependencies cached, run `./gradlew clean check build --offline` using JDK 11 or 17. The plugin targets Java 11. Tests use simulated sessions and need no game account.
2. **Start the developer client manually.** Follow RuneLite's [Using Jagex Accounts](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts) instructions for sign-in and run `./gradlew run`. This launches a real client. The plugin points at OSRSPlan, not a sandbox. Use only your own account and test records. Do not record keys or request bodies in logs.
3. **Check consent.** Start with a fresh profile. Confirm all three settings are off and each shows the IP warning when enabled. Turn on one sharing option: the panel opens, with no OSRSPlan request before **Connect** or **Link to OSRSPlan**. Try each permission alone and then both. While waiting for approval, expect pairing requests only. Cancel once and confirm that uploads never start.
4. **Link from the settings.** With both sharing options off, tick **Link to OSRSPlan**. Both turn on, the panel opens and the browser shows the same code. Cancel, reopen the settings and confirm the tick is off. Repeat with only one option on and check that only it is requested. Repeat from the login screen: the panel asks you to log in and the browser opens once you are in the game. Untick while linked and confirm the link is gone. Link again and switch RuneLite profiles: the tick must never open a browser by itself.
5. **Pair.** Try the automatic browser link, phone QR and manual code on separate requests. Compare the same code on both devices, confirm character, market and permissions, then approve. Check that only approved data arrives. Open the Exchange from the panel.
6. **Check offers.** Compare all eight opening slots, including empty ones. Existing fills must not count as new trades. Follow a partial fill, cancel the remainder and collect to clear the slot. Compare cumulative quantities and coins after each change. Make one purchase and one sale that fill at once: each must arrive as the running offer followed by the finished one, without a gap. Compare a taxable sale and an exempt or low-price sale with their in-game receipts. Check gross, tax and net separately; never deduct tax twice. Leave uncertain sales for review.
7. **Check interruptions.** Pause with changes pending. Confirm the pending counts clear and no new uploads arrive. Repeat for logout, a world hop and a character switch. Confirm no queued data crosses characters or markets. Return to the linked character and market and check for fresh opening slots after the gap, after a pause only once you select **Resume**. A normal map reload on the same character should keep the link.
8. **Check worlds.** Verify Main and Hardcore Worlds separately, with a link for each market. On a supported PvP world, check that GE offers stay paused even if progress is active. Do not risk items to perform this check.
9. **Check progress.** Compare all 24 XP totals, including Sailing, and known quest and miniquest states. Compare every Achievement Diary and Combat Achievement task with the game's own lists, and check a few facts under Connections, **What RuneLite sent**: combat level, quest points, Slayer points, a boss with a hard mode, clue counts. A value that is missing there must be one the game has not shown yet, never a wrong 0. Finish one task and confirm that it arrives within a few seconds. Wait over a minute without changes: no new progress upload should appear. Gain XP without levelling and check the next snapshot. Confirm the GE stays off if only progress was selected.
10. **Stay linked.** Restart RuneLite: the tick is on at the login screen, and after login both streams go on without a browser. Log out for more than 15 minutes and log in again. Log in to a second character: it sends nothing until you link it, and the first goes on when you return. Link the same character on a second computer, place an offer on one and let it finish on the other: OSRSPlan must show it once.
11. **Remove access.** Turn off one permission and verify that stream stops. Disconnect and confirm revocation in Connections. Reconnect, revoke on the website and verify the next submission is refused. After each of these, restart and confirm that the character stays unlinked. Confirm saved records survive disconnect. To test deletion, separately delete only disposable progress or trade records on OSRSPlan and verify the other data remains.
