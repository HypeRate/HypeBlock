"""Draws the HypeBlock textures (16x16, one per status) without any external libraries.

Run: python3 tools/make_textures.py  -> src/main/resources/assets/hypeblock/textures/block/
"""
import os
import struct
import zlib

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "hypeblock", "textures", "block")

FRAME_DARK = (38, 38, 44)
FRAME_LIGHT = (78, 78, 88)
FRAME_MID = (56, 56, 64)
PANEL = (18, 18, 22)
REDSTONE_OFF = (74, 18, 18)
REDSTONE_ON = (230, 40, 30)

HEART = [
    ".##.##.",
    "#++####",
    "#+#####",
    "#######",
    ".#####.",
    "..###..",
    "...#...",
]

# status -> (heart body, highlight, corner dots)
STATUSES = {
    "offline": ((70, 70, 78), (100, 100, 110), REDSTONE_OFF),
    "idle": ((140, 28, 44), (190, 70, 86), REDSTONE_OFF),
    "counting": ((230, 140, 30), (255, 200, 110), REDSTONE_OFF),
    "active": ((255, 52, 72), (255, 170, 180), REDSTONE_ON),
}


def draw(body, highlight, dots):
    px = [[PANEL for _ in range(16)] for _ in range(16)]
    for i in range(16):
        for (x, y) in ((i, 0), (0, i)):
            px[y][x] = FRAME_LIGHT
        for (x, y) in ((i, 15), (15, i)):
            px[y][x] = FRAME_DARK
    for i in range(1, 15):
        for (x, y) in ((i, 1), (1, i), (i, 14), (14, i)):
            px[y][x] = FRAME_MID
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[y][x] = dots
    ox, oy = 5, 5  # heart is 7x7 -> 5..11
    for row, line in enumerate(HEART):
        for col, c in enumerate(line):
            if c == "#":
                px[oy + row][ox + col] = body
            elif c == "+":
                px[oy + row][ox + col] = highlight
    return px


def write_png(path, px):
    size = len(px)
    raw = b"".join(b"\x00" + bytes(v for p in row for v in (*p, 255)) for row in px)

    def chunk(kind, data):
        c = kind + data
        return struct.pack(">I", len(data)) + c + struct.pack(">I", zlib.crc32(c) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for name, (body, highlight, dots) in STATUSES.items():
        write_png(os.path.join(OUT, f"hypeblock_{name}.png"), draw(body, highlight, dots))
        print("wrote", f"hypeblock_{name}.png")
    # Mod icon: the active block at 8x, nearest neighbour
    active = draw(*STATUSES["active"])
    icon = [[active[y // 8][x // 8] for x in range(128)] for y in range(128)]
    write_png(os.path.join(OUT, "..", "..", "icon.png"), icon)
    print("wrote icon.png")
