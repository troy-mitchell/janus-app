# Testing

| Level | Where | Needs |
| --- | --- | --- |
| Links between documents, an `AGENTS.md` for each module, the copy of the specification | `tools/docs.py`, `tools/spec.py` | Python |
| What signs, reads and publishes a release | `tools/release/test_release.py` | Python, a JDK, the SDK's build tools |
| Protocol against the conformance vectors | `core:protocol` | JVM |
| Connection, sync and adapter against a watch in memory, with virtual time | `core:watch` | JVM |
| Bluetooth against a system and a watch that are played | `platform:bluetooth` | JVM with Robolectric |
| Database and preferences | `platform:storage` | JVM with Robolectric |
| Controls and pages used by a finger, a keyboard and TalkBack | `ui:glass`, `ui:screens` | JVM with Robolectric |
| Components and screens, as screenshots | `ui:glass`, `ui:screens` | JVM with Robolectric |
| The tables of the [design](design.md) against the theme, contrast, nothing drawn at rest | `ui:glass` | JVM with Robolectric |
| The service, permissions and ringing | `app`, `test` | JVM with Robolectric |
| The app on a device with a play watch | `app`, `androidTest` | Emulator |
| The app against a watch, over Bluetooth | [End to end](#end-to-end) | Emulator, Bumble or QEMU |
| The release, signed and shrunk, used by its screens | [`trial.py`](../tools/release/trial.py) | Emulator, Bumble |

`./gradlew check` runs all but the last three, lint, the style, the copy of the specification, the links in the
documents, the tests of the release scripts, and whether the licences page has every library of the
release. It needs no device. While you work, run only what you need: a module (`./gradlew :core:watch:test`,
`:ui:glass:check`), or a class with `--tests '*DesignTest*'` after `test` or `testDebugUnitTest`.

`./gradlew ktlintFormat` repairs the style.

## Pictures

Each picture is compared with the one in the repository:

| Made by | Is in | Shows |
| --- | --- | --- |
| `ComponentShots`, `SkyShots` in `ui:glass` | `src/test/screenshots` of the module | The material in its three forms, the backgrounds |
| `ControlShots` in `ui:glass` | The same | Each control in all its states, for the [design](design.md#controls) |
| `ScreenShots`, `IconShots` in `ui:screens` | `src/test/screenshots` of the module | Every screen in light, dark, Chinese, large text, and the icon |
| `ReadmeShots` in `ui:screens` | [`docs/images`](images/) | The pictures of the [README](../README.md), larger than the others |

After an intended change, record them with `./gradlew recordRoborazziDebug` and look at each one
before the commit. One that has changed without a reason you know is a fault. Those of the tests are
small, one pixel to a dp; `-Pjanus.shots.large` records them in full size to look at, not to commit.
What differs after a failure is in `build/outputs/roborazzi` of the module. On a computer without
fontconfig the test of a changed picture still fails, but with `Fontconfig head is null`: the comparison
could not be drawn.

What is played in them is made up, with no data of a person. The pictures of the README also show only what a
watch of today measures.

The glass is drawn by the same code and the same shaders in these tests as on a phone.
What moves is best seen in the gallery, the screens with a played watch and without
Bluetooth, on an emulator with Android 13 or newer:

```sh
./gradlew :ui:screens:installDebugAndroidTest
adb shell am start -n io.github.troymitchell.janus.screens.test/io.github.troymitchell.janus.screens.GalleryActivity --es scene welcome
```

The scenes are `home`, `welcome`, `off`, `blocked` and `ring`.

## Tools

`tools/sdk.sh build` puts the parts of the Android SDK that the build needs into
`ANDROID_HOME`, and `tools/sdk.sh emulator` also those for a device. It has its own version of Google's
installer, beside any other that is there, so that it does the same on every machine.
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
history, travels to another time zone, leaves the clock to the watch's user for a while, speaks another language,
changes a setting, finds the watch and the phone, loses the connection in every way, restarts and updates the
app, replaces a key, and unpairs. `--reboot` also restarts the phone. `--serial` names another
emulator than the one on port 5554. The screen has half its resolution meanwhile, as an emulator
without a graphics card needs a second for a whole one.

The step for the language changes that of the whole phone, to Chinese, to French and back to English. Android has
no command for it. The debug build has a small program, `SystemLanguage`, that the shell of adb runs out of the
installed package, with the shell's own permission: the app has none for it and never runs it. The change is there
at once, as from the page of the system's settings, and the phone does not restart. The step ends in English
also when it fails, as others look for English texts. To do it by hand:

```sh
adb shell 'CLASSPATH=$(pm path io.github.troymitchell.janus.debug | cut -d: -f2) \
    app_process / io.github.troymitchell.janus.SystemLanguage zh-CN'
```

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

[`ci.yml`](../.github/workflows/ci.yml) runs for each push to `main`, for each pull request, by
hand, and as a part of a [release](release.md):

| Job | What it runs |
| --- | --- |
| Check and build | `./gradlew check`, then both packages, once |
| Tests on a device | With these packages, in an emulator: `app/src/androidTest` by `tools/device-tests.sh`, then `tools/e2e/run.py` |

[`release.yml`](../.github/workflows/release.yml) goes on with the same packages:
[what each of its jobs stops](release.md#what-each-job-stops). The packages, the release unsigned, are kept
for 14 days in the artifact `packages`, the reports of a failed check in `failed-check`, and the screen and
the log of a device that failed in `failed-device`.

Actions are pinned by commit. The checksum of the Gradle wrapper is checked before it runs, and the
wrapper checks that of the Gradle it fetches.

### On your own machine

[act](https://nektosact.com) runs both workflows in containers like GitHub's, with docker, `/dev/kvm` and the
image `ghcr.io/catthehacker/ubuntu:act-24.04`. [`act.sh`](../.github/act.sh) gives it the options they need.
Nothing is published, whatever the workflow:

```sh
docker pull ghcr.io/catthehacker/ubuntu:act-24.04
.github/act.sh ci                       # as a push to main
.github/act.sh ci --job check           # only the first job
.github/act.sh release                  # a rehearsal, as started by hand
```

A release needs a clone with the tag in it. The tag never comes into your repository that way, and `act.sh` makes
a key for the run:

```sh
git clone -b main . ../janus-rehearsal
git -C ../janus-rehearsal tag v0.0.1
.github/act.sh -C ../janus-rehearsal -w build/act release v0.0.1
```

act takes the tree as it is, with changes that are not committed. `prepare.py` stops at those, so commit them
in the clone. A job with an emulator fetches 6 GB, which are gone with its container. `SDK` and `LIBRARIES` in the
environment save that and the libraries, as the top of `act.sh` says.

What differs from GitHub:

- GitHub's machines have an SDK already, with an installer of another version, and in act there is none. `SDK` can name
  one like theirs, with such an installer in `cmdline-tools/latest`: no script may use it.
- act 0.2.99 cannot keep artifacts: its server allows an upload and then refuses it. The files go through a
  directory outside the containers instead, `handover` in act's work directory, where they can be
  looked at after the run ([`handover`](../.github/actions/handover/action.yml)).
- The last job of a release lists the files and the text it would publish. The certificate is `***` there: act
  hides every line of the throw-away key's file.
- The environment `release`, the rules for branches and tags, and the permissions of the token are GitHub's.
  Only a run there proves them.
