# The controls

What a finger uses, and the text and symbols that go with it. When to use which, with its states and a picture
of each, is in [design](../../../../../../../../../../../docs/design.md#controls).

| File | Has |
| --- | --- |
| `Button.kt` | `GlassButton` that floats, `SolidButton` and `RoundButton` on solid ground |
| `GlassBar.kt` | The navigation bar, its drop for the main action, and the way back in its place |
| `StatusCapsule.kt` | How the watch is, and the pull that syncs |
| `Rows.kt` | `Card`, `Group`, and the rows: link, switch, choice, fact |
| `Switch.kt`, `Slider.kt`, `Dial.kt`, `Segments.kt` | One of two, a rough value, an exact number, one of a few |
| `Lens.kt`, `Knob.kt` | What is chosen: a lens while a finger holds it, solid at rest |
| `Sheet.kt` | `GlassSheet`, `ConfirmSheet`, and the `SheetHost` they are shown in |
| `Field.kt`, `EmptyState.kt`, `Text.kt` | A line to type, a page without content, text and symbols |
| `Symbols.kt` | The small icons |

- Each control has a role, a state and a value for TalkBack, works with a keyboard, right to left and at 200 %
  text, and is at least 48 dp large.
- A control shows what is, and beside it the `wish`. While the two differ, the thumb is glass or the row shows
  its sign, and TalkBack hears that it waits. A control never moves to the wish by itself.
- Glass does not lie on glass. On a sheet or a card use `SolidButton`. The bar makes room while a sheet is open,
  by `SheetHost.covered`.
- What is under a finger is glass. A switch, a slider and segments have a source of their own for that and need
  to know the `ground` they stand on, or the glass shows another color than what is around it.
- What cannot be used now keeps its text readable: the fill has `OFF`, the text the quiet ink, a lone symbol
  `OFF_SYMBOL`. Do not fade the whole. Only the thumb and the track, which have no text, may.
- A gesture is never taken out of the tree while it can move something: its animations run in it and end with
  it. Give it a condition to ask instead, as `Modifier.pulls` has.
- The bar, segments and a slider report once, when the finger is lifted: each report is a message to the watch
  or a page that changes. The dial reports every step, so its sheet has a button that sends the last one.
- A symbol has a grid of 24, lines of 1.8 (2.6 for the bars of *Activity*) and round ends. One that points
  somewhere has `mirror = true`.
- The only words here are those a control needs for itself, such as *Close*: `glass_` in `values` and
  `values-zh`. All others come from outside.

## Verify

`./gradlew :ui:glass:check`. `ControlsTest` and `SheetTest` use each control with a finger, a keyboard and
TalkBack. `ControlShots` has one picture of each in all its states, light beside dark, and `ComponentShots` has
them together in the three forms, at 200 % and right to left. A new control gets a test, a picture and a section
in the design.
