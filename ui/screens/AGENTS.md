# Developing ui:screens

The screens, the way between them, and every text of the app. It sees `core:model` and
`ui:glass`, never the protocol, Bluetooth or the database. The app calls one function,
`JanusApp`, and implements one interface, `BluetoothAccess`.

| File | Owns |
| --- | --- |
| `JanusApp.kt` | The window: what lies behind, the pages, what floats, sheets, the phone that rings. Hands each page its view |
| `Route.kt` | Every screen by name, what lies below what, and how one gives way to another |
| `Page.kt` | The column that all pages with a watch have, and the room for what floats |
| `JanusModel.kt`, `PairingModel.kt`, `ActivityModel.kt`, `WatchModel.kt` | State: the way to a watch, the days, the wishes that are open |
| `Condition.kt`, `Problems.kt`, `Notice.kt` | How the watch is, in one value, in words, and with its way out |
| `Formats.kt` | Numbers, dates and units in the user's language |
| `TodayScreen.kt`, `ActivityScreen.kt`, `WatchScreen.kt` | The three places |
| `SettingsScreen.kt`, `AboutScreen.kt` | The pages behind the watch: its settings, about it, privacy, licences |
| `PairingScreens.kt`, `PairFigure.kt` | The pages before there is a watch, on their `Stage` |
| `Licences.kt` | What the app is made of and the texts of the licences, from `src/main/assets/licences` |
| `RingScreen.kt` | The phone that is looked for |
| `WatchFigure.kt` | The watch as a drawing, with the user's own day on it |
| `BluetoothAccess.kt` | What only an activity can ask the system for |

All of it is one package with one set of rules. A screen is one or two files, and none has rules that the others
do not, but for those of the pages before a watch, below.

- `JanusModel` is the one view model. `PairingModel`, `WatchModel` and `ActivityModel` hold
  the state, plain classes in its scope. The `…View` types are what a screen shows, made by functions without side
  effects. A screen gets a view and callbacks, nothing else.
- `Condition` is the one place that turns radio, link and sync into what the user is
  told, and `Problem.words` the one that gives a problem its words and its way out.
- The display of the pages keeps an open page as it was first made. What changes meanwhile,
  such as the time, comes to a page as state: a plain value from outside stands still.
- `Formats` writes every number, date and unit. Do not put a unit or a number format into
  a text.
- `src/play` is a played watch for the tests and for the gallery in `src/androidTest`. Its
  data is made up. Never put data of a real person or watch there.

## Rules

- Each screen has one thing that is largest, and what is touched is in the lower half.
- A value the watch does not have is not there. An old one says how old it is. Until the watch has
  confirmed a change, a switch and a slider do not take the new value, and a row that shows it says that
  it waits.
- A state the user can do something about offers it, one tap away.
- On the watch's page each row is in the group of what it changes: the watch, or this app. What
  needs the watch stays in its place without it, cannot be used and says why. What this watch or
  this Android never has is absent.
- Each sentence on the privacy page is a promise. What the app keeps, and the libraries of a release
  on the licences page, change together with their texts.
- Texts are in `values` and `values-zh`, short, and as a person would say them. A new one
  is written in both languages, not translated word by word.
- What floats and fades does so in a `shadowLayer`, as the capsule and the bar in `JanusApp`. `fadeIn` is for pages,
  which fill the window.
- What takes something away asks first and says what is lost, in one sentence.
- On the pages before there is a watch the main button is `BEGIN`, and each word that is not on glass
  has `Modifier.inSky()`. `BeginTest` finds one without it.
- The launcher icon in `res/mipmap-*`, its version in one color and `janus_mark` come from
  [`art/icon`](../../art/icon/). Change them there.

## Verify

`./gradlew :ui:screens:check` runs the tests, compares the pictures and runs lint. A new
screen gets a picture in light, dark, Chinese, 200 % text and on a small phone: [adding a
screen](../../docs/guides/adding-a-screen.md). `ReadmeShots` makes the pictures of the
[README](../../README.md) in `docs/images`: made-up data, and only what a watch of today measures. See
[testing](../../docs/testing.md) for how to record them and how to start the gallery.
