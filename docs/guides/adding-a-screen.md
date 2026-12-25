# Add a screen

A screen gets a view and callbacks and draws them. It knows no model of state, no watch center and no other
screen. As an example follow *About this watch*:
[`AboutScreen.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/AboutScreen.kt),
`Route.ABOUT`.

## Before the code

1. [Design](../design.md#screens): the one thing that is largest, what is touched, and where one comes from. Is
   it a page of its own? A single choice is a sheet, and something about the present state belongs to the
   capsule or a notice. The bar has three places. A page lies below one of them.
2. Read the rules of [`ui:screens`](../../ui/screens/AGENTS.md).

## A page behind the watch

3. [`Route.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/Route.kt): a name in
   `Route`. `routes` puts a detail above its place. With that the bar becomes the way back, and the motion and
   the back gesture are there.
4. A file for the screen, with `Page` from
   [`Page.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/Page.kt) around it: it has
   the column, the title, the room below the clock and above the bar, and the name for TalkBack. Use the
   controls and tokens of [`ui:glass`](../../ui/glass/AGENTS.md). If one is missing, it is made there.
5. If the page shows more than one value from the model, make them into a view: a data class and a function
   without side effects, such as `todayView` in
   [`TodayScreen.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/TodayScreen.kt).
   What the watch does not have is null in it. Its test is in
   [`ViewsTest`](../../ui/screens/src/test/kotlin/io/github/troymitchell/janus/screens/ViewsTest.kt).
6. State that outlives the page belongs to a class like
   [`WatchModel`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/WatchModel.kt), held by
   [`JanusModel`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/JanusModel.kt).
7. `Screen` in
   [`JanusApp.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/JanusApp.kt): the
   branch that collects the state and hands it over. A page that needs no watch stands beside `PRIVACY`, any
   other in the inner `when`, whose `else` is *About this watch*: a new name without a branch of its own shows
   that page.
8. The row that leads there, such as those in
   [`WatchScreen.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/WatchScreen.kt),
   with `onDetail`.
9. All texts in [`values`](../../ui/screens/src/main/res/values/strings.xml) and
   [`values-zh`](../../ui/screens/src/main/res/values-zh/strings.xml), numbers and dates through
   [`Formats.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/Formats.kt).

## A page before there is a watch

These are different: they lie on the `Stage` in
[`PairingScreens.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/PairingScreens.kt),
which has the sky and the figure.
[`PairingModel`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/PairingModel.kt) says
which one is open, as the way to a watch outlives a page, and `routes` has their order. The main button is
`ButtonKind.BEGIN`, and every word that is not on glass has `Modifier.inSky()`.
[`BeginTest`](../../ui/screens/src/test/kotlin/io/github/troymitchell/janus/screens/BeginTest.kt) goes through
all of them: add the new one.

## Tests

10. [`ScreensTest`](../../ui/screens/src/test/kotlin/io/github/troymitchell/janus/screens/ScreensTest.kt): go
    there by the row, do what the page is for, and go back. The state without a connection, and without the
    value, if there is one.
11. [`ScreenShots`](../../ui/screens/src/test/kotlin/io/github/troymitchell/janus/screens/ScreenShots.kt):
    light, dark, Chinese, large text and a small phone. Take the way a user takes, with `open`.
12. A state that cannot be reached by tapping gets a scene in
    [`PlayScene.kt`](../../testing/fakes/src/main/kotlin/io/github/troymitchell/janus/fakes/PlayScene.kt), so
    that the demo mode has it too.
13. [`trial.py`](../../tools/release/trial.py): it opens every page of a release by its English texts. Add the
    new one to its steps.

## Check

- `./gradlew :ui:screens:recordRoborazziDebug --tests '*ScreenShots*'`, and look at each new picture. No other
  picture has changed.
- `./gradlew check`.
- In the [gallery](../testing.md) on a device: go in and out, by the back gesture as well, turn the phone, and
  once with TalkBack and with animations removed.
- The page is in [design](../design.md#screens).
