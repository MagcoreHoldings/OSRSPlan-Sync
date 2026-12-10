# OSRSPlan Sync protocol, version 1

How the plugin talks to osrsplan.com. The plugin and the server both code against this file. A change here
is a contract change: it bumps `v` and both sides change together.

## Endpoints

The base URL is `https://osrsplan.com`. A development build reads the JVM system property
`osrsplansync.baseUrl` instead (for example `-Dosrsplansync.baseUrl=http://localhost:8092`). It is not a
user setting.

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/plugin/manifest.json` | The lists the plugin works from (below). Fetched at startup, at login and every 20 minutes. |
| `POST` | `/api/plugin/submit` | One batch of events. |

### Submit

- Request headers: `Content-Type: application/json`, `Content-Encoding: gzip`, `User-Agent: OSRSPlanSync/<plugin version>`.
- The body is one gzip-compressed JSON object, the **batch** (below). At most 2 MB compressed and 32 MB uncompressed. One event, serialized, is at most 4 MB and holds at most 100,000 arrays and objects (counted as `[` and `{` in its text, strings included), and `worldTypes` holds at most 32 names of at most 40 characters.
- Responses:
  - `200 {"ok":true,"manifest":<version>}`: stored. When `manifest` differs from the plugin's copy, it fetches the manifest again.
  - `400`: malformed. The plugin drops the batch and does not retry it.
  - `413`: too large. The plugin splits the batch in two and sends both halves. A batch of one event that still gets `413` (an event over either per-event limit) is dropped and counted in `dropped`; the plugin also drops such an event itself before sending.
  - `429`: over the daily ceiling for this account or install. The plugin keeps the batch and retries after the `Retry-After` seconds.
  - `5xx` or a network error: the plugin keeps the batch and retries with backoff (30 s, doubling to 30 min).
- The plugin holds unsent batches in memory, up to 64 MB. Past that the oldest batch is dropped and the next batch carries `"dropped": <count of events lost>`.

## When the plugin sends

- Every 5 minutes while logged in, if there is anything to send.
- At logout, at world hop and at plugin shutdown (best effort).
- A batch never mixes two accounts or two profiles. A change of account or profile closes the open batch.

## The batch

```json
{
  "v": 1,
  "plugin": "1.0.0",
  "install": "3f2a...-random-uuid",
  "batch": "9c1e...-random-uuid",
  "seq": 418,
  "account": "8402115936220170631",
  "name": "Example Name",
  "profile": "STANDARD",
  "world": 302,
  "worldTypes": ["MEMBERS"],
  "manifest": 3,
  "sentAt": 1765190000123,
  "dropped": 0,
  "events": [ { "k": "session", "t": 1765189700000, "tk": 0, "state": "login" } ]
}
```

| Field | Meaning |
|---|---|
| `v` | Protocol version, `1`. |
| `plugin` | Plugin version. |
| `install` | Random UUID made on first run, kept in the plugin's config. Not linked to the player's identity. |
| `batch` | Random UUID made when the batch closes. A retry of the same batch reuses it; each half of a `413` split gets a new one. The server's de-duplication key. |
| `seq` | Per-install batch counter, starting at 1, for ordering and gap counts only. The two halves of a split keep the original `seq`. It is not a de-duplication key: RuneLite can sync config between computers, so two computers can share an `install` and reuse a `seq`. |
| `account` | `client.getAccountHash()` as a decimal string. Batches are only sent when it is not `-1`. |
| `name` | The local player's display name. |
| `profile` | `RuneScapeProfileType` name: `STANDARD`, `BETA`, `SHATTERED_RELICS_LEAGUE`, `DEADMAN`, ... |
| `world`, `worldTypes` | World number and `WorldType` names at the time the batch closed. |
| `manifest` | Version of the manifest the batch was collected under. |
| `sentAt` | Epoch ms when the batch was sent. |
| `dropped` | Events lost to the memory ceiling since the last batch. |
| `events` | The events, mostly in the order they happened. XP drops held while the login snapshot is checked, and NPC arrivals held to the end of the next tick, arrive later with their original `t` and `tk`, so a reader orders events by `tk`, then position. |

## Events

Every event has `k` (kind), `t` (epoch ms, client clock) and `tk` (`client.getTickCount()`). Kinds are fixed
here; the manifest can narrow or widen what a kind reads (screens, message patterns, exclusions) but cannot add
a kind. A tile is `[x, y, plane]` in world coordinates. Inside an instance it is the template tile
(`WorldPoint.fromLocalInstance`) and the event carries `"inst": true`. An NPC index (`idx`) is only unique within
its world view: where an event names an NPC outside the top-level world (on a boat, for example) it also carries
`wv`, the world view id; `wv` is absent for the top-level world.

**Never sent, in any kind:** another player's name, gear, position or any other attribute; any chat typed by a
player; friends, ignore or clan lists; an NPC or object that belongs to another player (their follower or pet, their
thrall, their cannon) or that is on their boat, since it marks where that player is. Thralls, random events and graves are
never sent, whoever owns them, because the client cannot tell whose they are; nor are hunter traps, traps a player sets during a
quest, lit fires or mithril seed flowers. Where an event refers to another player it says `"player"` and nothing
more. Text read from the game passes the name scrub (below) before it is queued. The scrub only knows the players
the client knows, so text that another plugin or the player can set (a menu entry's option and target, a Loot Tracker
record's name and metadata, the NPC or composition in a loot event, an item renamed through `setName`) is never sent
as given: a name comes from the game's definitions looked up by id, or from a fixed list in the plugin, or is left out.
What this does not close is listed under "Text the plugin cannot check" below.

| `k` | Fields | Source |
|---|---|---|
| `session` | `state`: `login`, `logout`, `hop`, `idle`, `active`, `shutdown`; `world` | `GameStateChanged`, world change, input idle over 5 minutes |
| `vars` | `full`: `true` for the snapshot at login, then absent; `varp`: `[[id, value], ...]` | Snapshot: every non-zero varp from `client.getVarps()` (an id absent from a `full` snapshot is 0). Then every `VarbitChanged` varp change, one event per tick holding that tick's changes in order |
| `varc` | `int`: `[[id, value]]`, `str`: `[[id, value]]` | Client vars in the manifest's `varcInts` and `varcStrs` lists. A string var is read only when its id is also on the plugin's fixed list of string vars that cannot hold typed text or a player's name |
| `stats` | `s`: `[[skill, xp, level, boosted], ...]`; `full` | Snapshot at login of all skills; then `StatChanged` where any of the three changed |
| `xp` | `s` skill name, `xp` new total, `d` gain, `tile` | Every `StatChanged` with an XP gain |
| `pos` | `tile` | Every tick the local player's tile differs from the last tick's |
| `anim` | `id` | Local player animation changes (`AnimationChanged`) |
| `act` | `opt`, `tgt`, `type`, `id`, `p0`, `p1`, `item` | Every `MenuOptionClicked`. The menu's own text is never read, since any plugin can rewrite it: `tgt` is the name in the game's definition of what the entry points at, looked up by id (the NPC's current form, the object's current form, the ground item, the interface component, or the item for an item on an interface), with no combat level. An item's name is its definition's members name, which no plugin can set. A noted item or a bank placeholder takes the members name of the item it stands for, since the client copies their names from that item's name, which a plugin can set; a bought item (the client's `BOUGHT_` items) has no name, since the API cannot say which item it was bought as. A definition named `null` gives no name. For an item or spell used on something `tgt` is `<selected> -> <target>`, the selection named from its definition the same way (a spell by its component's name, never its text), and only when it was selected on an interface in the fixed list below; otherwise `tgt` is the target's name alone. `opt` is sent only when it is one of that definition's own actions or one the client builds itself (`Walk here`, `Examine`, `Use`, `Cast`, `Cancel`, `Continue`, `Close`, `Take`, `Light`), and is `""` otherwise. On an entry whose target is a player, `opt` is sent only when it is one of the player options the client holds, which the game sets (`client.getPlayerOptions()`: `Attack`, `Trade with`, `Follow` and the like), and `tgt` is `""`. `tgt` is kept only where it cannot name a player: an NPC, object or ground-item entry, or an entry on an interface in the plugin's fixed list of interfaces that never list players (inventory, equipment, bank, spellbooks, prayers, skills and the like). Everywhere else `tgt` is `""`, and an interface entry outside that list also carries no `item`. An entry another plugin adds (a `RUNELITE` type) carries neither `tgt` nor `opt`. When the target is a player, `id` is also left out (it is the player's index). Clicks on the other side of a trade carry no `item` and no `tgt` |
| `inv` | `c` container id, `ch`: `[[slot, itemId, qty], ...]` for slots that changed, `full` on the first read | Every `ItemContainerChanged`: inventory, equipment, bank, looting bag, seed vault, group storage, POH storage, and any other container |
| `loot` | `src`: `npc`, `server`, `event`, `pickpocket`, `player`, `other`; `id` NPC id where known; `name` source name (not for `player`); `lvl`; `items`: `[[id, qty], ...]`; `amount` how many kills or openings the record covers, present only when not 1 (the items are already its totals); `tile`; `meta` | `NpcLootReceived`, `ServerNpcLoot`, the Loot Tracker's `LootReceived`, `PlayerLootReceived` (items only: what the local player received, nothing about the player it came from). One kill can produce both an `npc` and a `server` record; both are sent and `src` tells them apart. Any plugin can post any of these events, so no name is read from the NPC or composition an event carries: an `npc` record's `name` is the definition name of the NPC the scene holds at that NPC's world view and index (absent when there is none), and a `server` record's is the definition of its NPC id in the client's cache. Any plugin can post a `LootReceived`, so for those records, whatever their type, `name` is sent only when it is on one of the plugin's fixed lists or names an NPC in the scene, which sends that NPC's definition name; otherwise it is absent. The fixed lists, copied from the Loot Tracker: its event names (activities, chests and minigames), the shade chests, the `<Tier> salvage` names, and the items it records openings of (caskets, crates, sacks, pouches and the like), whose name must equal that item's definition name (a courier bag's up to ` (`). A name must equal a listed one in full. Their `meta` is sent only when it is a whole number (a skill level or a world) and is absent otherwise. In every `loot` record a `name` of `null` counts as no name |
| `kill` | `id`, `idx` NPC index, `wv`, `tile`, `hits` mine, `dmg` mine | The death of an NPC the local player hit, sent whether or not loot follows: at `ActorDeath` when the client counts the NPC as dying, otherwise at its despawn if it is still dead then (NPCs that wait at 0 hitpoints to be finished, or that change form on death). An NPC that walks off without an `ActorDeath` is not a kill. Known limits a reader filters for: an NPC left at 0 hitpoints without its finishing item, then left behind, is reported as a kill at its despawn; an NPC that comes back to life in place without despawning reports one kill for two deaths |
| `hit` | `to`: `self` or `npc`; `id`, `idx`, `wv` (for `npc`); `amt`; `type` hitsplat type; `mine` | Every `HitsplatApplied` on the local player, and every one on an NPC that is the local player's own (`Hitsplat.isMine()`). Other players' hitsplats on NPCs are not sent |
| `fight` | `npc`: `[[idx, id, anim, gfx, tile, wv], ...]` for NPCs the player is fighting or that target the player, `gfx` a list of every spot animation the NPC shows, `wv` -1 for the top-level world; `proj`: `[[id, srcTile, dstTile], ...]`, listed when it is aimed at the local player (fired by the player, any NPC or nothing), or at a listed NPC by the player or a listed NPC, or at a tile by the player, or at a tile by a listed NPC while no other player is in the scene; never otherwise; `prayers`: active prayer ids; `spec`: spec energy | One per tick while in combat (the player hit something, was hit, or is the target of an NPC in the last 10 ticks). An NPC that targets the player only while talking to them (a dialogue is open with it) does not count |
| `death` | `tile` | `ActorDeath` of the local player |
| `ge` | `slot`, `item`, `price`, `qty`, `filled`, `spent`, `state` | Every `GrandExchangeOfferChanged` |
| `msg` | `p` pattern id, `g` named groups, `text` | Game messages matching a manifest pattern (`messagePatterns`), of the message types the pattern lists. The pattern runs on the text after the name scrub, so a group can never capture part of a known name. Only types on the plugin's fixed list of game-message types are ever read (game, engine, spam, level-up, examine, message box and the like); player chat of every kind, broadcasts, clan and friends notices, and trade, duel and challenge requests are never read, whatever the manifest lists. A group named `target` holds an NPC's name (the one a pickpocket message names): it is sent only when it equals, ignoring case, the name of an NPC in the scene. Otherwise the message is still sent with `p` and its other groups, without `target` and without `text` |
| `screen` | `group` interface id, `w`: `[[componentId, text, itemId, qty, child], ...]`, `child` the dynamic child's index, `null` for a static component | When an interface in the manifest's `screens` list loads, read two ticks later, and again when it changes. Interfaces that can show another player's name or data are on a fixed list in the plugin and are never read, whatever the manifest lists (bond management among them, since it may list the account's other characters); nor is anything while another player's adventure log may be on show |
| `clog` | `obtained`: `[[itemId, count], ...]`; `page` | The local player's own collection log, read while open; another player's log, where the game can show one, is never read |
| `npc` | `ev`: `spawn` or `gone`; `id`, `idx`, `wv`, `tile` | Every `NpcSpawned` and `NpcDespawned` |
| `obj` | `ev`, `id`, `tile`, `kind`: `game`, `wall`, `deco`, `ground`; `wv` | Object spawns and despawns after the scene has loaded (scene-load spawns are skipped), in every world view; none on another player's boat |
| `gitem` | `ev`, `id`, `qty`, `tile`, `wv` | `ItemSpawned` and `ItemDespawned`, in every world view, for items with no owner or owned by the local player; none on another player's boat. Never who dropped it |
| `ping` | `world`, `ms` | Reserved, not sent: the client exposes no measured ping that a plugin can read without sending packets of its own |

Values the plugin cannot read are omitted, never guessed. Inside a tuple (an array with fixed positions, such as a
`fight` NPC row) such a value is `null`, so the later positions keep their place.

### Text the plugin cannot check

These paths stay open. Each needs another plugin to fake a game message, rewrite the game's own interfaces or write
into the client's own arrays; the name scrub still runs on all of them.

- A message another plugin adds as a game message, through RuneLite's chat message manager or `client.addChatMessage`,
  is read like the game's own. Its `target` group must still name an NPC in the scene, but its other groups, and its
  `text` when the target passes or the pattern has none, can carry any text.
- A plugin that rewrites the game's interface components can reach `screen` text, `clog.page`, `act.tgt` for a
  component without an item on the fixed interface list (spell, prayer and skill names) and `act.opt` through a
  component's actions.
- `client.getPlayerOptions()` returns the client's own array, so a plugin that writes a name into it puts that name in
  `act.opt` on a player entry.
- An item's `getInventoryActions()` is likewise the client's own array (NPC and object actions are copies), so a
  plugin that writes a name into it puts that name in `act.opt` on that item's entries.
- A bought item the game adds after the plugin's list was made takes its name from the item it was bought as, which a
  plugin can set.

### The name scrub

Before an event is queued, every string in it, at any depth, passes the scrub: values, and the keys of objects
nested inside it. The event's own field names (the ones this document defines) are not scrubbed.
The only strings left alone are these fields at the top level of these kinds, which hold ids, enum names and
fixed tokens: `k` (every kind); `session.state`; `loot.src`; `hit.to` and `hit.type`; `act.type`; `ge.state`;
`npc.ev`, `obj.ev`, `obj.kind` and `gitem.ev`; the skill names in `stats.s` and `xp.s`; `msg.p` and the keys of
`msg.g` (a pattern id and its group names, both from the manifest).

The scrub, on each string:

1. Game markup is removed: every complete tag (`<col=...>`, `<img=...>`, `</col>` and the like); `<br>` becomes a
   space; an unclosed `<` and what follows it up to the next space or the end is removed; `<lt>` and `<gt>` then
   become `<` and `>`; `<nbh>` becomes `-` and a non-breaking space becomes a space. The value arrives as plain text. A literal `<player>` is kept as it is, so a string scrubbed
   twice comes out the same (a message pattern runs on scrubbed text, and its captures pass the scrub once more).
2. Every occurrence of the name of a player the client knows of is replaced by `<player>`. Names compare ignoring
   case, with space, non-breaking space, underscore and hyphen alike and a run of them counting as one. An
   occurrence counts only as a whole word: the character on each side is not a letter or digit (a space,
   punctuation or the start or end of the text is fine), and it is not part of a number written with `,` or `.`
   (in "kill count is: 1,234" a player named `1` is not matched). So a clan member named `vork` does not turn "Vorkath" into "<player>ath".

Players the client knows of: players in the scene and those seen in the last 5 minutes, friends and their previous
names, the ignore list and its previous names, the friends chat, the clan and the group. The local player's own name, in any of those forms, is left as
it is.

## The manifest

```json
{
  "version": 3,
  "varcInts": [ 171 ],
  "varcStrs": [ ],
  "screens": [ 383 ],
  "messagePatterns": [
    { "id": "kc", "types": ["GAMEMESSAGE"], "re": "^Your (?<boss>[\\p{L}\\p{N}' :().&,-]{1,50}?) (?:kill|chest|completion|success) count is: (?<count>[0-9,]{1,13})\\.$" }
  ],
  "exclude": { "npcs": [], "objects": [], "groundItems": [] }
}
```

| Field | Meaning |
|---|---|
| `version` | Increases on every change. The plugin also takes a changed document at the same version. |
| `varcInts`, `varcStrs` | Client variable ids to read for `varc`. |
| `screens` | Interface group ids read for `screen`. |
| `messagePatterns` | Java regular expressions with named groups, each with the message types it applies to. |
| `exclude` | NPC, object and ground item ids not to report (for noise only). |

The server sends only patterns in a narrow subset of Java's syntax that behaves the same in its own checks: no
unbounded repeats, a fixed literal opening, bounded groups and a cost check. The plugin compiles whatever it is sent,
skips a pattern that does not compile, and stops any one match after 100,000 characters read.

The manifest can only narrow what the plugin's fixed privacy lists allow: a message type, interface or string var
outside them is ignored even when the manifest names it.

The manifest only holds ids, patterns and lists for the kinds above. It never contains code.
