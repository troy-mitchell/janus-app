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
3. **What is held is glass, what is settled is solid.** The glass layer floats above
   the content and holds navigation and actions. Numbers and charts lie on solid ground,
   and glass never lies on glass. The thumb of a switch or a slider is solid too, and
   becomes glass while a finger holds it or the watch has not confirmed yet.
4. **Honest.** What the watch does not measure is not there. Old values say how old.
   A switch moves when the watch has confirmed.
5. **Calm.** Nothing moves without a cause. Motion starts from the finger, follows
   it, and ends in a spring, not in an effect.

## Material: liquid glass

The material behaves like a thick, clear lens lying on the content.

| Property | How it looks | How it is made |
| --- | --- | --- |
| Refraction | Content bends near the rim, as in a drop. The middle stays readable | A shader takes the distance to the rim of the shape and follows a ray through a rounded edge with Snell's law. The profile of the edge leaves the flat middle without a kink |
| Dispersion | A trace of color in the bent zone, seen only when looked for | Red and blue are sampled a little apart |
| Frost | Enough blur that text behind does not compete | Blur before refraction, less for small shapes |
| Veil | The body turns milky where the content would take away the contrast, and only there | Each point is mixed with the veil until its brightness is on the right side of a bound |
| Light | A thin highlight on the rim that turns with the phone, slowly | Rim normal against a light direction from the gravity sensor, very low amplitude |
| Depth | A soft shadow, wider for larger glass. It comes and goes with the glass and never shows an edge | What fades does so in a layer with room for its shadow |
| Touch | It swells under the finger, light gathers there, and it follows a drag a little | Scale and an inner glow with a spring |
| Merge | Two pieces that come close flow into one | A smooth minimum of their distances |

- Text and symbols on glass keep a contrast of 4.5 to 1, at rest and under a finger.
  Nothing is measured, and nothing adapts a moment too late: the veil makes it so by
  construction, for any content. `GlassTone` has the reason, `ContrastTest` the proof.
- What cannot be used now loses most of its color and its light, not its contrast. Its
  text can still be read.
- Android 13 and newer have the shader. Android 12 has blur, tint and rim. With
  *remove transparency*, high contrast text or battery saver, the material is a solid
  surface of the same shape. All three are designed, not accidents.
- A frame with glass has to be drawn within 8 ms on a middle-class phone. Blur works
  on a smaller copy. Glass that does not change is not drawn again: at rest no screen
  asks for a frame, except while the watch is searched for, set up, synced or ringing.

## Color

The background is the only place where the main pages have much color, and it says
something: a gradient that goes from the day's first light through noon to evening
blue, and gets a glow of rose as the day's goal comes near. Rose rather than yellow,
which turns to mud over blue. It is dim enough to read on, lies behind the upper half
only, and does not drift: when the minute changes it, it is drawn once.

| Role | Light | Dark | Use |
| --- | --- | --- | --- |
| Ground | `#F2F2F6` | `#000000` | Behind everything |
| Surface | `#FFFFFF` | `#16161A` | Content cards |
| Ink | `#0B0B0F` | `#F7F7FA` | Text |
| Ink, quiet | 62 % | 62 % | Labels. On glass 74 and 76 % |
| Motion | `#0FA968` | `#30D158` | Steps, distance, energy, goal, "done". The green of the watch's own interface |
| Motion, quiet | `#8CD2B2` | `#23703C` | The days that are not chosen: half way between the ground and the chosen one |
| Heart | `#E5304A` | `#FF5C72` | Heart rate only, once a watch measures it |
| Power | `#0E86E8` | `#4DB8FF` | Battery and connection |
| Warning | `#B25E00` | `#FFB340` | Something needs the user |
| Grave | `#B91C1C` | `#C92522` | The button that takes something away, and nothing else |

Color never carries a meaning alone. Every state also has a word or a symbol. Text on
Motion is ink, on Grave white.

**Before there is a watch** there are no steps and no goal, so there is no green and no hour
of the day either. The pages from the welcome to "Ready" have the colors of the launcher icon.
When the watch is there, their sky gives way to the background of the day.

| Role | Light | Dark | Use |
| --- | --- | --- | --- |
| Sky | Dawn: `#B3C3FF`, `#D0CBFB`, `#F3DDE9`, `#F7EEF1`, `#F2F2F6` | Night: `#172150`, `#0F1534`, `#080A18`, `#05060C` | From the top down, nearly the ground of the other pages at the thumb |
| Stars | White | White, warmer on the left and cooler on the right | The Milky Way, behind the upper half |
| Sun | `#FFB077`, `#FF6F9C`, `#A45CFF`, `#4668FF` | The same | From its lower left, what was, to its upper right, what comes |
| Begin | `#5548EA` | `#5548EA` | The one button that leads on. Its text is white |

- The stars are always the same ones and do not twinkle: nothing moves without a cause.
- No star is behind a word, and the lines and the sun fade before they reach one. So every word
  keeps 4.5 to 1, wherever large text or a small phone puts it.

## Type

The watch uses Instrument Sans for Latin text and Noto Sans SC for Chinese. The app
uses the same Latin face for numbers and titles, so that both screens look like one
product, and the phone's own font for everything longer. Figures are of equal width
while a number rolls and proportional when it rests. Sizes follow the user's font scale
up to 200 % without cutting anything. Only the names in the navigation bar stop earlier,
at what the longest of them has room for. A unit stands after its number in a smaller
size with the same gap in every language.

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

