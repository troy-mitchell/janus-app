# The figures

What is only looked at: values as a picture, and the light behind the pages. How they look is in design: the
[ring](../../../../../../../../../../../docs/design.md#ring), the
[chart](../../../../../../../../../../../docs/design.md#chart), the
[sky of the day](../../../../../../../../../../../docs/design.md#the-sky-of-the-day) and that
[before there is a watch](../../../../../../../../../../../docs/design.md#before-there-is-a-watch).

| File | Has |
| --- | --- |
| `ProgressRing.kt` | A share of a goal, and more than all of it |
| `BarChart.kt` | Values side by side. The one figure a finger can use: it chooses a bar |
| `RollingNumber.kt` | A number that rolls to the next one |
| `LivingBackground.kt` | The hour and the nearness of the goal, as light behind the places |
| `BeginSky.kt`, `MilkyWay.kt` | The sky of the launcher icon, behind the pages before there is a watch |

- A value that is missing is null and draws nothing, not 0: the ring is a frame, a day that has not come has no
  bar.
- A ring and a chart lie on solid ground or on the background, never on glass.
- A figure can be heard: the number says the new value while it still rolls, and each bar speaks for itself. The
  ring has no words. The page that shows it says them.
- A figure moves only from the value it showed to the next. At rest it asks for no frame, and the skies do not
  move by themselves.
- `BeginSky` and `Janus.colors.begin` belong to the pages before there is a watch, `LivingBackground` to all
  others. One tells what the app is, the other how the day goes.
- Words that stand in `BeginSky` without glass between get `Modifier.inSky()`: no star is drawn behind them.
  `ContrastTest` counts on it and proves the colors of the sky alone.
- The places of the stars are in `res/raw/stars_*.bin`, as a phone would need half a second to find them.
  `StarMaker` in the tests makes them. After a change to it `BeginSkyTest` fails, writes the new files and says
  where they are. The icon finds its own in the same way in `art/icon/stars.js`: change both.
- The colors of the hours are in `Day`, and a table in the design has the same.

## Verify

`./gradlew :ui:glass:check`. `FiguresTest` uses the chart and the number, `BeginSkyTest` counts stars,
`RestTest` fails when something is drawn at rest, and `SkyShots` has the skies at several hours and on a wide
screen.
