#!/usr/bin/env python3
"""Generate Phantom Drifters' mod menu icon: the mother seen from above and in
front, flying down out of the frame, eyes lit, with four of her young about her
in the dark of the End.

Each phantom is laid out from the vanilla model, one pixel to a model unit: the
top face of every cube cut from the entity's texture by box UV, and under the
head its front face, with the eyes from the texture vanilla lights them with.
The mother is drawn at three pixels to the unit and her young at one.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite. Deterministic:
re-running produces identical bytes. Source pixels are read straight out of the
vanilla Minecraft jar and scaled nearest neighbour, never smoothed.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/phantom-drifters-justfatlard/icon.png")

CLEAR = (0, 0, 0, 0)
_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


SIZE = 128
VOID = ((22, 14, 32), (30, 20, 44))
RIM = (9, 6, 14, 255)

# (texture u, v), (width, height, depth), left and front edge, mirrored: vanilla's PhantomModel.
CUBES = (
    ((16, 24), (13, 1, 9), (8, -8), False),
    ((16, 24), (13, 1, 9), (-22, -8), True),
    ((23, 12), (6, 2, 9), (2, -8), False),
    ((23, 12), (6, 2, 9), (-9, -8), True),
    ((4, 29), (1, 1, 6), (-1, 7), False),
    ((3, 20), (3, 2, 6), (-2, 1), False),
    ((0, 8), (5, 3, 9), (-3, -8), False),
    ((0, 0), (7, 3, 5), (-4, -12), False),
)
WIDE, LONG = 43, 28


def phantom():
    """One phantom, a pixel to a unit, its head at the bottom."""
    skin = vanilla("entity/phantom/phantom.png")
    eyes = vanilla("entity/phantom/phantom_eyes.png")
    grid = [[CLEAR] * WIDE for _ in range(LONG)]
    for (u, v), (w, h, d), (left, front), mirrored in CUBES:
        for z in range(d):
            for x in range(w):
                px = skin[v + z][u + d + (w - 1 - x if mirrored else x)]
                if px[3]:
                    grid[24 - (front + z + 12)][left + x + 22] = px
    for y in range(3):
        for x in range(7):
            lit = eyes[5 + y][5 + x]
            grid[25 + y][18 + x] = lit[:3] + (255,) if lit[3] else skin[5 + y][5 + x]
    return grid


def draw(canvas, sprite, left, top, scale, rim):
    cells = {(x, y): px for y, row in enumerate(sprite) for x, px in enumerate(row) if px[3]}
    solid = {(left + x * scale + i, top + y * scale + j): px
             for (x, y), px in cells.items() for i in range(scale) for j in range(scale)}
    for x, y in solid:
        for i in range(-rim, rim + 1):
            for j in range(-rim, rim + 1):
                if 0 <= x + i < SIZE and 0 <= y + j < SIZE and (x + i, y + j) not in solid:
                    canvas[y + j][x + i] = RIM
    for (x, y), px in solid.items():
        if 0 <= x < SIZE and 0 <= y < SIZE:
            canvas[y][x] = px


def main():
    canvas = [[VOID[(x // 8 * 7 + y // 8 * 13) % 5 == 0] + (255,) for x in range(SIZE)] for y in range(SIZE)]
    one = phantom()
    for left, top in ((4, 5), (81, 12), (-6, 97), (88, 94)):
        draw(canvas, one, left, top, 1, 1)
    draw(canvas, one, 0, 24, 3, 2)
    write_png(OUT, canvas)


if __name__ == "__main__":
    main()
