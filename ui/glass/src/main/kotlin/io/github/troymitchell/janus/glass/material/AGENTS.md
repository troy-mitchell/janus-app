# The glass

Draws a body of glass behind a content: what lies behind, bent and frosted, with light and shadow. It knows no
control, and no meaning of a color. How it should look, with all numbers, is in
[the material](../../../../../../../../../../../docs/design.md#material-liquid-glass).

| File | Owns |
| --- | --- |
| `Glass.kt` | `Modifier.glass` and `glassPiece`: the pieces of a group, and how each form draws them |
| `GlassSource.kt` | What lies behind, captured once and drawn again by the glass above |
| `GlassStyle.kt` | The bodies: thickness, edge, frost, shadow. Such numbers belong here |
| `GlassShader.kt` | The form with bent light, for Android 13 and newer |
| `GlassTone.kt` | How far the veil has to cover for text to be read |
| `GlassQuality.kt` | Which of the three forms: what the phone can do and the user wants |
| `GlassTouch.kt` | How a piece gives way to a finger |
| `Light.kt` | Where the light comes from, and that it turns a little with the phone |
| `ShadowLayer.kt` | A layer that is large enough for a shadow |

- Glass is never inside its own source: it would have to show itself. What floats is a sibling after the source.
- `GlassShader.kt` and `GlassTone.kt` say the same about the veil. Change both or none. `ContrastTest` proves
  the Kotlin side for any content.
- A light that is put on glass goes below the veil and the tint. Above them it takes the contrast away.
- The three forms are one material. Look at a change in `LENS`, `FROST` and `SOLID`: nobody who sees one of them
  knows the others.
- What has a shadow and fades does it in a `shadowLayer` with `GlassStyle.reach`. A layer that is half
  transparent is cut at its own size, and the shadow ends in a dark box.
- Read what moves (light, touch, places) while drawing or placing, not in the composition. Nothing here asks for
  a frame at rest.
- A group draws six pieces at most (`MAX_PIECES`). The shader has room for no more.
- The switches of the system in `GlassQuality.kt` have no public name. One that cannot be read counts as off.

## Verify

`./gradlew :ui:glass:check`. `ContrastTest`, `ShadowTest` and `RestTest` are the rules above. The pictures of
`ComponentShots` show the bodies in all forms: look at them with `-Pjanus.shots.large`, and at the
[gallery](../../../../../../../../../../../docs/testing.md) on a device, as nothing else shows how the edge
moves.
