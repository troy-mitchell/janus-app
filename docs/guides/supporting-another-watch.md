# Support another kind of watch

The app knows one protocol, the Janus Companion Protocol, and of its modules only `core:protocol`, `core:watch`
and the watch in `testing:fakes` do. The rest talks to a `WatchDriver`. There is no second driver yet. This is
what one takes, and where the present code would have to give way.

First ask whether the watch can speak the [Janus Companion Protocol](../../spec/protocol.md). A watch that does
needs nothing here: what it cannot do it leaves out, and the app
[shows no place for it](../protocol.md#when-a-watch-cannot-do-something). Never add a condition on the name of a
model.

## The driver

1. Read [`Driver.kt`](../../core/model/src/main/kotlin/io/github/troymitchell/janus/model/Driver.kt). A
   `WatchDriver` opens a `WatchSession` on a pipe of packets. What the session promises, above all the order of
   its `events`, is what the rest relies on.
2. The wire format gets a module of its own beside [`core:protocol`](../../core/protocol/AGENTS.md): plain
   Kotlin, without Android and without the model. Add it to [`settings.gradle.kts`](../../settings.gradle.kts),
   with an `AGENTS.md`.
3. The driver itself lives in [`core:watch`](../../core/watch/AGENTS.md), which alone sees a protocol and the
   model. Ours is
   [`JanusDriver.kt`](../../core/watch/src/main/kotlin/io/github/troymitchell/janus/watch/JanusDriver.kt),
   [`JanusSession.kt`](../../core/watch/src/main/kotlin/io/github/troymitchell/janus/watch/JanusSession.kt) and
   [`Translation.kt`](../../core/watch/src/main/kotlin/io/github/troymitchell/janus/watch/Translation.kt).
   - `abilities` says what the watch can do. A value it does not measure is null.
   - Every failure is a `LinkException` with the `Problem` that tells the user what to do. Those that no waiting
     repairs are `KEY_REFUSED`, `APP_TOO_OLD` and `WATCH_TOO_OLD`.
   - The history comes in pages with a `HistoryCursor`. If the watch has no number for its history, the driver
     makes one that changes when the history is lost.
   - Every wait ends, or the user, the radio or the watch ends it.
4. A watch in memory that speaks the protocol, in [`testing:fakes`](../../testing/fakes/AGENTS.md), as
   [`FakeWatch.kt`](../../testing/fakes/src/main/kotlin/io/github/troymitchell/janus/fakes/FakeWatch.kt) does.
   The tests of `core:watch` are built around one by
   [`World.kt`](../../core/watch/src/test/kotlin/io/github/troymitchell/janus/watch/World.kt), which then has to
   take either.

[`LiveWatchCenter.kt`](../../core/watch/src/main/kotlin/io/github/troymitchell/janus/watch/LiveWatchCenter.kt)
and [`Attendance.kt`](../../core/watch/src/main/kotlin/io/github/troymitchell/janus/watch/Attendance.kt) stay as
they are: when to connect, what to say first and when to give up is the same for every watch. So do the stores,
the screens and the service.

## Where there is one of a kind today

These places are made for one driver. Decide them in [architecture](../architecture.md) before the code:

5. **Finding it.**
   [`AndroidRadio`](../../platform/bluetooth/src/main/kotlin/io/github/troymitchell/janus/bluetooth/AndroidRadio.kt)
   shows and connects to nothing that does not advertise the service in
   [`CompanionService.kt`](../../platform/bluetooth/src/main/kotlin/io/github/troymitchell/janus/bluetooth/CompanionService.kt),
   and
   [`GattLink.kt`](../../platform/bluetooth/src/main/kotlin/io/github/troymitchell/janus/bluetooth/GattLink.kt)
   makes the pipe from its characteristics and reads its `Info`. Another watch has another service, so these
   become a parameter. The rules around them stay: one operation at a time, versions before a dialog, nothing by
   address alone.
6. **Choosing the driver.** [`Graph.kt`](../../app/src/main/kotlin/io/github/troymitchell/janus/Graph.kt) gives
   `LiveWatchCenter` one `Radio` and one `WatchDriver`. With two kinds, something has to know which one a
   `WatchId` belongs to, also after a restart: `KnownWatch` in
   [`History.kt`](../../core/model/src/main/kotlin/io/github/troymitchell/janus/model/History.kt) does not say
   so yet.
7. **What it looks like.**
   [`WatchFigure.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/WatchFigure.kt)
   draws the one watch there is.

## Check

- The tests of `core:watch` pass against the new watch in memory as well: above all
  [`LifeTest`](../../core/watch/src/test/kotlin/io/github/troymitchell/janus/watch/LifeTest.kt), which loses the
  connection at every single packet.
- `./gradlew check`, and no screen was changed for the sake of this watch.
- [End to end](../testing.md#end-to-end), with a `Watch` of its own in [`watch.py`](../../tools/e2e/watch.py).
- A device: how the system pairs with this watch is seen nowhere else.
