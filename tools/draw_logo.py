#!/usr/bin/env python3
"""Writes every picture of the app's logo from one set of numbers (see "The logo" in the README).

    python3 tools/draw_logo.py            # the pictures in app/src/main/res/drawable
    python3 tools/draw_logo.py --svg out  # the logo as SVG by day, at night and in one colour, for a store or a print

The logo is a note folded into an M, with the sun coming up behind it. It is drawn on a tile of 72 by 72, which is what a
phone shows of the 108 of an adaptive icon. AppLogo.kt draws the same in the app: AppStartTest compares the two.
"""
import math
import sys
from pathlib import Path

DRAWABLES = Path(__file__).resolve().parent.parent / "app/src/main/res/drawable"
TILE = 72
ICON = 108

# The note: how far it goes to each side, its peaks, where its folds and its ends are, how high the paper is, and its foot.
MIDDLE, HALF = 36, 25
PEAK, FOLD, PAPER, FOOT = 21, 40, 21, 56.5
SEAM = 0.4
SUN = (36, 27.5, 12.6)

# The day and the night: the sky, its rays, the side of the note in the light and the one in the shade.
DAY = dict(sky="#4FA6F8", ray="#63B1FB", light="#FFFFFF", shade="#15305C")
NIGHT = dict(sky="#0D1F3E", ray="#132A50", light="#FFFFFF", shade="#74A5E0")
YELLOW = "#FFD233"
RAYS, TURNED = 12, 0.15


def sides():
    """The four sides of the note between its folds, from left to right, each by its corners."""
    fold = HALF / 2
    for i in range(4):
        end = MIDDLE + (i - 2 + i % 2) * fold
        peak = end + (fold if i % 2 == 0 else -fold)
        cut = peak + (end - peak) * (FOOT - PEAK - PAPER) / (FOLD - PEAK)
        yield [(end, FOLD), (peak, PEAK), (peak, PEAK + PAPER), (cut, FOOT), (end, FOOT)]


def sun_apart(gap):
    """What is left of the sun in one colour, where only a gap can tell it from the note: over the V, that far from it."""
    x, y, r = SUN
    steep = (FOLD - PEAK) / (HALF / 2)
    tip = FOLD - gap * math.hypot(1, steep)
    # Where the sides of the V, moved up by the gap, leave the circle.
    a, b, c = 1 + steep**2, -2 * steep * (tip - y), (tip - y) ** 2 - r**2
    aside = (-b + math.sqrt(b * b - 4 * a * c)) / (2 * a)
    return aside, tip - steep * aside, tip


def number(value):
    return f"{value:.2f}".rstrip("0").rstrip(".")


class Place:
    """Where the tile goes: moved, and made larger."""

    def __init__(self, x=0.0, y=0.0, scale=1.0):
        self.x, self.y, self.scale = x, y, scale

    def at(self, x, y):
        return f"{number(self.x + x * self.scale)},{number(self.y + y * self.scale)}"

    def shape(self, corners):
        return "M" + " L".join(self.at(*corner) for corner in corners) + " Z"

    def circle(self, x, y, r):
        far = number(r * self.scale)
        return f"M{self.at(x, y - r)} A{far},{far} 0 0 1 {self.at(x, y + r)} A{far},{far} 0 0 1 {self.at(x, y - r)} Z"

    def sun_apart(self, gap):
        aside, edge, tip = sun_apart(gap)
        far = number(SUN[2] * self.scale)
        return f"M{self.at(MIDDLE - aside, edge)} A{far},{far} 0 0 1 {self.at(MIDDLE + aside, edge)} L{self.at(MIDDLE, tip)} Z"


def rays(place):
    """The rays that the sun sends across the sky, as far as past the corners of an icon."""
    x, y, _ = SUN
    for i in range(RAYS):
        turns = [2 * math.pi * (i + TURNED + part) / RAYS for part in (0, 0.5)]
        yield place.shape([(x, y), *((x + 100 * math.cos(turn), y + 100 * math.sin(turn)) for turn in turns)])


def seams():
    """What lies under the three folds: the edges of two sides are soft, and the sun or the sky would shine through between them."""
    for i, (top, bottom) in enumerate([(PEAK + 2 * SEAM, PEAK + PAPER), (FOLD, FOOT), (PEAK + 2 * SEAM, PEAK + PAPER)]):
        x = MIDDLE + (i - 1) * HALF / 2
        yield [(x - SEAM, top), (x + SEAM, top), (x + SEAM, bottom), (x - SEAM, bottom)]


