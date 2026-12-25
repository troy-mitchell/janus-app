# The app

Puts the modules together and gives them a process. There is little to decide here,
and what there is has its own small class.

| File | Owns |
| --- | --- |
| `Graph.kt` | Builds every object by hand, once |
| `JanusApplication.kt` | The process: its scope, and the parts that live as long |
| `Background.kt`, `WatchService.kt` | The foreground service, which runs while a connection is wanted |
| `Notifications.kt` | The state of the connection, and the phone that rings |
| `Ringer.kt`, `AndroidAlarm.kt` | Find my phone: may it make a sound, and the sound |
| `Receivers.kt` | After a restart of the phone or an update; the buttons in notifications |
| `MainActivity.kt` | The window for `JanusApp` of `ui:screens`, or for the demo mode |
| `BluetoothQuestions.kt`, `ActivityDialogs.kt` | Permissions, system dialogs and the system's pages for the app, over the open activity. The first is the `BluetoothAccess` of the screens |
| `AndroidPhoneClock.kt` | The time and the zone, and the word of the system that one was changed |
| `AndroidPhoneLanguage.kt` | The system's first language, not this app's own, and the word that it was changed |
| `Broadcasts.kt` | Such a word of the system, as a flow |
| `Visibility.kt` | Whether the user looks, which decides how much the watch tells |
| `src/debug/` | The demo mode, and for scripts over adb `DebugProvider` and `SystemLanguage` |

- No logic of the watch here. If a class needs a watch to be tested, it belongs elsewhere.
- The service holds no connection. It keeps the process alive for the one in `core:watch`.
- A permission is a decision for the user: `permissions.txt` has the whole list of
  both variants, and `ManifestTest` compares it. The app has no `INTERNET`, and no full-screen intent.
- `DebugProvider` is only for who may dump the system, and is in no release. `SystemLanguage` never runs in the
  app: the shell runs it out of the package, to give the whole phone another language.
- Android does not say whether it has shown a question for a permission. `BluetoothQuestions` remembers a no of the
  user for that. Do not tell it from the time alone: a slow phone takes longer than a fast user.
- A text of a module overrides one of the same name in a library. Texts here begin with
  `status_` or `phone_ring_`.
- The release is shrunk but not obfuscated, and nothing of ours is found by reflection. Only
  [`trial.py`](../tools/release/trial.py) runs it: rehearse a [release](../docs/release.md) after a change of a dependency.
- The number of the next release is in `gradle.properties`, and `build.gradle.kts` makes the version of it. A key for
  releases never comes here.

## Verification

`./gradlew :app:check` has the manifest, the service, the ringing and the process with
Robolectric. `./gradlew :app:connectedDebugAndroidTest` opens the app in demo mode on a
device. The service, the notifications and the restart are seen end to end:
[testing](../docs/testing.md).
