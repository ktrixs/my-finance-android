#!/usr/bin/env python3
"""Writes every picture of the app's logo from one set of numbers (see "The logo" in the README).

    python3 tools/draw_logo.py            # the pictures in app/src/main/res/drawable
    python3 tools/draw_logo.py --svg out  # the logo as SVG, with its white tile, without and in one colour, for a store or a print

The logo is an M of three zigzag bands in the colours of the flag of Rwanda, on white. It is drawn on a tile of 72 by 72, which
is what a phone shows of the 108 of an adaptive icon. AppLogo.kt draws the same in the app: AppLogoTest and AppStartTest compare.
"""
import sys
from pathlib import Path

DRAWABLES = Path(__file__).resolve().parent.parent / "app/src/main/res/drawable"
TILE = 72
ICON = 108

# The bands: how far they go to each side from peak to valley, how much higher the peaks are, how thick a band is, how far down
# the next one begins, and where the peaks of the first are. Their lowest corners are inside the circle that no phone cuts off.
MIDDLE, ASIDE, RISE, THICK, STEP, TOP = 36, 11.7, 13.2, 9.3, 11.7, 12.45

# As in the law on the flag, from the top of it down: Pantone 299 C, RAL 1023 and RAL 6029.
FLAG = ("#00A1DE", "#FAD201", "#20603D")
WHITE = "#FFFFFF"

# The sun that the logo stands in as the app opens: how far out it goes and its white face with the logo, in dp.
START = 288
SUN, FACE = 92, 78
YELLOW = "#FFD233"


def band(i, step=STEP, thick=THICK):
    """The corners of one of the three bands: along its upper edge, and back along the lower one."""
    top = TOP + i * step
    edge = [(MIDDLE + (corner - 2) * ASIDE, top + (RISE if corner % 2 == 0 else 0)) for corner in range(5)]
    return [*edge, *((x, y + thick) for x, y in reversed(edge))]


def number(value):
    return f"{value:.2f}".rstrip("0").rstrip(".")


class Place:
    """Where the tile goes: moved, and made larger."""

    def __init__(self, x=0.0, y=0.0, scale=1.0):
        self.x, self.y, self.scale = x, y, scale

    def shape(self, corners):
        return "M" + " L".join(f"{number(self.x + x * self.scale)},{number(self.y + y * self.scale)}" for x, y in corners) + " Z"


def circle(middle, r):
    top, foot = number(middle - r), number(middle + r)
    middle, r = number(middle), number(r)
    return f"M{middle},{top} A{r},{r} 0 0 1 {middle},{foot} A{r},{r} 0 0 1 {middle},{top} Z"


def logo(place):
    return [(place.shape(band(i)), color) for i, color in enumerate(FLAG)]


def one_colour(place, color, thick=THICK):
    return [(" ".join(place.shape(band(i, thick=thick)) for i in range(3)), color)]


def vector(name, comment, size, paths):
    large = size > 200
    lines = ['<?xml version="1.0" encoding="utf-8"?>', f"<!-- {comment} Written by tools/draw_logo.py. -->"]
    lines += ['<vector xmlns:android="http://schemas.android.com/apk/res/android"']
    if large:
        lines += ['    xmlns:tools="http://schemas.android.com/tools"']
    lines += [f'    android:width="{size}dp"', f'    android:height="{size}dp"']
    lines += [f'    android:viewportWidth="{size}"', f'    android:viewportHeight="{size}"' + ("" if large else ">")]
    if large:
        lines += ['    tools:ignore="VectorRaster">']
    for shape, color in paths:
        lines += ["    <path", f'        android:fillColor="{color}"', f'        android:pathData="{shape}" />']
    (DRAWABLES / f"{name}.xml").write_text("\n".join([*lines, "</vector>", ""]))


def drawables():
    icon = Place((ICON - TILE) / 2, (ICON - TILE) / 2)
    vector("ic_launcher_foreground", "The app's icon: an M of three zigzag bands, in the colours of the flag of Rwanda.", ICON, logo(icon))
    vector("ic_launcher_monochrome", "The same in one colour, for icons that take the phone's (Android 13 and later).", ICON, one_colour(icon, "#FF000000"))
    # That small the gaps between the bands need a little more.
    small = 20.4 / (4 * ASIDE)
    status = Place(12 - MIDDLE * small, 12 - (TOP + STEP + (RISE + THICK) / 2) * small, small)
    vector("ic_stat_app", "For notifications: the app's logo in one colour.", 24, one_colour(status, "#FFFFFFFF", thick=8.7))
    # Android 12 and later take 288dp for it, and show a circle of 192dp.
    middle, scale = START / 2, 2 * FACE / TILE
    vector(
        "start_logo",
        "What Android shows while the app starts: the logo in the sun. StartScreen draws the same where the app takes over.",
        START,
        [(circle(middle, SUN), YELLOW), (circle(middle, FACE), WHITE), *logo(Place(middle - MIDDLE * scale, middle - MIDDLE * scale, scale))],
    )


def svgs(folder):
    folder.mkdir(parents=True, exist_ok=True)

    def write(name, paths, ground=""):
        behind = f'<rect width="{TILE}" height="{TILE}" fill="{ground}"/>' if ground else ""
        shapes = "".join(f'<path d="{shape}" fill="{color}"/>' for shape, color in paths)
        (folder / f"{name}.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {TILE} {TILE}">{behind}{shapes}</svg>\n')

    write("icon", logo(Place()), WHITE)
    write("logo", logo(Place()))
    write("logo-one-colour", one_colour(Place(), "#0F1211"))


if __name__ == "__main__":
    if sys.argv[1:2] == ["--svg"]:
        svgs(Path(sys.argv[2]))
    else:
        drawables()
