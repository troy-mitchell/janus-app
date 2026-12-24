#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""The icon in one color: the rim of the ring as one line, which goes round twice and ends where it began.

Writes the two vector drawables of ui:screens. The line is that of the ring in ring.frag, seen from the
same place, so that both icons lie on each other. Needs Python alone.
"""
import math
from pathlib import Path

DRAWABLES = Path(__file__).resolve().parents[2] / "ui/screens/src/main/res/drawable"

# The ring: the radius of its middle line, how far its rim is from that line, how it is tilted. The rim
# lies a little inside the edge of the glass, so that the line covers the edge
RADIUS, RIM = 0.56, 0.285
TILT, TURN, SIZE, SHIFT = 0.80, 0.5, 1.07, (-0.02, 0.02)

# In dp of the 108 dp canvas
WIDTH = 4.2  # of the line
GAP = 4.6  # to each side of the place where the line passes behind itself
STARS = [
    (22.5, 42.5, 1.0), (27.5, 46.2, 1.5),
    (47.0, 53.4, 1.2), (53.0, 54.6, 1.9), (59.5, 55.6, 1.3),
    (80.5, 64.0, 1.6), (86.5, 70.5, 1.1),
]

ROUND = 4 * math.pi  # the rim comes back to where it began after two turns
CURVES = 18  # as few as keep the line in its place, for a short path


def rotate(x, y, angle):
    c, s = math.cos(angle), math.sin(angle)
    return x * c - y * s, x * s + y * c


def rim(t):
    """The rim after t radians: x and y on the canvas, and how near it is."""
    a = t - math.pi
    out, up = rotate(0, RIM, -(a / 2 + 0.35))
    x, y, z = (RADIUS + out) * math.cos(a), up, (RADIUS + out) * math.sin(a)
    y, z = rotate(y, z, TILT)
    x, y = rotate(x, y, TURN)
    x, y, z = (x + SHIFT[0]) * SIZE, (y + SHIFT[1]) * SIZE, z * SIZE
    far = 0.996 - 0.022 * z
    return 54 + 36 * x / far, 54 - 36 * y / far, z


def crossing():
    """The one place where the rim passes behind itself, as t."""
    n = 1440
    points = [rim(ROUND * i / n) for i in range(n)]
    for i in range(n):
        for j in range(i + 2, n):
            (ax, ay, az), (bx, by, _) = points[i], points[(i + 1) % n]
            (cx, cy, cz), (dx, dy, _) = points[j], points[(j + 1) % n]
            rx, ry, sx, sy = bx - ax, by - ay, dx - cx, dy - cy
            area = rx * sy - ry * sx
            if abs(area) < 1e-12:
                continue
            u = ((cx - ax) * sy - (cy - ay) * sx) / area
            v = ((cx - ax) * ry - (cy - ay) * rx) / area
            if 0 <= u < 1 and 0 <= v < 1 and (i, j) != (0, n - 1):
                return ROUND * ((i + u) if az < cz else (j + v)) / n
    raise SystemExit("the rim does not cross itself")


def path(left, top):
    """The line as cubic curves, from one end at the gap to the other. [left] and [top] are its origin."""
    behind = crossing()
    x0, y0, _ = rim(behind)

    def end(step):
        t = behind
        while math.dist(rim(t)[:2], (x0, y0)) < GAP:
            t += step
        return t

    start, stop = end(1e-3), end(-1e-3) + ROUND
    step = (stop - start) / CURVES

    def point(t):
        x, y, _ = rim(t)
        return x - left, y - top

    def slope(t):
        (ax, ay), (bx, by) = point(t - 1e-4), point(t + 1e-4)
        return (bx - ax) / 2e-4, (by - ay) / 2e-4

    now = tuple(round(c, 2) for c in point(start))
    text, worst = f"M{now[0]:g},{now[1]:g}c", 0
    for i in range(CURVES):
        a, b = start + i * step, start + (i + 1) * step
        (ax, ay), (bx, by), (ux, uy), (vx, vy) = point(a), point(b), slope(a), slope(b)
        bend = [(ax + ux * step / 3, ay + uy * step / 3), (bx - vx * step / 3, by - vy * step / 3), (bx, by)]
        bend = [(round(x - now[0], 2) + 0.0, round(y - now[1], 2) + 0.0) for x, y in bend]
        text += " ".join(f"{x:g},{y:g}" for x, y in bend) + ("" if i == CURVES - 1 else " ")
        # How far the curve is from the rim, in the middle of the piece
        drawn = [now[k] + sum(w * c[k] for w, c in zip((0.375, 0.375, 0.125), bend)) for k in (0, 1)]
        worst = max(worst, math.dist(drawn, point((a + b) / 2)))
        now = tuple(round(now[k] + bend[2][k], 2) for k in (0, 1))
    print(f"{len(text)} letters, at most {worst:.2f} dp off")
    return text


def drawable(name, why, size, canvas, left=0, top=0, stars=()):
    dots = "".join(f"M{x - r:g},{y:g}a{r:g},{r:g} 0 1,0 {2 * r:g},0a{r:g},{r:g} 0 1,0 {-2 * r:g},0z" for x, y, r in stars)
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- SPDX-License-Identifier: GPL-3.0-only -->",
        f"<!-- {why} Made by art/icon/mark.py -->",
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        f'    android:width="{size}dp" android:height="{size}dp"'
        f' android:viewportWidth="{canvas}" android:viewportHeight="{canvas}">',
        f'    <path android:strokeColor="#FFFFFF" android:strokeWidth="{WIDTH}" android:strokeLineJoin="round"',
        f'        android:pathData="{path(left, top)}" />',
    ]
    if dots:
        lines.append(f'    <path android:fillColor="#FFFFFF" android:pathData="{dots}" />')
    (DRAWABLES / f"{name}.xml").write_text("\n".join(lines + ["</vector>", ""]))


drawable("ic_launcher_monochrome", "The icon in the colors of the wallpaper.", 108, 108, stars=STARS)
# The line is 55 dp wide on the canvas. Here it gets the 20 of 24 dp that a small icon may fill
drawable("janus_mark", "The icon for notifications and the status bar.", 24, 66, left=17.1, top=21.2)
