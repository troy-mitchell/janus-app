# Architecture

Janus follows the same idea as the system on the watch: a few parts with one
responsibility each, one route for data, and no part that knows more than it
needs. If you know JanusOS, this is the map:

| On the watch | In the app | Common idea |
| --- | --- | --- |
| `link/` | `platform:bluetooth` | Moves packets, does not read them |
| `companion/janus/` | `core:protocol` | The wire format and nothing else |
| `companion/feature/` | `WatchDriver` in `core:model` | What can be said, independent of how |
| Data center | `WatchCenter` in `core:model` | One place to observe state and ask for a change |
| Services | `core:watch`, `platform:storage` | Work without a visible screen |
| `wm/`, `gui/` | `ui:screens`, `ui:glass` | Show state, send wishes, own no state of the watch |

```mermaid
flowchart TB
    app["app: process, service, permissions"]
    screens["ui:screens"]
    glass["ui:glass"]
    model["core:model: types and interfaces"]
    watch["core:watch: connection, sync, adapter"]
    protocol["core:protocol: wire format"]
    ble["platform:bluetooth"]
    store["platform:storage"]
    app --> screens & watch & ble & store
    screens --> glass & model
    watch --> model & protocol
    ble --> model
    store --> model
```

Arrows are dependencies at compile time. `app` builds the objects by hand in one
class. There is no dependency injection framework: the graph has about ten
objects.

## The interfaces

All are in [`core:model`](../core/model/src/main/kotlin/org/troy_y/janus/model/).

| Interface | Says | Implemented by |
| --- | --- | --- |
| `WatchCenter` | What the interface may see and want | `core:watch`; a play watch in `testing:fakes` |
| `WatchDriver`, `WatchSession` | What a protocol can do with an open pipe | `JanusDriver` in `core:watch` |
| `Radio`, `PacketPipe` | Find a watch, get an encrypted pipe to it | `platform:bluetooth`; a pipe in memory |
| `HistoryStore`, `KnownWatchStore` | What outlives the process | `platform:storage`; maps in memory |

## Data flow

State flows up as `StateFlow`s of immutable values, wishes flow down as
`suspend` functions with an `Outcome`. A screen shows what the watch has said. It
does not show what it has asked for: a switch moves when the watch confirms, and
is marked as pending until then.

```mermaid
sequenceDiagram
    participant S as Screen
    participant C as WatchCenter
    participant D as WatchSession
    participant W as Watch
    S->>C: change(brightness = 60)
    C->>D: change
    D->>W: settings.Set
    W->>D: Settings
    D->>C: WatchSettings
    C->>S: watch.settings
```

## The life of a connection

```mermaid
stateDiagram-v2
    [*] --> Off
    Off --> Searching: keepConnected(true)
    Searching --> Connecting: the watch advertises
    Connecting --> Connected: Hello answered
    Connecting --> Searching: failed, wait longer
    Connected --> Searching: lost
    Connecting --> Blocked: key refused, versions
    Connected --> Blocked: forgotten by the watch
    Blocked --> Connecting: the user pairs or tries again
    Searching --> Off: keepConnected(false)
    Connected --> Off: keepConnected(false)
```

- One coroutine owns this machine. Nothing else opens or closes a pipe.
- *Searching* waits for an advertisement that has the companion service. It never
  connects by address alone: the same address may be the watch's boot manager.
- A failure waits 1 s, then twice as long each time up to 5 min, and starts over
  after a session of a minute, when Bluetooth comes back, and when the user asks.
- After Hello the order is: time, battery, today, settings, events, history.
  What a user looks at comes before what takes long.

## The sync

The watch keeps a history of a few days in buckets of 15 minutes. The phone keeps
it for good. The phone remembers one position per watch and asks for everything
from there. A page and the position it leads to are stored in one transaction, so a
connection lost at any point repeats at most one page, and repeating changes
nothing. Days and hours are computed from the buckets with the offset the watch
had then, not with that of the phone now.

## In the background

A foreground service of the type `connectedDevice` holds the connection while the
user wants one. Its notification shows the state and a button to disconnect. It
starts with the app, after a restart of the phone and after an update. In the
background the app asks the watch for rare events (`Attention.RESTING`).

Disconnecting matters to more than the battery: the watch talks to one client at a
time, and its web tools cannot reach it while the app does.

## Privacy

The app has no network permission. The history stays on the phone, out of cloud
backups. The link is encrypted by Bluetooth with a key that both users confirmed.

## Decisions

| Decision | Instead of | Because |
| --- | --- | --- |
| Native Kotlin and Compose | A cross-platform toolkit | The connection lives in an Android service, and the material needs the platform's shaders |
| minSdk 31 | Older phones | Bluetooth permissions without location, and blur in the render pipeline |
| Protobuf with Wire | Hand-written codecs | One schema for watch and phone, small idiomatic Kotlin |
| Our own scan and pairing screen | The system's companion device chooser | One quiet path from the first start to a paired watch |
| No injection framework | Hilt, Koin | Ten objects |
