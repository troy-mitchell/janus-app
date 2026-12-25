# The Janus Companion Protocol

The wire format of [`spec/`](../../spec/protocol.md) and nothing else: packets with
their credit, messages, one session, and a typed method for every line in the
tables of the specification. The schemas are compiled from `spec/proto`.

| File | Owns |
| --- | --- |
| `Packets.kt` | Cutting messages into packets and back, the window, CREDIT, CLOSE |
| `Messages.kt` | The header, kinds and status |
| `Connection.kt` | A session for either side: requests, events, limits, the end |
| `PhoneSession.kt` | The phone's side: Hello, versions, what the watch lists |
| `Services.kt` | Every method and event with its limits |
| `Transport.kt` | What a session needs below it, how it ends, and what can go wrong with a request |

- Know nothing of Android, Bluetooth or the model. Bytes come from a `Transport`.
- `Connection` serves both sides, so that the watch in `testing:fakes` runs the
  same code. Keep what only a phone does in `PhoneSession`.
- Take nothing from the other side as true. Check a length before memory is given
  for it. A broken rule closes the session with the reason the specification names.
- Credit a packet when its message has been dealt with, not when it arrives. That
  is what keeps a fast watch and a slow phone together.
- What `onEvent` and `onAnswer` do must not wait for an answer of the same session.
- Nothing suspends inside the lock of `Connection`.
- An unknown service, method, event, field or status does no harm: the other side may
  be newer.

## Verification

`./gradlew :core:protocol:test` runs every vector of the specification both ways,
both sides over packets of every size, and random bytes. A new method needs its
limits in `Services.kt`; the vectors then check them. If the specification says
something new, a test here says it too.
