# The connection to a watch

The behavior behind `WatchCenter`: when to connect, what to say first, what to copy,
and when to give up. See [the life of a connection](../../docs/architecture.md#the-life-of-a-connection)
and [the sync](../../docs/architecture.md#the-sync).

| File | Owns |
| --- | --- |
| `LiveWatchCenter.kt` | The one known watch. One coroutine takes the wishes one after the other |
| `Attendance.kt` | What is done while connected: the first exchange, the time, the language, the history |
| `Languages.kt` | Which language of the watch is the phone's |
| `Backoff.kt` | How long to wait after a failure |
| `JanusDriver.kt`, `JanusSession.kt` | Our protocol behind `WatchDriver` |
| `Translation.kt` | Values of the protocol to values of the model and back |

- Only `own()` in `LiveWatchCenter` opens a pipe, pairs, unpairs or ends the work. A
  new wish goes through its queue.
- `LiveWatchCenter` and `Attendance` know no protocol. What is special to ours belongs
  into the driver.
- No failure of a watch reaches a caller as an exception: it is a `LinkException` up
  to here and a state or an `Outcome` from here on.
- One thing that a watch refuses does not stop the others.
- What follows from a value of the watch, such as sending the time when its switch goes on, is
  decided in `Attendance.heard`: only there all the watch says comes in its order.
- A setting that the phone changes by itself, as the language, is asked for once for each reason to. A watch that
  refuses or shows something else again, and another client that wants it otherwise, must not lead to a loop.
- Settings are changed through `Attendance.change`, or `send` with the lock: one request at a time, the user's before
  the phone's own, and what is decided from the settings is decided after the wait.
- Every wait has an end, or something that ends it: the user, the radio or the watch.
  A delay stands still while the phone sleeps. What must happen by the clock is
  checked again when the watch says something.
- A page of the history and its cursor go to the store together. Never keep a
  position anywhere else.
- The log gets reasons. No health data, no address, no name.

## Verification

`./gradlew :core:watch:test` runs all of it in virtual time against a watch that
speaks the real protocol (`World` in the tests). There is no `sleep` in it, and a
year of waiting takes no time. A new behavior has a test there that fails without
it. `LifeTest` loses the connection at every single packet: keep that working.
