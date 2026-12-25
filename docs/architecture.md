# Architecture

Janus follows the same idea as the system on the watch: a few parts with one
responsibility each, one route for data, and no part that knows more than it
needs. What it says to the watch is in [how the app uses the protocol](protocol.md), and how to
add to it in the [guides](README.md#guides). If you know JanusOS, this is the map:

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
class, `Graph.kt`. There is no dependency injection framework: the graph has about ten
objects. A debug build also sees `testing:fakes`, for the demo mode. A release does not.

## The interfaces

All are in [`core:model`](../core/model/src/main/kotlin/io/github/troymitchell/janus/model/).

| Interface | Says | Implemented by |
| --- | --- | --- |
| `WatchCenter` | What the interface may see and want | `core:watch`; a play watch in `testing:fakes` |
| `WatchDriver`, `WatchSession` | What a protocol can do with an open pipe | `JanusDriver` in `core:watch` |
| `Radio`, `PacketPipe` | Find a watch, get an encrypted pipe to it | `platform:bluetooth`; a pipe in memory |
| `HistoryStore`, `KnownWatchStore` | What outlives the process | `platform:storage`; maps in memory |
| `PhoneClock` | The time and the zone the watch is set by, and when they were changed | `app`; a clock in virtual time |
| `PhoneLanguage` | The first language of the phone, and when it was changed | `app`; one that a test changes |

One more is in `platform:bluetooth`: `SystemDialogs` shows a dialog that the system has
prepared, which needs the open activity. `app` implements it.

## Data flow

State flows up as `StateFlow`s of immutable values, wishes flow down as
`suspend` functions with an `Outcome`. A screen shows what the watch has said. What it has only
asked for is never shown as done: a switch moves over when the watch confirms, and a row with a new
value says that it waits for it.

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
    Blocked --> Connecting: the user pairs again
    Blocked --> Searching: the user tries again
```

*Stay connected* off leads from everywhere to *Off*.

- One coroutine owns this machine. Nothing else opens or closes a pipe.
- *Searching* waits for an advertisement that has the companion service. It never
  connects by address alone: the same address may be the watch's boot manager.
- A failure waits 1 s, then twice as long each time up to 5 min, and starts over
  after a session of a minute, when Bluetooth comes back, and when the user asks.
- *Blocked* waits for the user alone. A refused key and a version that does not fit do
  not get better by trying.
- After Hello the order is: time, battery, today, settings, events, history.
  What a user looks at comes before what takes long, and the watch gives no
  history before it knows the time. [Messages](protocol.md#messages) has them all.
- A watch that does not answer within 10 s is stuck. The session is closed, and only
  a new one helps.

## Pairing and the key

A pairing connects, reads the versions, and only then lets both systems show the
number. Once the watch has answered the first Hello it is the known one, and to leave the
screen changes nothing any more.

- **At once again.** The watch refuses a pairing for 3 s after the last one ended. The
  app remembers that end and waits, so that a second try does not fail.
- **The watch has lost the key.** Up to Android 15 the system then drops its own key, and
  pairing again just works. From Android 16 on it keeps the key, and an app may
  remove it only for a device that is associated with it in the system's companion
  device manager. So when there is a key to replace, and only then, the user is
  asked in one more dialog to let Janus manage the watch.
- **Unpairing.** The app asks the watch to forget the phone and waits a few seconds for
  its answer or the end of the session, whichever comes first. Then it drops its own key,
  in any case: a watch that is away or stuck does not keep the user from it. On
  Android 15 and older an app may not drop a key. There it stays in the system's
  settings until the watch refuses it.

The history stays on the phone in all of this.

## The time

The watch gets the phone's time and zone after each Hello, when the user or the network
changes the phone's, once a day, and at the moment when summer time begins or ends:
the watch may not know the zone or have older rules for it, and Android does not call
that a change. A phone that sleeps at that moment does it at the first word of the watch
after it.

The user decides whether the phone does this, with a switch among the watch's settings that can be
turned on either side. The watch owns it, and refuses the time while it is off. After a Hello the
phone asks before it has read the settings, as the time comes first, and a refusal is an answer
like any other. Once it has heard that the switch is off it does not ask, and when it hears that it is
on again the watch gets the time at once. The answer to a change and the event about it both say so.
The phone takes them in the watch's order, where only the first is news.

## The language

Before it is paired the watch speaks a language of its own, English. Then it speaks the phone's, and
follows when that is changed. The watch cannot know what a phone speaks, so the phone sees to it:
it compares the two and sends its own, if the watch has it, and English if not. The user can choose a language by
hand on either side. From then on the phone sends nothing, until the user goes back to *Same as phone*.
Whose language it is belongs to the watch, as all of its settings do, and it refuses the phone's
language while its user's counts.

- **The phone's language is the system's**, the first one of its list. This app can have another one of its own from
  Android 13 on, which says how to read the app and nothing about the watch.
- **It is compared** when the settings have been read after a Hello, when the system says that the phone's
  languages were changed, when the watch says that the setting is on again, and with a sync by hand. Nothing
  else begins it, and nothing polls: a language that somebody else has set is left alone.
- **The watch is asked once.** One that refuses, or shows another language again right after, is not asked for
  the same one again in that session, unless the phone's language was changed or the setting has gone on anew. So
  two who both want to set it never take turns.

What the watch calls its languages, and which of them a phone's tag means, is in
[how the app uses the protocol](protocol.md#language).

## The sync

The watch keeps a history of a few days in buckets of 15 minutes. The phone keeps
it for good. The phone remembers one position per watch and asks for everything
from there. A page and the position it leads to are stored in one transaction, so a
connection lost at any point repeats at most one page, and repeating changes
nothing. Days and hours are computed from the buckets with the offset the watch
had then, not with that of the phone now.

Two things can go wrong with the position:

- **The watch has lost its history**, which it says by another `history_id`. The phone reads
  from the start and keeps what it has.
- **The watch's clock went back**, so the next position lies before the one the phone asked
  from. The watch has dropped the buckets that would then lie in the future. The phone does
  the same in the transaction that moves the position, and reads on from there.

While the user looks, steps that arrive bring a new copy at most once a minute, and
once in 15 minutes otherwise.

## In the background

A foreground service of the type `connectedDevice` holds the connection while the
user wants one. Its notification shows the state and a button to disconnect. It
starts with the app, after a restart of the phone and after an update. In the
background the app asks the watch for rare events (`Attention.RESTING`).

The service does nothing but keep the process alive. The connection belongs to the
process and goes on when the service starts again.

When the watch looks for the phone, it rings as an alarm does. The open app shows a page for it with one
large button to stop, and the back gesture does the same. Otherwise the button is in a notification. A phone
that is set to let no alarms through makes no sound, and the watch is told so.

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
| Associate with the watch when its key must be replaced | At the first pairing | Most users never need that dialog |
| A heads-up notification to stop the ringing | A full-screen intent | That permission is for calls and alarm clocks |
| A release that is shrunk, not obfuscated | Both | The source is public, and a stack trace stays readable |
| No injection framework | Hilt, Koin | Ten objects |
