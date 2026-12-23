# Testing

| Level | Where | Needs |
| --- | --- | --- |
| Protocol against the conformance vectors | `core:protocol` | JVM |
| Connection, sync and adapter against a watch in memory, with virtual time | `core:watch` | JVM |
| Database and preferences | `platform:storage` | JVM with Robolectric |
| Components and screens, as screenshots | `ui:glass`, `ui:screens` | JVM with Robolectric |
| The app on a device with a play watch | `app`, `androidTest` | Emulator |
| The app against the real firmware | [End to end](#end-to-end) | Emulator, QEMU |

`./gradlew check` runs the first four, lint and `tools/spec.py check`. It needs no
device. Screenshots are compared with those in the repository. After an intended
change, record them with `./gradlew recordRoborazziDebug` and look at each one before
the commit.

## In continuous integration

[`.github/workflows/ci.yml`](../.github/workflows/ci.yml) runs `check` and builds the
packages, then runs the instrumented tests in an emulator. The same file runs on
your machine with [act](https://nektosact.com). The emulator needs `/dev/kvm`.

## End to end

JanusOS runs in QEMU with its real Bluetooth host. The Android emulator has a virtual
radio with a socket for a second controller. Joined, they are a watch and a phone that
find each other, pair and talk, with every line of both in use except the radios:

```mermaid
flowchart LR
    A["Janus in the Android emulator"] --- N["netsim, the virtual radio"]
    N ---|"HCI over TCP"| Q["JanusOS in QEMU"]
```

[`tools/e2e/`](../tools/e2e/) has the script. It takes a firmware built from JanusOS with
Bluetooth for QEMU, starts both, and walks through pairing, time, steps, a setting,
finding the watch, a lost connection and unpairing.

What this cannot show: range, interference, battery life, the pairing dialogs of phone
makers, and how the glass feels in the hand.
