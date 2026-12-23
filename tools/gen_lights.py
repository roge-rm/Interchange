#!/usr/bin/env python3
"""Packs what shines at night, from tools/blender/render_scenery.py's --lights renders, into one grey sheet.

Writes files/lights.webp, at half the size of static_0, and files/lights.bin: shorts, little-endian, the number of
static cells and how many follow, then for each cell, its number, x, y, width and height on the sheet, where that lies
from the anchor (x, y), and 1 if it's always all lit. Run it after gen_tiles.py when buildings change:

    blender -b --python tools/blender/render_scenery.py -- build/renders/lights --lights
    python3 tools/gen_lights.py
"""

import struct

from PIL import Image

import gen_tiles as tiles

LIGHTS = tiles.RENDERS / "lights"
# As lights.py's ALWAYS.
ALWAYS = ("station_", "road_stop_", "guide_station_", "tube_station_")
# Boxes start and end on this grid with as much clear between them, so three halvings don't run them together.
GRID = 8
# Greys under this are noise.
FAINT = 16


def static_keys():
    """The static sheet's keys in the order of its cells."""
    return [key for sheet, key, _, _ in tiles.JOBS if sheet == "static"]


def main():
    base = tiles.base
    f = base.SS * 2
    cells, images = [], []
    keys = static_keys()
    for cell, key in enumerate(keys):
        up = tiles.UP.get(key)
        path = LIGHTS / up.replace(".png", "_lights.png") if up else None
        if path is None or not path.exists():
            continue
        grey = Image.open(path).convert("L")
        grey = grey.resize((grey.width // f, grey.height // f), Image.BOX).point(lambda v: v if v >= FAINT else 0)
        box = grey.getbbox()
        if box is None:
            continue
        cells.append((cell, box, up.startswith(ALWAYS)))
        images.append(grey.crop(box))
    sizes = [tuple(-(-(v + GRID) // GRID) * GRID for v in im.size) for im in images]
    best = min(((w,) + tiles.pack(sizes, w, GRID) for w in (512, 1024, 2048)), key=lambda b: (b[2] > 2048, b[0] * b[2]))
    width, pos, height = best
    sheet = Image.new("L", (width, height))
    out = [len(keys), len(cells)]
    for (cell, box, always), im, at in zip(cells, images, pos):
        sheet.paste(im, at)
        out += [cell, at[0], at[1], im.width, im.height, box[0] - base.HW // 2, box[1] - base.TOP // 2, int(always)]
    sheet.save(tiles.OUT_PNG / "lights.webp", lossless=True, quality=100, method=6)
    (tiles.OUT_PNG / "lights.bin").write_bytes(struct.pack(f"<{len(out)}h", *out))
    print(f"{len(cells)} of {len(keys)} cells, {width}x{height}, {(tiles.OUT_PNG / 'lights.webp').stat().st_size} bytes")


if __name__ == "__main__":
    main()
