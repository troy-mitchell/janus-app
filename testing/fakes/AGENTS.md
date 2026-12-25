# Watches that are not there

For tests, for previews and for the demo mode of a debug build. No release contains it.

| Class | Is |
| --- | --- |
| `FakeWatch` | A watch in memory that speaks the real protocol, with a `script` of what goes wrong |
| `FakeRadio`, `FakeLink` | The way to it, which can be lost at any packet |
| `FakePhoneClock` | A clock that goes with virtual time, and a phone that sleeps |
| `FakePhoneLanguage` | What the phone speaks, and a change of it that nobody tells of |
| `InMemoryHistoryStore`, `InMemoryKnownWatchStore` | Stores, and the rule the real ones are compared with |
| `PlayWatchCenter` | A `WatchCenter` that plays a scene for screens, without any protocol |
| `PlayScene` | The scenes by name: `PlayScene.named` |

- `FakeWatch` does what the [specification](../../spec/protocol.md) says, also where that is a
  nuisance to the app. When the specification changes, change it first and watch the
  tests of `core:watch` fail.
- Nothing here knows a test framework. Time and scope come from outside.
- What it plays is made up: no data of a real person.
- A new state of a screen gets a scene, so that the pictures, the demo and the tests on
  a device all have it.

## Verification

`./gradlew :testing:fakes:test` runs the play watch. The rest is tested by those that use it.
