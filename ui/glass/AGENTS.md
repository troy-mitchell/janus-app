# Developing ui:glass

The design system. It owns the material, colors, type, space, motion, haptics, the
controls and the figures. It knows nothing of watches: no type of `core:model`, no text
beyond the few words the controls themselves need. [Design](../../docs/design.md) says
how things should look and why.

| Package | Has |
| --- | --- |
| `theme` | Tokens: read them through `Janus`, never write a color or a spring elsewhere |
| `material` | The glass. `GlassSource` is what lies behind, `Modifier.glass` the piece above |
| `control` | What a finger uses |
| `figure` | What is only looked at: ring, chart, rolling number, the sky of the day and that of the first steps |

## Rules

- No Material components, and no other library for the glass. Android, Compose and one
  shader are enough.
- The shader in `GlassShader.kt` and the Kotlin in `GlassTone.kt` say the same about
  contrast. Change both or none; `ContrastTest` proves the Kotlin side for any content.
- Every light that is put on glass goes below the veil and the tint. Above them it takes
  the contrast away.
- The material has three forms: `LENS` with the shader, `FROST` for Android 12, `SOLID`
  for users who want no transparency and for battery saver. A change is looked at in all
  three.
- Glass does not lie on glass. In a sheet use `SolidButton`.
- What has a shadow fades in a `shadowLayer`, not in a `graphicsLayer`, `fadeIn` or `fadeOut`. A layer that is
  half transparent is cut at its own size, and the shadow ends in a dark box. `ShadowTest` looks for the edge.
- A gesture is never taken out of the tree while it can move something: its animations run in it and end
  with it. Give it a condition to ask instead, as `Modifier.pulls` has.
- `Janus.colors.begin`, `BeginSky` and `ButtonKind.BEGIN` are the colors of the launcher icon and
  belong to the pages before there is a watch. All other pages have `LivingBackground` and `MAIN`.
- Words that stand in `BeginSky` without glass between get `Modifier.inSky()`: no star is drawn
  behind them. `ContrastTest` counts on it and proves the colors of the sky alone.
- The places of its stars are in `res/raw/stars_*.bin`, as a phone would need half a second to find
  them. `StarMaker` in the tests makes them. After a change to it `BeginSkyTest` fails, writes the
  new files and says where they are.
- Read animated values while drawing or placing, not in the composition. Nothing may ask
  for a frame at rest.
- Each control has a role, a state and a value for TalkBack, works with a keyboard, right
  to left and at 200 % text, and is at least 48 dp large.
- What is disabled uses `OFF` and quiet ink, not transparency of the whole.

## Verify

`./gradlew :ui:glass:check` runs the behavior tests, compares the pictures and runs lint.
`RestTest` fails when something is drawn at rest. For a change to the material look at
the pictures in full size (`recordRoborazziDebug -Pjanus.shots.large`) and at the
gallery of `ui:screens` on a device, where it moves. The time of a frame can only be
judged on a real phone.
