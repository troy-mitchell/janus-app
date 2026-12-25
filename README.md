# Janus

The Android companion of watches that run JanusOS. It pairs with the watch, keeps its
clock right, copies the steps to the phone and changes the watch's settings. All data
stays on the phone: the app has no network permission.

| Today | At night | The week | The watch |
| --- | --- | --- | --- |
| ![Steps of the day in a ring](ui/screens/src/test/screenshots/today-light.png) | ![The same in dark](ui/screens/src/test/screenshots/today-dark.png) | ![A week of steps](ui/screens/src/test/screenshots/activity-light.png) | ![The watch and its settings](ui/screens/src/test/screenshots/watch-dark.png) |

## What it does

- **Pairs** with a comparison of six digits, and reconnects by itself from then on.
- **Sets the watch's clock** and zone, also after a journey and when summer time begins, unless
  you would rather do it yourself.
- **Copies the steps**, in quarters of an hour, whenever the two meet, and keeps them for good:
  today, by the hour, by week and month.
- **Shows** the battery, and the distance if the watch measures it.
- **Changes settings** of the watch: brightness, raise to wake, language, goal, name.
- **Finds** the watch from the phone, and the phone from the watch.

It speaks the [Janus Companion Protocol](spec/protocol.md), which is made to grow:
notifications, music, weather and updates have their place in it and are not built yet.

Status: tested end to end in the Android emulator against JanusOS in QEMU. It has not met a
real watch or a real phone yet.

## Install

Android 12 or newer runs the app. Take `janus-v<version>.apk` from the releases on GitHub. The file
with `-debug` is for work on the app. [Releases](docs/release.md) says what is in them.

## Build

JDK 21 and the Android SDK are needed. `tools/sdk.sh build` fetches the parts of the SDK into
`ANDROID_HOME`. Then:

```sh
./gradlew assembleDebug      # app/build/outputs/apk/debug/
./gradlew check
```

The full glass material needs Android 13.

## Read

- [Architecture](docs/architecture.md): the modules, the life of a connection, the sync
- [Design](docs/design.md): principles, material, color, type, motion, screens
- [Testing](docs/testing.md): what runs where, end to end with a simulated watch
- [Releases](docs/release.md): which file, the version, the key, step by step
- [Protocol](spec/protocol.md): the Janus Companion Protocol, a copy from JanusOS
- [AGENTS.md](AGENTS.md): the rules for changes

## License

[GPL-3.0-only](LICENSE).
