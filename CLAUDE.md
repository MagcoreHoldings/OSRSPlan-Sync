@AGENTS.md
@PROTOCOL.md

## Structure

`src/main/java/com/osrsplan/sync/`:

- `OSRSPlanSyncPlugin`: wiring. Builds everything in `startUp`, tears it down in `shutDown`, forwards game events.
- `OSRSPlanSyncConfig`: hidden values only (`installId`, `seq`). No visible settings.
- `Protocol`: protocol constants, the plugin version (one place), the base URL (`-Dosrsplansync.baseUrl`).
- `event/`: `Events` (one builder per event kind, the protocol's field names), `Tile`, `StatRow`.
- `collect/`: `Collector` (lifecycle hooks), `SyncContext` (what collectors use: `emit`, `scrub`, `localTile`,
  `manifest`), `SyncSession` (login, hop, logout, shutdown; closes batches), `IdentityTracker`, and the small
  testable rules `SessionTracker`, `IdleTracker`, `StatTracker`, `TickGroup`.
- `collectors/`: one class per kind: `SessionCollector`, `VarsCollector`, `StatsCollector` (`stats` and `xp`),
  `PosCollector`.
- `batch/`: `Batcher` (the open batch), `Identity`, `ClosedBatch`.
- `upload/`: `Uploader` (queue, memory ceiling, splits, retries), `QueuedBatch` (serialized events, gzip body),
  `Scheduler`.
- `net/`: `HttpTransport` (the HTTP seam tests replace), `OkHttpTransport`, `HttpResult`.
- `manifest/`: `Manifest`, `MessagePattern`, `ManifestClient`.
- `scrub/`: `NameScrubber`, `KnownNames`.

Adding an event kind: a builder in `event/Events`, a `Collector` in `collectors/`, one line in the plugin's
collector list. The batcher and uploader never change for a new kind. Any text read from the game goes through
`SyncContext.scrub` before it is queued.

## Build and test

Java 11, in Docker (`build` runs the tests):

```
docker run --rm -v "$(pwd):/w" -v osrsplan-sync-gradle:/root/.gradle -w /w eclipse-temurin:11-jdk ./gradlew --no-daemon build
```

From Git Bash on Windows, prefix it with `MSYS_NO_PATHCONV=1`.
