# What the plugin sends

The technical side of OSRSPlan Sync: when it sends, where to, and what each request holds. How to use the plugin is in the [README](README.md).

## When it sends

A character stays linked after you close RuneLite, log out, hop worlds or play another character. The panel shows the last confirmed update for each permission in local time.

### Calculator progress

With calculator progress enabled and approved, the plugin sends one snapshot once your character has loaded. After that it sends at most one an hour by itself, and only when something changed. The hour runs from the last upload that OSRSPlan confirmed. The plugin reads your progress from the game only when an upload is due or you ask for one.

- **The hour belongs to the character and market.** The plugin remembers it for as long as RuneLite runs. A world hop, a loading screen, a new login, **Pause** and **Resume**, or another RuneLite profile does not start it again. After a restart of RuneLite the plugin may send once.
- **Nothing changed when the hour is over:** nothing is sent, and the plugin looks again an hour later.
- **Sync now** sends the present state at once if it differs from the last confirmed one, and otherwise shows **Up to date**. It can be used again after 60 seconds. The next automatic upload is then an hour after that one.
- **A new link** sends its opening state at once, because OSRSPlan may have nothing for it yet.
- **Another computer** has an hour of its own, so it sends its opening state after you log in there. Back on the first computer, the next automatic upload waits until the hour of that computer is over. OSRSPlan keeps using the latest snapshot meanwhile, whichever computer it came from.
- **When an upload fails**, the same request is repeated after 5, 10, 20 and 40 seconds, or later if OSRSPlan asks for it. After that the plugin tries again 10 minutes later. A refused snapshot is not sent again by itself until something changes. A retry is not a new upload: OSRSPlan counts a repeated request once.
- **An upload cut off** by a hop or logout is sent again when you are back. If OSRSPlan had already received it, the hour runs from when it was sent.
- **Not loaded yet:** if no quest, miniquest or task shows anything started, the plugin waits up to a minute for the game before it sends.

### Grand Exchange offers

With GE offers enabled and approved, the plugin sends the opening state of all eight slots after login settles, then sends changes. When an offer completes, the game briefly reports it as full but still running; the plugin waits for the finished state and sends only that. If it does not arrive within a few game ticks, the plugin reads the slots again. While offers are only filling, their fills are collected and sent together, at most once in ten seconds. A new, finished, cancelled or cleared offer goes out at once, with the fills before it. It keeps up to 256 observations in memory, including the batch awaiting confirmation. After three temporary failures, GE offers show **Paused**. Wait for **Retry GE sync** to appear, then select it. This retries the same batch first. After an interruption or a full queue, the plugin marks a gap and sends the current slots again. **Needs review** means you should check the trades on OSRSPlan.

## Permissions and destinations

- **GE offers** (`ge:write`): slot, offer state and direction, item ID, listed unit price, total quantity, filled quantity and cumulative coins. An empty slot has only a slot number and state. Observation metadata identifies time, sequence, schema and a baseline, change or gap.
- **Calculator progress** (`progress:write`): current XP in all 24 skills, known quest and miniquest states, each Achievement Diary task and Combat Achievement task as done or not done, and the account facts (next point), with coverage, mapping revision, schema, sequence and observation time. What cannot be read is left out and never sent as not started, not done or 0. No XP history, bank, inventory, worn items, coins or chat. Progress alone needs no GE ledger.
- **Account facts** are part of calculator progress. They are the things OSRSPlan calculators otherwise ask you to type: account type and membership, combat level, quest points, kudos, spellbook, collection log count, boss and raid completions, clue counts, Slayer points, streak, task and unlocks, points and unlocks from minigames and activities, claimed diary and Combat Achievement rewards, fairy rings used, sea charting, house location, a few quest choices, and your boats and their parts.

The plugin only contacts `https://osrsplan.com`. **Connect**, or ticking **Link to OSRSPlan**, sends a form to `/api/oauth/device/code`, for example:

```text
client_id=osrsplan-runelite&scope=ge%3Awrite%20progress%3Awrite&consent_version=offers-xp24-v2
```

The browser and QR use `/connect/runelite` with the short code after `#`. Manual entry uses `/connect`. **Copy code** puts only the short code on your clipboard. The plugin polls `/api/oauth/token` with a separate device secret. No game data is uploaded until you approve. The same endpoint renews the access key, which lasts 15 minutes, and can narrow permissions. For each renewal the plugin makes the next renewal key, saves it, and sends it along with the present one, so a crash or a lost answer does not cost you the link. **Cancel** sends the device secret, if available, to `/api/oauth/revoke`; **Disconnect** sends the renewal key there instead. The Exchange link opens `/ge` without a key.

Every request names the plugin in its User-Agent header, for example `OSRSPlan-Sync/1.0.1 (+https://osrsplan.com/contact)`. RuneLite puts its own name and version before it. Uploads are HTTPS POST requests with a bearer token in the Authorization header. Each permission grants write access only. The website keeps the character, grant and ledger identifiers. The plugin needs neither website cookies nor game credentials. It does not read chat, equipment, the trade window, boosted levels, coordinates, world numbers or other players.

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

## Links

Each character has its own link, and so has each market. Log in to a linked character and it goes on by itself; a character without a link sends nothing.

You can link the same character on as many computers as you like. Connect once on each. The computer where the character is logged in sends, and nothing is counted twice when you change. OSRSPlan lists the computers under Connections, each with its own **Disconnect**. The plugin does not send the name of your computer.

## Worlds, pausing and ending a link

**Pause** stops submissions until you choose **Resume** or restart RuneLite. It does not change when the next progress upload is due. A logout, a world hop or a change of character or market stops an active link and discards pending work; the link goes on by itself when you are back on the linked character and market. It cancels a link that is still being made. The account hash is compared on your computer only and is never transmitted. It does not prove ownership of a website character.

RuneLite's `WorldType.HARDCORE_MAIN` identifies the separate Hardcore Worlds market. A Hardcore Ironman on an ordinary world still uses Main. Standard worlds can have membership, PvP, bounty, skill total and high-risk flags. GE sync pauses on PvP worlds even when calculator progress is available. Other flags, including Deadman, seasonal, beta, tournament, quest speedrunning, no-save and fresh start, block sync even when combined with a supported flag.

Turning off a permission stops it at once and takes it from the link. Turning off both ends the link. To add a permission, disconnect and approve a new request. Switching to a RuneLite profile with other settings only stops or starts sending, and the link keeps its permissions.

A link has no last day. It ends when you disconnect, when you remove it under Connections, when you delete the character or your OSRSPlan account, or when an old key is used again. **Disconnect** deletes the key from this computer and asks OSRSPlan to end the link. If the panel says that this was not confirmed, remove the computer under Connections on the website. Disconnecting is not deletion: delete saved progress or trade history separately on OSRSPlan. Disabling the plugin or closing RuneLite does not end a link.

## The key file

To stay linked, the plugin keeps one small file for each linked character in its own folder, `.runelite/plugin-data/osrsplan-sync`. It holds a renewal key for that one link. The key can only be used to send to OSRSPlan or to end the link. It is not your game login and it cannot read anything from your OSRSPlan account. The file name is a scrambled form of the account hash, and the hash itself is not in it. RuneLite does not copy this folder to your other computers, and the key is never written to settings or logs. The key changes each time it is used, about every 15 minutes while you play, so a copy of an old file stops working and ends the link.

To remove it, untick **Link to OSRSPlan** or select **Disconnect**. The file is deleted at once, also when you are offline. It is deleted too when the plugin learns that the link was removed on OSRSPlan. If you uninstall the plugin without disconnecting first, delete the folder yourself and remove the computer under Connections.
