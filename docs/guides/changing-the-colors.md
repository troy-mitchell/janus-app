# Change the colors

The look the app has is the measure, and its colors carry meanings that the watch's own interface shares. So
begin with the reason, not with a value.

## The colors of the pages

1. [Color](../design.md#color) in the design: what the token says and where it may be used. A new meaning is a
   new token, not another use of one that is there. Write the change into the table first.
2. [`Colors.kt`](../../ui/glass/src/main/kotlin/io/github/troymitchell/janus/glass/theme/Colors.kt):
   `LightColors` and `DarkColors`, or `BeginColors` for the pages before there is a watch. `DesignTest` compares
   them with the tables, both ways. A new token is a field of the class, so both themes need it.
3. The same section has the [contrast](../design.md#contrast-on-solid-ground) of the pairs, and the test computes
   them again. If text loses its 4.5 to 1, `ContrastTest` fails: change the color, not the test.
4. Colors that are not tokens, each for a reason:
   - The sky of the day, `Day` in
     [`LivingBackground.kt`](../../ui/glass/src/main/kotlin/io/github/troymitchell/janus/glass/figure/LivingBackground.kt),
     with [its table](../design.md#the-sky-of-the-day).
   - The veil of the glass in
     [`GlassTone.kt`](../../ui/glass/src/main/kotlin/io/github/troymitchell/janus/glass/material/GlassTone.kt).
     Its bounds belong to the ink: with another ink the proof in that file is another.
   - The drawn watch in
     [`WatchFigure.kt`](../../ui/screens/src/main/kotlin/io/github/troymitchell/janus/screens/WatchFigure.kt).
     Metal and strap are things, not meanings.
   - What shows before the first frame, in the [light](../../app/src/main/res/values/themes.xml) and the
     [dark](../../app/src/main/res/values-night/themes.xml) theme of the app. It is `ground`. No test compares
     it.
5. The green `motion` is that of the watch. Change it in JanusOS as well, or not at all.

## The icon

6. The icon and the pages before there is a watch have the same light. Read
   [what must not be changed](../design.md#the-icon), and change both or none.
7. [`art/icon`](../../art/icon/README.md) draws it and makes every size. Nothing in `res/mipmap-*` is edited by
   hand.

## Check

- `./gradlew :ui:glass:testDebugUnitTest --tests '*DesignTest*' --tests '*ContrastTest*'`.
- `./gradlew check` names every picture that has changed. Think first which ones should: a change of `heart`
  that shows on Today without a heart rate is a mistake.
- Record them in both modules with `./gradlew recordRoborazziDebug`, which also makes the pictures of the
  [README](../../README.md) and those in the design. Look at each one: light, dark, and the forms `frost` and
  `solid` of the glass.
- Look at it in the [gallery](../testing.md) on a phone, outside in the sun and at night.
