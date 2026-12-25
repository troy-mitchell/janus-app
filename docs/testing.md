# Testing

| Level | Where | Needs |
| --- | --- | --- |
| Protocol against the conformance vectors | `core:protocol` | JVM |
| Connection, sync and adapter against a watch in memory, with virtual time | `core:watch` | JVM |
| Bluetooth against a system and a watch that are played | `platform:bluetooth` | JVM with Robolectric |
| Database and preferences | `platform:storage` | JVM with Robolectric |
| Components and screens, as screenshots | `ui:glass`, `ui:screens` | JVM with Robolectric |
| The service, permissions and ringing | `app`, `test` | JVM with Robolectric |
| The app on a device with a play watch | `app`, `androidTest` | Emulator |
| The app against a watch, over Bluetooth | [End to end](#end-to-end) | Emulator, Bumble or QEMU |
| The release, signed and shrunk, used by its screens | [`trial.py`](../tools/release/trial.py) | Emulator, Bumble |

`./gradlew check` runs all but the last three, lint, the style, `tools/spec.py check`, the tests of
the release scripts, and whether the licences page has every library of the release. It needs no
device. Screenshots are compared with those in `src/test/screenshots` of the
module. After an intended change, record them with `./gradlew recordRoborazziDebug` and
look at each one before the commit. They are small, one pixel to a dp;
`-Pjanus.shots.large` records them in full size to look at, not to commit.

The glass is drawn by the same code and the same shaders in these tests as on a phone.
What moves is best seen in the gallery, the screens with a played watch and without
Bluetooth, on an emulator with Android 13 or newer:

```sh
./gradlew :ui:screens:installDebugAndroidTest
adb shell am start -n io.github.troymitchell.janus.screens.test/io.github.troymitchell.janus.screens.GalleryActivity --es scene welcome
```

The scenes are `home`, `welcome`, `off`, `blocked` and `ring`.

`./gradlew ktlintFormat` repairs the style.

## Tools

`tools/sdk.sh build` puts the parts of the Android SDK that the build needs into
`ANDROID_HOME`, and `tools/sdk.sh emulator` also those for a device.
`tools/emulator.sh start [port]` starts an emulator without a window and waits until it is
up. `tools/emulator.sh stop [port]` ends it. It needs `/dev/kvm`.

## Demo mode

A debug build shows every state of the interface without a watch:

```sh
adb shell am start -n io.github.troymitchell.janus.debug/io.github.troymitchell.janus.MainActivity \
    --ez demo true --es state syncing
```

The id of a debug build ends in `.debug`, the names of its classes do not. It is called Janus Debug
and can be on a phone beside the release.

The names of the states are in `PlayScene.named` in `testing:fakes`: `connected`, which is the
one without `--es state`, `no-watch`, `bluetooth-off`, `not-allowed`, `no-bluetooth`, `off`,
`searching`, `connecting`, `syncing`, `low-battery`, `empty-history`, `full-year`, `ringing`, and
`blocked-` with a name of `Problem`, as in `blocked-key-refused`.

`./gradlew :app:connectedDebugAndroidTest` opens the app this way on a device, and answers the
system's questions for permissions and for Bluetooth. It installs the app afresh and
removes it at the end. With more than one device online it runs on all of them, also those that
somebody else is using. `ANDROID_SERIAL` picks one:

```sh
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest
```

A test of the questions is skipped where the app is installed and allowed already.

## End to end

[`tools/e2e/`](../tools/e2e/) runs the app in the Android emulator against a watch on the
emulator's virtual radio. Every line of the app and of Android's Bluetooth is in use, and
only the air is missing:

```mermaid
flowchart LR
    A["Janus in the Android emulator"] --- N["netsim, the virtual radio"]
    N ---|"HCI over TCP"| B["fakewatch.py on Bumble"]
    N ---|"HCI over TCP"| Q["JanusOS in QEMU"]
```

There are two watches to choose from, and the steps are the same:

| Watch | Good for | Needs |
| --- | --- | --- |
| `fakewatch.py`, a real Bluetooth stack in software with the rules of the [specification](../spec/protocol.md) | Every change here, and continuous integration | Python |
| JanusOS itself in QEMU, with its own Bluetooth host, services and storage | That the app and the firmware understand each other: before a release, and after a change of the protocol on either side | A build of the firmware |

### Against the watch in software

```sh
python3 -m venv ~/e2e && ~/e2e/bin/pip install -r tools/e2e/requirements.txt
tools/emulator.sh start
./gradlew assembleDebug
~/e2e/bin/python tools/e2e/run.py --apk app/build/outputs/apk/debug/app-debug.apk
```

It takes about four minutes. It pairs, refuses and pairs again at once, copies the time and the
history, travels to another time zone, leaves the clock to the watch's user for a while, changes a
setting, finds the watch and the phone, loses the connection in every way, restarts and updates the
app, replaces a key, and unpairs. `--reboot` also restarts the phone. `--serial` names another
emulator than the one on port 5554. The screen has half its resolution meanwhile, as an emulator
without a graphics card needs a second for a whole one.

### Against JanusOS

In the firmware's repository, build JanusOS for QEMU with a radio and the companion. Its
`docs/development/testing.md`, "A phone for QEMU", says how, and calls the build `phone`. Then
name that directory:

```sh
~/e2e/bin/python tools/e2e/run.py --apk app/build/outputs/apk/debug/app-debug.apk \
    --janusos ~/janus/build/phone
```

`qemu-system-arm` has to be in the `PATH`. The test starts the simulator with a flash of its
own, answers on the watch as its user would, and also has the watch restart in the middle.
Between the firmware and its controller sits a small relay, which can take the watch
out of range: the emulator's radio has no way to do that from outside.

### Good to know

netsim is one process for all emulators of a user, with one port (6402) where each
connection is another controller. Everything on it hears everything else, so a test knows
its watch by the address. JanusOS in QEMU always has the same address: run one of them at
a time.

To look by hand, ask the app for its state or for work:

```sh
adb shell content call --uri content://io.github.troymitchell.janus.debug --method state
```

What this cannot show: range, interference, battery life, the pairing dialogs of phone
makers, and how the glass feels in the hand. The emulator runs Android 16. What older
versions do with a refused key is only played in the unit tests.

## In continuous integration

[`.github/workflows/ci.yml`](../.github/workflows/ci.yml) has two jobs. `check` runs
`./gradlew check` and keeps the packages, the release unsigned. `device` then runs the
tests in the app and end to end in an emulator. Actions are pinned by commit.

[act](https://nektosact.com) runs both on your own machine, with docker and `/dev/kvm`:

```sh
act push --pull=false -P ubuntu-24.04=ghcr.io/catthehacker/ubuntu:act-latest --network bridge \
  --container-daemon-socket - --container-options "--device /dev/kvm" --rm
```

- `--network bridge` gives the job a network of its own. In act's usual one, that of the machine, its
  adb and its netsim meet those that run already.
- `--container-daemon-socket -` keeps docker's socket out of the job.
- A job fetches a JDK and 1 GB of libraries, `device` also an emulator with a system image: 6 GB
  on the disk until the container is gone. `--job check` runs only the first.
- Behind a slow network give Gradle a copy of the libraries you have, `modules-2` of its cache
  without the `*.lock` files: add `-v <directory>:/gradle-ro:ro,z` to the container's options and
  `--env GRADLE_RO_DEP_CACHE=/gradle-ro`.
- act 0.2.99 cannot keep artifacts: its server allows an upload and then refuses it. The steps that
  keep the packages and the reports are skipped there. Only a run on GitHub proves them.
- Its image is a newer Ubuntu than GitHub's.
