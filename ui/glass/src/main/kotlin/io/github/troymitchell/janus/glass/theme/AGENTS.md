# The tokens

Color, type, space, radii, shapes, springs and haptics. All other code reads them through `Janus`, `Space`,
`Radius` and `Springs`. What each is for is in [design](../../../../../../../../../../../docs/design.md#color).

| File | Owns |
| --- | --- |
| `Colors.kt` | `JanusColors` in light and dark, and `BeginColors` of the pages before there is a watch |
| `JanusType.kt` | The type scale: Instrument Sans for Latin, and the system's font for other scripts |
| `Space.kt` | Distances, the sizes of a target, radii |
| `Shapes.kt` | The corner that eases into its curve |
| `Motion.kt` | The three springs, what the hand feels, and whether things may move |
| `Indication.kt` | How things on solid ground answer to a press and to the focus |
| `Theme.kt` | `JanusTheme`, and `Janus` to read it |

- A color, a style of type, a spring is written here. A screen that needs another one has a question about the
  design first.
- The tables in `docs/design.md` have the same values, and `DesignTest` compares them both ways. A new token
  gets a row there with what it is for.
- A color has a meaning, not a place: `motion` is steps and goals, not "green button". `begin` belongs to the
  pages before there is a watch, `power` to the focus of a keyboard.
- Colors that carry text or a meaning keep their contrast: 4.5:1 for text, 3:1 for what else has to be told
  apart. `ContrastTest` tries them on every ground.
- What moves without an end asks `Janus.motion`. The system ends only those that have one.
- The hand feels a step, and that something is done. An error is seen, not felt.

## Verify

`./gradlew :ui:glass:testDebugUnitTest --tests '*DesignTest*' --tests '*ContrastTest*'`, then `./gradlew check`:
a token that changes shows in pictures of both `ui` modules. The way is in
[changing the colors](../../../../../../../../../../../docs/guides/changing-the-colors.md).
