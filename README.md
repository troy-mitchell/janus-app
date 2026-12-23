# Janus

The Android companion of watches that run JanusOS. It pairs with the watch, keeps its
clock right, copies the steps to the phone and changes the watch's settings. All data
stays on the phone: the app has no network permission.

Status: under construction.

## Build

JDK 21 and the Android SDK are needed. Then:

```sh
./gradlew assembleDebug      # app/build/outputs/apk/debug/
./gradlew check
```

Android 12 or newer runs the app. The full glass material needs Android 13.

## Read

- [Architecture](docs/architecture.md): the modules, the life of a connection, the sync
- [Design](docs/design.md): principles, material, color, type, motion, screens
- [Testing](docs/testing.md): what runs where, end to end with a simulated watch
- [Protocol](spec/protocol.md): the Janus Companion Protocol, a copy from JanusOS
- [AGENTS.md](AGENTS.md): the rules for changes

## License

[GPL-3.0-only](LICENSE).
