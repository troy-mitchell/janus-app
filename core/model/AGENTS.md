# The model

What a watch is and does, and the interfaces between all other modules. Types and promises, no behavior: a
function with a body does not belong here. [Architecture](../../docs/architecture.md#the-interfaces) says who
implements what.

| File | Has |
| --- | --- |
| `Watch.kt` | The watch and what it tells: identity, battery, today, settings, `Ability` |
| `Link.kt` | The states of radio, link, sync and pairing, `Problem` and `Outcome` |
| `WatchCenter.kt` | What the interface may see and want |
| `Driver.kt` | `WatchDriver` and `WatchSession`: what a protocol can do |
| `Radio.kt` | Finding a watch, the pipe to it, and `LinkException` |
| `History.kt` | The steps, the position in them, and the stores that outlive the process |
| `PhoneClock.kt`, `PhoneLanguage.kt` | The time a watch is set by, and the language it shall speak |

- All modules but `core:protocol` and `ui:glass` see this. A name, a type or a promise that changes is a
  decision for all of them: write it into [`docs/`](../../docs/README.md) first.
- Null is "this watch does not have it" or "not heard yet". There is no 0, no empty text and no example in its
  place, as a screen could not tell them apart.
- Say nothing about how. No number of a service, no Bluetooth address, no Android type: a `WatchId` is read only
  by the radio that made it.
- Below `WatchCenter` a watch that is away or refuses is a `LinkException` with a `Problem`. `WatchCenter`
  itself does not throw for it: it is an `Outcome` or a state.
- A new `Problem` is one more thing for a user to understand. Add it only if there is something else to do about
  it than about those that exist. `Problem.words` in `ui:screens` then needs its words.
- `WatchSession.events` has all the watch says in the order it said it, also what a function has returned. Who
  keeps the last one has the truth. An implementation that gives an answer only to its caller breaks that.
- KDoc is part of the interface: unit, limit, what null means, which thread, and who gives up when.

## Verification

There is nothing to run here, and no test. What is promised is tested where it is kept:
`./gradlew :core:watch:test :platform:bluetooth:testDebugUnitTest :platform:storage:testDebugUnitTest :testing:fakes:test`.
A changed type is built with `./gradlew assembleDebug`, which has all modules.