What a finger pulls out goes back when it lets go, also when the pull can do nothing at that moment, as
while the watch is synced.

With *remove animations* a new state is simply there. Haptics: a light tick when a
selection passes a step, a firm one when something is done, none for errors.

## Screens

```mermaid
flowchart LR
    Welcome --> Find --> Compare --> Today
    Today <--> Activity
    Today <--> Watch
    Watch --> Settings
    Watch --> About["About this watch"]
    Watch --> Privacy
    Watch --> Licences
```

**The two and the sun.** Phone and watch are two pieces of glass in front of a rising
sun. The further the pairing is, the closer they are and the higher the sun; in the end
they are one drop with the whole sun in it. After a failure they stand apart again. It
happens under the sky of the [icon](#the-icon), and the sun has the light of its ring: warm on
the side of what was, cool on the side of what comes. The way to a watch is a door, and Janus
stands in it.

**Welcome and find.** One sentence, one button at the thumb. The permission is asked
for when the button is pressed, with the reason above it. Watches nearby rise as drops
of glass, the nearest largest and lowest, and the sun rises behind it. One tap pairs.

**Compare.** The system shows the six digits, in a dialog that covers the middle of the
screen. Behind it stands "Same number on both?", and below it, where it can still be read,
one line that says where to answer. After eight seconds without an answer the line says
where the dialog may be instead: Android can put it among the notifications.

**Today.** The hero is a ring with the steps in it and the goal below. A glass capsule at
the top says how the watch is: connected, battery. Below the ring what else the watch has:
distance, active energy. The main action is to sync. Pulling down does the same, once for
each pull: a drop leaves the capsule, and goes back in when the finger lets go. What went wrong
is told in the capsule for five seconds; what needs the user stays, as a card above the ring
with the way out.

**Activity.** A week as bars, the day chosen by touching or sliding over them, its hours
below. The switch between week and month is below the chart, where the thumb is. The
average and the best day in words. A day or an hour that has not come yet is empty; one
without steps has a dot.

**Watch.** The watch itself, drawn, with its name and battery. The main action is to find
it. Below are two groups, and their headings say whose the thing is that one changes:

| Group | Rows |
| --- | --- |
| Watch | Settings, About this watch |
| This app | Stay connected, Notifications, Language, Version, Privacy, Licences |

Last and apart, without a heading: unpair.

- The settings are always in their place. Without a connection the row cannot be opened,
  steps back like all that cannot be used now, and its second line says what is missing. Only
  a watch that has said it has no settings has no such row.
- The notifications and the language of the app belong to the system, and these rows lead to its
  pages. Android 12 has no language for a single app: there the row is absent.
- About this watch has what the watch says of itself. What is about the app is in the app's group:
  its version in the row, its privacy and its licences on a page each.

**Settings.** What this watch lets one change, in groups: the screen, time and language, you and
your watch. If the connection goes while the page is open, the last known values can still be
read. A question comes as a sheet of glass at the thumb, not as a dialog in the middle. A
number is set on a ruler that moves under the finger.

The switch *Set time automatically* stands above the 24-hour clock: first whose time it is, then
how it is written. Its second line names this phone as the one the time comes from. Whoever turns it off
sets the clock on the watch: the app has nothing for that, and says nothing about a time that is
not sent. A watch without the switch has no such row and gets the time as ever. The drawn watch
keeps the time of the phone: it is a picture of the watch, and nobody reads the clock from it.

**Licences.** What the app is made of, a row each: Janus and its typeface with a sentence in the
user's language, then the libraries with the names of their licences. A row leads to a page that
says who made it and has every licence in full, word for word and in English, the only form that
counts. The texts were broken into lines for a terminal. Here they are paragraphs of the body size, so
that they can be read at 200 % too. The way back leads to the list.

**Ringing.** While the watch looks for the phone, the whole screen is the button that stops it.

The navigation is one floating glass bar with three places at the lower edge, and beside
it a drop with the one action of the place. Where there is no action, the drop flows back
into the bar. On a page below a place, the bar draws together into the way back.

## The icon

<img src="../art/icon/icon.png" width="240" alt="A ring of glass, half warm and half cool, with the Milky Way running through it">

Janus has two faces, one for what was and one for what comes. The icon is that god as a thing
of glass: a band with a half turn in it, closed to a ring. It seems to have two sides, a warm
one and a cool one. Follow it with a finger and you come from one to the other without ever
crossing an edge: past and future are one side of the same time. The Milky Way runs through the
ring as the river of time runs through the door.

- Nothing stands in for a watch, a phone or a letter, and nothing is added for a season.
- The whole canvas of 108 dp is one opaque picture. The ring fills the middle 66 dp, which every
  mask shows; the sky goes on to the edge, so that no launcher finds an end when it moves the
  icon. Ring and sky are not two layers, because the stars run through the ring and its glass
  bends them.
- In one color it is drawn anew, not traced: the two loops of the ring. A themed icon also has
  the stars. The status bar has the ring alone, which is still clear at 16 pixels.
- When the app starts, Android shows the icon in a circle on the ground of the theme.

[`art/icon`](../art/icon/) has its source and says how it is made.
