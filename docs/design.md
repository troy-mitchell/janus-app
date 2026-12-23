# Design

Janus was the god of doors: one face looks at the watch, the other at the phone. The
app is the quiet side of that pair. It is opened for a few seconds, often with one
hand, often while walking. Everything here follows from that.

## Principles

1. **One glance, one answer.** Each screen has one thing that is largest. On Today
   it is the steps. Nobody has to search for it.
2. **The thumb decides the layout.** What one *reads* is in the upper half. What
   one *touches* is in the lower half: navigation, the main action, sheets. A target
   is at least 48 dp, the main ones 56.
3. **Glass is for controls, not for content.** The glass layer floats above the
   content and holds navigation and actions. Numbers and charts lie on solid ground,
   never on glass, and glass never lies on glass.
4. **Honest.** What the watch does not measure is not there. Old values say how old.
   A switch moves when the watch has confirmed.
5. **Calm.** Nothing moves without a cause. Motion starts from the finger, follows
   it, and ends in a spring, not in an effect.

## Material: liquid glass

The material behaves like a thick, clear lens lying on the content.

| Property | How it looks | How it is made |
| --- | --- | --- |
| Refraction | Content bends near the rim, as in a drop. The middle stays readable | A shader takes the distance to the rim of the shape and moves the sample along its gradient |
| Dispersion | A trace of color in the bent zone, seen only when looked for | Red and blue are sampled a little apart |
| Frost | Enough blur that text behind does not compete | Blur before refraction, less for small shapes |
| Light | A thin highlight on the rim that turns with the phone, slowly | Rim normal against a light direction from the gravity sensor, very low amplitude |
| Depth | A soft shadow, wider for larger glass | |
| Touch | It swells under the finger, light gathers there, and it follows a drag a little | Scale and an inner glow with a spring |
| Merge | Two pieces that come close flow into one | A smooth minimum of their distances |

- Text and symbols on glass keep a contrast of 4.5 to 1. The glass measures how bright
  the content behind it is and changes its tint. It does not hope.
- Android 13 and newer have the shader. Android 12 has blur, tint and rim. With
  *remove transparency*, high contrast text or battery saver, the material is a solid
  surface of the same shape. All three are designed, not accidents.
- A frame with glass has to be drawn within 8 ms on a middle-class phone. Blur works
  on a smaller copy. Glass that does not change is not drawn again.

## Color

The background is the only place where the app has much color, and it says
something: a slow gradient that goes from the day's first light through noon to
evening blue, and warms as the day's goal comes near. It is dim enough to read on.

| Role | Light | Dark | Use |
| --- | --- | --- | --- |
| Ground | `#F2F2F6` | `#000000` | Behind everything |
| Surface | `#FFFFFF` | `#16161A` | Content cards |
| Ink | `#0B0B0F` | `#F7F7FA` | Text |
| Ink, quiet | 60 % | 60 % | Labels |
| Motion | `#0FA968` | `#30D158` | Steps, goal, "done". The green of the watch's own interface |
| Heart | `#E5304A` | `#FF5C72` | Heart rate only |
| Power | `#1FA2FF` | `#4DB8FF` | Battery and connection |
| Warning | `#B25E00` | `#FFB340` | Something needs the user |

Color never carries a meaning alone. Every state also has a word or a symbol.

## Type

The watch uses Instrument Sans for Latin text and Noto Sans SC for Chinese. The app
uses the same Latin face for numbers and titles, so that both screens look like one
product, and the phone's own font for everything longer. Figures in a changing number
are of equal width. Sizes follow the user's font scale up to 200 % without cutting
anything.

| Style | Size | Weight | Use |
| --- | --- | --- | --- |
| Hero | 76 sp | 550 | The one number |
| Title | 32 sp | 600 | Name of the screen |
| Headline | 20 sp | 600 | Card titles |
| Body | 17 sp | 400 | Text |
| Label | 13 sp | 500 | Units, captions |

## Space and shape

A grid of 4 dp. Screen margin 20, between cards 12, in a card 20. Corners are
continuous curves, not arcs: cards 28, sheets 36, controls fully round. A shape inside
another has the outer radius less the distance.

## Motion

| Motion | Spring | Remark |
| --- | --- | --- |
| Follow a finger | None | The same frame |
| Answer a tap | Stiffness 700, damping 0.75 | Begins on touch down |
| Move between screens | Stiffness 380, damping 0.9 | Starts at the thing touched. Follows the back gesture |
| A value arrives | Stiffness 120, damping 1 | Digits roll, the ring grows |

With *remove animations* everything is a short cross-fade. Haptics: a light tick when
a selection passes a step, a firm one when something is done, none for errors.

## Screens

```mermaid
flowchart LR
    Welcome --> Find --> Compare --> Today
    Today <--> Activity
    Today <--> Watch
    Watch --> Settings
```

**Welcome and find.** One sentence, one button at the thumb. The permission is asked
for when the button is pressed, with the reason above it. Watches nearby rise as drops
of glass, the nearest largest and lowest. One tap pairs.

**Compare.** The system shows the six digits. The screen behind says only: "Same number
on both? Confirm on both."

**Today.** The hero is a ring with the steps in it and the goal below. A glass capsule at
the top says how the watch is: connected, battery. Below the ring what else the watch has:
heart rate, distance. The main action is to sync. Pulling down does the same.

**Activity.** A week as bars, the day chosen by touching or sliding over them, its hours
below. Month as another range. The average and the best day in words.

**Watch.** The watch itself, drawn, with its name and battery. Find it, disconnect,
settings in groups, about, and last and apart: unpair.

The navigation is one floating glass bar with three places at the lower edge.
