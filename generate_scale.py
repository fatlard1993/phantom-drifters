#!/usr/bin/env python3
"""Generate the phantom scale's texture: one broad scale of the mother's back,
in the blues of vanilla's phantom, its rim the bone of her wings and a glint of
her eyes' green along the growing edge.

Drawn by hand below, a letter to a pixel. Deterministic: re-running produces
identical bytes. Usage: python3 generate_scale.py
"""

import os

from generate_icon import HERE, write_png

OUT = os.path.join(HERE, "src/main/resources/assets/phantom-drifters-justfatlard/textures/item/phantom_scale.png")

COLOURS = {
    ".": (0, 0, 0, 0),
    "k": (0x1F, 0x25, 0x3F, 255),
    "d": (0x29, 0x2F, 0x4A, 255),
    "m": (0x37, 0x43, 0x77, 255),
    "b": (0x43, 0x51, 0x8A, 255),
    "l": (0x50, 0x61, 0xA4, 255),
    "h": (0x7C, 0x8F, 0xD0, 255),
    "e": (0x36, 0xDC, 0x0B, 255),
    "g": (0x88, 0xFF, 0x00, 255),
}

SCALE = """
................
......kkkk......
....kkhllbkk....
...khhllllbmk...
..khhlllbbbbmk..
..khllbblbbmmk..
..khlbllbbmbmk..
..kllbbbbmmmdk..
..kblbbmbmbmdk..
...kbbmbmmmdk...
...kbmbmmbmdk...
....kbmmmmdk....
....kgmbmdek....
.....kgedek.....
......kekk......
................
""".split()


if __name__ == "__main__":
    write_png(OUT, [[COLOURS[letter] for letter in row] for row in SCALE])