def logo(place, light, shade):
    yield place.circle(*SUN), YELLOW, 1
    yield " ".join(place.shape(seam) for seam in seams()), light, 1
    for i, side in enumerate(sides()):
        yield place.shape(side), light if i % 2 == 0 else shade, 1


def one_colour(place, color, gap, shaded):
    """In one colour the sides in the shade are fainter."""
    yield place.sun_apart(gap), color, 1
    for i, side in enumerate(sides()):
        yield place.shape(side), color, 1 if i % 2 == 0 else shaded


def vector(name, comment, size, across, paths, background=""):
    lines = ['<?xml version="1.0" encoding="utf-8"?>', f"<!-- {comment} Written by tools/draw_logo.py. -->"]
    lines += ['<vector xmlns:android="http://schemas.android.com/apk/res/android"']
    large = size > 200
    if large:
        lines += ['    xmlns:tools="http://schemas.android.com/tools"']
    lines += [f'    android:width="{size}dp"', f'    android:height="{size}dp"']
    lines += [f'    android:viewportWidth="{across}"', f'    android:viewportHeight="{across}"' + ("" if large else ">")]
    if large:
        lines += ['    tools:ignore="VectorRaster">']
    if background:
        paths = [(f"M0,0 H{across} V{across} H0 Z", background, 1), *paths]
    for shape, color, alpha in paths:
        lines += ["    <path"]
        if alpha != 1:
            lines += [f'        android:fillAlpha="{alpha}"']
        lines += [f'        android:fillColor="{color}"', f'        android:pathData="{shape}" />']
    (DRAWABLES / f"{name}.xml").write_text("\n".join([*lines, "</vector>", ""]))


def drawables():
    icon = Place((ICON - TILE) / 2, (ICON - TILE) / 2)
    sky = [(ray, DAY["ray"], 1) for ray in rays(icon)]
    vector("ic_launcher_background", "The sky of the app's icon, with the rays of the sun in it.", ICON, ICON, sky, DAY["sky"])
    vector("ic_launcher_foreground", "The app's icon: a note folded into an M, and the sun coming up behind it.", ICON, ICON, logo(icon, DAY["light"], DAY["shade"]))
    vector("ic_launcher_monochrome", "The same in one colour, for icons that take the phone's (Android 13 and later).", ICON, ICON, one_colour(icon, "#FF000000", 2.2, 0.5))
    small = 22 / (2 * HALF)
    top = SUN[1] - SUN[2]
    status = Place(12 - MIDDLE * small, 12 - (top + FOOT) / 2 * small, small)
    vector("ic_stat_app", "For notifications: the app's logo in one colour.", 24, 24, one_colour(status, "#FFFFFFFF", 2.8, 0.55))
    # Android 12 and later take 288dp for it, and show a circle of 192dp: the ends of the note just fit in that.
    start = Place(144 - MIDDLE * START, 144 - MIDDLE * START, START)
    vector(
        "start_logo",
        "What Android shows while the app starts. StartScreen draws the same where the app takes over.",
        288,
        288,
        logo(start, "@color/logo_light", "@color/logo_shade"),
    )


# How many dp each of the 72 is on Android's start screen: START_UNIT in LandScape.kt.
START = 2.9


def svgs(folder):
    folder.mkdir(parents=True, exist_ok=True)
    plain = Place()

    def write(name, paths, sky=None):
        behind = f'<rect width="{TILE}" height="{TILE}" fill="{sky["sky"]}"/>' + "".join(f'<path d="{ray}" fill="{sky["ray"]}"/>' for ray in rays(plain)) if sky else ""
        shapes = "".join(f'<path d="{shape}" fill="{color}"' + (f' fill-opacity="{alpha}"' if alpha != 1 else "") + "/>" for shape, color, alpha in paths)
        (folder / f"{name}.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {TILE} {TILE}">{behind}{shapes}</svg>\n')

    write("icon-day", logo(plain, DAY["light"], DAY["shade"]), DAY)
    write("icon-night", logo(plain, NIGHT["light"], NIGHT["shade"]), NIGHT)
    write("logo-day", logo(plain, DAY["light"], DAY["shade"]))
    write("logo-night", logo(plain, NIGHT["light"], NIGHT["shade"]))
    write("logo-one-colour", one_colour(plain, "#0F1211", 2.2, 0.5))


if __name__ == "__main__":
    if sys.argv[1:2] == ["--svg"]:
        svgs(Path(sys.argv[2]))
    else:
        drawables()
