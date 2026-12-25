# Add a setting of the watch

A setting belongs to the watch. The app shows the ones the watch says it has, and asks for a change. So a new
one begins in JanusOS and goes through the app in the direction of the data. The switch *Set time automatically*
came this way (*watch, screens: let the user set the watch's clock*) and is the example here: `Settings.time.automatic` in the protocol,
`automaticTime` in the app.

## The protocol

1. Define it in JanusOS, with a limit and a vector, and bring the copy here:
   [the copy of the specification](../../spec/AGENTS.md#bring-a-new-version). Wire then compiles the new field.
   It is optional, so everything still builds and works without the next steps.
2. [`Services.kt`](../../core/protocol/src/main/kotlin/io/github/troymitchell/janus/protocol/Services.kt): if
   the specification gives the value a range or a length, `SettingsService.SET` checks it. A switch needs
   nothing.
3. [`FakeWatch.kt`](../../testing/fakes/src/main/kotlin/io/github/troymitchell/janus/fakes/FakeWatch.kt): the
   watch the tests talk to has the setting from the start and takes a change of it (`with` at the end of the
   file). If it changes what the watch does, as this one refuses `time.Set`, the fake does so too.

## The model

4. [`Watch.kt`](../../core/model/src/main/kotlin/io/github/troymitchell/janus/model/Watch.kt): a field in
   `WatchSettings` and one in `SettingsChange`, null by default. Say what null means, and the unit.
5. [`Translation.kt`](../../core/watch/src/main/kotlin/io/github/troymitchell/janus/watch/Translation.kt):
   `toModel` and `toSchema`, and both directions in
   [`TranslationTest`](../../core/watch/src/test/kotlin/io/github/troymitchell/janus/watch/TranslationTest.kt).
6. Does anything follow from the value on the phone? Most often not. If so, it is decided in `heard` of
   [`Attendance.kt`](../../core/watch/src/main/kotlin/io/github/troymitchell/janus/watch/Attendance.kt), where
   all the watch says comes in its order, and tested in
   [`ConnectedTest`](../../core/watch/src/test/kotlin/io/github/troymitchell/janus/watch/ConnectedTest.kt). Test
   the change from both sides, and a watch that does not have the setting. *Same as phone* for the language is
   another example ([`LanguageTest`](../../core/watch/src/test/kotlin/io/github/troymitchell/janus/watch/LanguageTest.kt)):
   there the phone also changes a setting by itself, and must not do so for ever when the watch does not want it.

## The page

7. [Design](../design.md#screens): where it stands and what kind of row it is. A yes or no is a switch, one of a
   few a row with a sheet, a rough value a slider, an exact number the dial.
8. [`WatchModel.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/WatchModel.kt):
   `plus` and `minus` at the end of the file. Without them the row never shows that it waits, and nothing fails
   to compile. Two values that are one choice, as the language and whether it is the phone's, are one wish.
   [`WatchModelTest`](../../ui/screens/src/test/kotlin/io/github/troymitchell/janus/screens/WatchModelTest.kt)
   has a test for it.
9. [`SettingsScreen.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/SettingsScreen.kt):
   the row, in the group of what it is about. It is there only if the value is not null, and has the `wish` and
   `connected`. Add the value to the first line of the group, which leaves out a group without rows. If it asks
   in a sheet, add a `Question` and its sheet.
10. Name and note in [`values`](../../ui/screens/src/main/res/values/strings.xml) and
    [`values-zh`](../../ui/screens/src/main/res/values-zh/strings.xml).

## The watches that are played

11. [`PlayWatchCenter.kt`](../../testing/fakes/src/main/kotlin/io/github/troymitchell/janus/fakes/PlayWatchCenter.kt),
    for the demo mode, with its test,
    [`Play.kt`](../../ui/screens/src/play/kotlin/io/github/troymitchell/janus/screens/Play.kt) for the tests of
    the screens, and `with` in
    [`GalleryActivity.kt`](../../ui/screens/src/androidTest/kotlin/io/github/troymitchell/janus/screens/GalleryActivity.kt).
    The first two have a value for it, the first and the last take a change.
12. [`ScreensTest`](../../ui/screens/src/test/kotlin/io/github/troymitchell/janus/screens/ScreensTest.kt): the
    row is there, sends the change, waits for the answer, and is absent on a watch without it.

## End to end

A setting that only stores a value is covered by the steps for the brightness. One from which something follows
gets its own:

13. [`DebugProvider.kt`](../../app/src/debug/kotlin/io/github/troymitchell/janus/DebugProvider.kt): a method to
    change it, and its value in `state`.
14. [`watch.py`](../../tools/e2e/watch.py) says what a step may ask of a watch,
    [`fakewatch.py`](../../tools/e2e/fakewatch.py) and [`qemuwatch.py`](../../tools/e2e/qemuwatch.py) do it, and
    [`run.py`](../../tools/e2e/run.py) has the step. A watch without the setting skips it.

## Check

- `./gradlew check` fails with the pictures that have changed. For a new row these are `settings-*`, and those
  where the page lies behind a sheet: `goal-*`, `language-*`, `name-light`, `timeout-dark` and `offline-zh`. The
  [README](../../README.md) has one as well, `docs/images/settings.png`.
- Record them with `./gradlew :ui:screens:recordRoborazziDebug` and look at each one, also in Chinese and with
  large text.
- [End to end](../testing.md#end-to-end), against JanusOS too, as the protocol has changed.
- Write what is true now: [the protocol](../protocol.md), [architecture](../architecture.md) if something
  follows from the value, and the [README](../../README.md) if a user would look for it.
