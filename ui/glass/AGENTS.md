# Developing ui:glass

The design system. It knows nothing of watches: no type of `core:model`, and no text beyond the few words the
controls themselves need. [Design](../../docs/design.md) says how things look and why, and is changed first.

| Package | Has | May use |
| --- | --- | --- |
| [`theme`](src/main/kotlin/io/github/troymitchell/janus/glass/theme/AGENTS.md) | The tokens: color, type, space, springs, haptics | Nothing here but the form and the light of the glass, which `JanusTheme` sets |
| [`material`](src/main/kotlin/io/github/troymitchell/janus/glass/material/AGENTS.md) | The glass | `theme` |
| [`control`](src/main/kotlin/io/github/troymitchell/janus/glass/control/AGENTS.md) | What a finger uses | All three |
| [`figure`](src/main/kotlin/io/github/troymitchell/janus/glass/figure/AGENTS.md) | What is only looked at: ring, chart, rolling number, the skies | `theme` |

Each of them has rules of its own. These hold for all:

- No Material components, and no other library for the glass. Android, Compose and one shader are enough.
- Colors, type and springs come from `theme`, and the numbers of the glass from `GlassStyle`. Outside of them
  are only the hours of the sky in `figure`, the veil in `material`, and the black and white of shadows and
  lights. A size of type may be a share of a token, and is then listed in the
  [design](../../docs/design.md#type-scale).
- Read animated values while drawing or placing, not in the composition. Nothing may ask for a frame at rest: an
  open page would cost battery for as long as it is looked at.
- What a user cannot see, hear or feel in some way has to be there in another: large text, TalkBack, a keyboard,
  right to left, no animations, no transparency.
- A test never knows a page of the app. It shows one component on a `Bench`, or a picture in `Shots`. `Picture`
  in `src/testFixtures` compares pictures for `ui:screens` as well.

## Verify

`./gradlew :ui:glass:check` runs the behavior tests, compares the pictures and the tables of the design, and
runs lint. For a change to the material look at the pictures in full size
(`recordRoborazziDebug -Pjanus.shots.large`) and at the gallery of `ui:screens` on a device, where it moves:
[testing](../../docs/testing.md). The time of a frame can only be judged on a real phone.
