# The icon

A Moebius ring of thick glass that is lit from inside: warm on one side, for the day and what
was, cool on the other, for the night and what comes. The Milky Way runs through it, a river of
time in fine points. [Design](../../docs/design.md#the-icon) says what may be done with it.

| File | Is |
| --- | --- |
| `icon.png` | The icon: the whole canvas of 108 dp, 10 pixels to a dp. A launcher shows the middle 72 dp or less |
| `ring.frag`, `stars.js`, `page.html` | What it is drawn with: a small path tracer for the glass, and the places of the stars, always the same ones |
| `render.py` | Draws `icon.png` with these, in a browser |
| `sizes.sh` | Makes the launcher icon in each density from `icon.png`, with ImageMagick |
| `mark.py` | Makes the icon in one color, as two vector drawables: with stars for themed icons, without for notifications |

After a change:

```sh
art/icon/render.py      # a browser built on Chromium, in the PATH or named by $BROWSER
art/icon/sizes.sh
art/icon/mark.py
```

Another graphics chip rounds differently, so a new `icon.png` is not the same file, but the same
picture. Then look at `IconShots` in `ui:screens`, and at the icon on a device.

All of it is part of Janus and under its [license](../../LICENSE), GPL-3.0-only.
