#!/usr/bin/env python3
"""Cuts the app's typeface out of Google Sans Flex (see "The typeface" in the README).

    pip install fonttools brotli
    npm pack @fontsource-variable/google-sans-flex@6.0.1 && tar xf fontsource-variable-*.tgz
    python3 tools/cut_typeface.py package/files

Google Sans Flex is one font that can be drawn at any weight, width and size, over a megabyte with all its letters. The
app needs nine still cuts of it, each with only the letters it is used for.
"""
import sys
import tempfile
from pathlib import Path

from fontTools import merge, subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

FONTS = Path(__file__).resolve().parent.parent / "app/src/main/res/font"

# The package splits the letters over files; these hold what the app writes: English, French, Kinyarwanda and signs.
FILES = ("latin", "latin-ext", "math")
ASCII = range(0x20, 0x7F)
SIGNS = [ord(sign) for sign in "≈≠≤≥"]
WORDS = [*ASCII, *range(0xA0, 0x180), *(ord(sign) for sign in "‐‑–—‘’‚“”„†•…‰‹›€™−"), *SIGNS]
FIGURES = [*ASCII, *(ord(sign) for sign in "\u00a0£·×–—’•…€−"), *SIGNS]

# The name of a cut: its weight, its width, the size it is drawn for, and its letters.
CUTS = {
    "Regular": (400, 100, 16, WORDS),
    "Medium": (500, 100, 16, WORDS),
    "SemiBold": (600, 100, 16, WORDS),
    "Bold": (700, 100, 20, WORDS),
    "Title": (750, 92, 34, WORDS),
    "Figures": (750, 82, 60, FIGURES),
    "Figures SemiBold": (600, 82, 24, FIGURES),
    "Amounts": (650, 88, 18, FIGURES),
    # The app's name as it opens, as heavy as the typeface gets: only its own letters.
    "Name": (1000, 92, 60, sorted(map(ord, set("My Finance")))),
}

# Digits of equal width, and what sets letters and accents right next to each other.
FEATURES = ["tnum", "kern", "mark", "mkmk", "ccmp", "locl", "calt", "case"]


def cut(source, name):
    weight, width, size, letters = CUTS[name]
    left = list(letters)
    with tempfile.TemporaryDirectory() as folder:
        parts = []
        for file in FILES:
            font = TTFont(source / f"google-sans-flex-{file}-full-normal.woff2")
            here = [letter for letter in left if letter in font.getBestCmap()]
            if not here:
                continue
            left = [letter for letter in left if letter not in here]
            options = subset.Options(layout_features=FEATURES, hinting=False, notdef_outline=True, name_IDs=["*"])
            subsetter = subset.Subsetter(options)
            subsetter.populate(unicodes=here)
            subsetter.subset(font)
            still = {"wght": weight, "wdth": width, "opsz": size, "ROND": 0, "slnt": 0}
            font = instancer.instantiateVariableFont(font, still, inplace=True)
            font.flavor = None
            font.save(Path(folder) / f"{file}.ttf")
            parts.append(str(Path(folder) / f"{file}.ttf"))
        font = merge.Merger().merge(parts)
    rename(font, name)
    font["OS/2"].usWeightClass = weight
    for table in ("STAT", "avar", "fvar", "gvar", "HVAR", "MVAR"):
        if table in font:
            del font[table]
    path = FONTS / f"sans_{name.lower().replace(' ', '_')}.ttf"
    font.save(path)
    print(f"{path.name}: {path.stat().st_size:,} bytes, {len(font.getBestCmap())} letters")
    if left:
        print("  not in Google Sans Flex: " + " ".join(chr(letter) for letter in left))


def rename(font, name):
    """Each cut is a font of its own, with its own name."""
    names = {
        1: f"Google Sans Flex {name}",
        2: "Regular",
        4: f"Google Sans Flex {name}",
        6: "GoogleSansFlex-" + name.replace(" ", ""),
        16: "Google Sans Flex",
        17: name,
    }
    table = font["name"]
    table.names = [record for record in table.names if record.nameID != 25]
    for record in table.names:
        if record.nameID in names:
            record.string = names[record.nameID]


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    for each in CUTS:
        cut(Path(sys.argv[1]), each)
