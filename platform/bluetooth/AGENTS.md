# Bluetooth

Everything Android knows of Bluetooth LE: looking for watches, pairing, and a
`PacketPipe` over GATT. Whoever holds the pipe cannot tell it from one in memory.

| File | Owns |
| --- | --- |
| `AndroidRadio.kt` | The state of the adapter, the scans, the way from an address to a link |
| `GattLink.kt` | The order from contact to pipe, one GATT operation at a time, refused keys |
| `Gatt.kt` | What `GattLink` needs of the system, as interfaces without its types |
| `AndroidGatt.kt`, `AndroidBond.kt` | The system's calls and broadcasts behind them, without decisions |
| `CompanionService.kt` | The identifiers of the service, and what `Info` says |
| `Scanner.kt` | One scan, from its start until it is no longer wanted |
| `Nearby.kt` | The list for the pairing screen: names, order, who has gone |

- Decisions live in `GattLink` and `Nearby`, behind interfaces that a test can play.
  `AndroidGatt` and `AndroidBond` only pass on what the system says: they run
  on a device alone.
- Android forgets a second GATT operation without a word. All of them go through
  `operation()`.
- An operation that fails is often the first word of a connection that ends, and only the
  end knows the reason. Give up with `fail()`, which waits a moment for it.
- The system refuses a scan in silence when an app has begun too many. `Scanner.results()`
  asks again until it knows that the scan runs: start none without it.
- Connect to nothing that has not advertised the companion service since the
  start of the process. The boot manager of the watch has the same address.
- Read what the watch is before a dialog appears on two screens.
- Ask for permissions in `app`. A permission that is taken back is a state here, not
  a crash.
- An address and a name go into no log.

## The key

The watch may have lost its key, and the systems differ in what they do then:

- Up to Android 15 the system drops its own key when the watch refuses it. An app has no
  other way to be rid of it.
- From Android 16 on it keeps the key, hangs up and says so in a broadcast. An app may
  remove it only for a watch that is associated with it in the companion device
  manager. That is one more dialog, so `AndroidBond` asks for it when there is
  a key to replace, and not at the first pairing. The association stays until the
  user unpairs.

The watch refuses a new pairing for a while after the last one, and the system keeps the
connection of one that failed for a moment, without its services. `PairingRest` waits for both
before it connects, so that a user who taps again at once does not fail.

## Verification

`./gradlew :platform:bluetooth:testDebugUnitTest` plays the system and the watch in
virtual time, with every answer missing once. What the system really does is seen
only on a device: run [the end-to-end test](../../docs/testing.md#end-to-end) after any
change here.
