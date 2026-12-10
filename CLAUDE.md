@AGENTS.md
@PROTOCOL.md

## Structure

`src/main/java/com/osrsplan/sync/`:

- `OSRSPlanSyncPlugin`: wiring. Builds everything in `startUp`, tears it down in `shutDown`, forwards game events.
- `OSRSPlanSyncConfig`: hidden values only (`installId`, `seq`). No visible settings.
- `Protocol`: protocol constants, the plugin version (one place), the base URL (`-Dosrsplansync.baseUrl`).
- `event/`: `Events` (one builder per event kind, the protocol's field names; `putNpc` writes `id`, `idx` and `wv`
  for any kind that names an NPC), `Tile`, `StatRow`, `ScreenRow`.
- `collect/`: `Collector` (lifecycle hooks), `SyncContext` (what collectors use: `game`, `emit`, `localTile`,
  `manifest`, `accountLoaded`, `onClientThread` for an event posted off the client thread), `SyncSession` (login,
  hop, logout, shutdown; closes batches), `IdentityTracker`,
  `GameReader` (every client read collectors make; tests use a fake) with `ClientGameReader` on the client,
  the values it hands out (`Definition`: a definition's name and actions, where `Definition.name` turns the game's
  `"null"` into no name; an item's name is `getMembersName()`, which no plugin can set, read from the item a noted
  item or placeholder stands for, and none for `ClientGameReader.BOUGHT_ITEMS`, since the client copies those names
  from an item's settable `getName()`;
  `ActorRef`: the local player, an NPC with no name (names come from definitions), or another player with nothing
  about them;
  `NpcView`; `ProjectileView`; `Dialogue`, the conversation open in the chatbox; `CollectionPage`; `ScenePoint`, an
  object's or ground item's tile and world view), `SnapshotGate`
  (when a login snapshot is taken and checked), `AdventureLogGuard` (whether the screens on show may be another
  player's), and the small testable rules `SessionTracker`, `IdleTracker`, `StatTracker`, `TickGroup`.
- `collectors/`: one class per kind: `SessionCollector`, `VarsCollector`, `StatsCollector` (`stats` and `xp`),
  `PosCollector`, `AnimCollector`, `ActCollector`, `InvCollector`, `LootCollector`, `CombatCollector` (`hit`,
  `kill`, `death`), `FightCollector`, `GeCollector`, `MsgCollector`, `ScreenCollector`, `ClogCollector`,
  `NpcCollector`, `ObjCollector`, `GroundItemCollector` (`gitem`), `VarcCollector`. Each subscribes to the client
  event and hands plain values to a package-private method, which is what the tests drive. There is no `ping`
  collector: the protocol reserves the kind and it is never sent.
- `src/test/`: `FakeGame` and `Harness` drive collectors with plain values (`Harness.offClientThread` queues
  `onClientThread` tasks until `runClientThread`); `MockScene` builds a mocked client scene (NPCs, NPC types, objects,
  players, items with their noted and placeholder forms, widgets) behind a real `ClientGameReader`, which `FakeGame.actors` can stand on; `ClientGameReaderTest` and
  `EventHandlersTest` run the real client reads and `@Subscribe` handlers on a mocked client (Mockito), with
  `NpcUtilModel` standing in for RuneLite's `NpcUtil.isDying` and its fixed lists. `UnknownNamesTest` sends a name
  the client does not know through every text another plugin can set, each case with a control.
- `batch/`: `Batcher` (the open batch), `Identity`, `ClosedBatch`.
- `upload/`: `Uploader` (queue, memory ceiling, splits, retries), `QueuedBatch` (serialized events, gzip body,
  and the per-event limits: an event over 4 MB or 100,000 arrays and objects is dropped there and counted),
  `Scheduler`.
- `net/`: `HttpTransport` (the HTTP seam tests replace), `OkHttpTransport`, `HttpResult`.
- `manifest/`: `Manifest`, `MessagePattern`, `ManifestClient`.
- `scrub/`: `NameScrubber` (markup removal, then names matched as whole words ignoring case and separators),
  `KnownNames` (names the client knows now, ignore list included, read through `NameSource`, which `GameReader`
  extends),
  `RecentNames` (players who left the scene in the last five minutes).

Adding an event kind: a builder in `event/Events`, a `Collector` in `collectors/`, one line in the plugin's
collector list. The batcher and uploader never change for a new kind. `SyncContext.emit` scrubs every string in
every event, values and nested object keys, except `k`, the kind's id and enum fields in
`Events.UNSCRUBBED_FIELDS` and the manifest-named keys in `Events.UNSCRUBBED_KEYS` (`msg.g`'s group names), the
protocol's lists, so collectors never call the scrub themselves. The one exception is `MsgCollector`, which runs
its patterns on `SyncContext.scrub`'s output; emit still scrubs its strings, and a second pass keeps every
`<player>`. Those lists change only with the protocol. Client reads a collector needs go through `GameReader` so the
collector can be tested.

Other players: `GameReader.actor()` turns any player but the local one into `ActorRef.player()`, which carries
nothing, and `tile()` returns null for them; every collector relies on those two. `otherPlayers()` is a count
only. `act` keeps a menu target only for NPC, object and ground-item entries and for widgets on
`ActCollector.ITEM_INTERFACES`, a fixed list of interfaces that never show a player's name, and keeps `item` for
the same entries only; every other entry is sent with an empty target and no item, and an entry another plugin
adds with no option either. An interface joins that list only with a reason written next to it. A use-on target
names the selection only when it was selected on that list (`GameReader.selectedName(interfaces)`), from its
definition or component name, never its text. On a player entry the option is kept only when it is one of
`GameReader.playerOptions()`, the client's player options (the game sets them, but a plugin can write into the
array), and the target stays empty. Text other plugins can set is
never sent as given: `LootCollector` keeps a Loot Tracker record's name only when it equals an entry on its fixed
lists (`EVENT_NAMES`, `SHADE_CHEST_NAMES`, `SALVAGE_NAMES`, and `ITEM_RECORDS` and `COURIER_BAGS` matched on the
item's definition name, copied from RuneLite's Loot Tracker at the commit named there) or an NPC in the scene, and
its metadata only when it is a whole number. Its `npc` and `server` names come from the scene NPC at the posted
NPC's index (`GameReader.npcDefinition`) and the NPC id's cached definition (`npcTypeDefinition`), never from the
posted object. In `MsgCollector` a `target` group that names no NPC in the scene drops that group and the text, not
the message; a message another plugin adds as a game message is read like the game's own (PROTOCOL.md, "Text the
plugin cannot check"). `fight.proj` follows
`FightCollector.listable`, the protocol's rule: a listed NPC's tile attack is sent only while `otherPlayers()` is 0.

Fixed privacy lists, each entry with its reason beside it; the manifest can only narrow them: `MsgCollector.GAME_TYPES`
(the only message types read), `ScreenCollector.NEVER_READ` (interfaces that list players, bond management included), `VarcCollector.READABLE_STRINGS`
(string vars that may be read; empty), `NpcCollector.neverSent` (thralls, random events, graves) and
`ObjCollector.PLAYER_PLACED` (hunter and quest traps, fires, flowers). Each is pinned id by id in a test (`NeverSentListsTest`,
`ScreenCollectorTest`, `MsgCollectorTest`): a change to a list changes its test. Whose an NPC or ground item is comes
from `GameReader.othersNpc` and `othersItem`, which count anything they cannot read as another player's; `npc` holds
each arrival to the end of the next tick and reads `othersNpc` then, since a summoned NPC's target can arrive a tick
late. `obj` skips the top-level scene for `ObjCollector.REGION_SETTLE_TICKS` after every load. `GameReader.objectPoint` and `groundPoint`
return null for anything on another player's boat or a boat whose owner cannot be read, so `obj` and `gitem` cover
every world view the way `npc` does. A cannon is sent only when `ObjCollector` places it in the local player's own
cannon area, which is in the top-level world, and while the cannon has not decayed. `screen` and `clog` read nothing
while `AdventureLogGuard.foreign()` is set, which includes an adventure log whose owner cannot be read.

Threading: collectors and the session layer run on the client thread only. The uploader runs on the plugin's
single executor; the client thread only hands it closed batches through a lock-free queue. Serialization, gzip
and HTTP callbacks all run on the executor.

## Build and test

Java 11, in Docker (`build` runs the tests):

```
docker run --rm -v "$(pwd):/w" -v osrsplan-sync-gradle:/root/.gradle -w /w eclipse-temurin:11-jdk ./gradlew --no-daemon build
```

From Git Bash on Windows, prefix it with `MSYS_NO_PATHCONV=1`.
