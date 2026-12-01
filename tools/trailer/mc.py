"""Minecraft-style UI pieces for the trailer: bitmap font, tooltips, toasts, textures.

All Minecraft textures are read straight from the 26.3 client jar in the loom cache, the HypeBlock
textures from the mod resources. Everything is drawn at 1x and scaled up with nearest neighbour,
so it looks exactly like the game GUI.
"""
import glob
import io
import os
import zipfile

import numpy as np
from PIL import Image

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
_jar = None


def jar():
    global _jar
    if _jar is None:
        hits = glob.glob(os.path.join(ROOT, ".gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-clientOnly-*/*/*.jar"))
        hits = [h for h in hits if "sources" not in h]
        if not hits:
            raise SystemExit("Minecraft client jar not found: run ./gradlew build once")
        _jar = zipfile.ZipFile(hits[0])
    return _jar


def mc_texture(path):
    """assets/minecraft/textures/<path>.png as RGBA image."""
    return Image.open(io.BytesIO(jar().read(f"assets/minecraft/textures/{path}.png"))).convert("RGBA")


def hb_texture(name):
    return Image.open(os.path.join(ROOT, "src/main/resources/assets/hypeblock/textures/block", name + ".png")).convert("RGBA")


def rgb(hex_color):
    return ((hex_color >> 16) & 255, (hex_color >> 8) & 255, hex_color & 255)


class Font:
    """The Minecraft bitmap font (ascii.png), optionally the enchanting table glyphs (ascii_sga.png)."""

    def __init__(self, sheet="font/ascii"):
        img = mc_texture(sheet)
        self.cell = img.width // 16
        self.glyphs = {}
        self.widths = {}
        a = np.array(img)[:, :, 3]
        for code in range(32, 127):
            cx, cy = (code % 16) * self.cell, (code // 16) * self.cell
            g = img.crop((cx, cy, cx + self.cell, cy + self.cell))
            cols = np.where(a[cy:cy + self.cell, cx:cx + self.cell].max(axis=0) > 0)[0]
            w = 3 if code == 32 else (int(cols.max()) + 1 if len(cols) else 0)
            self.glyphs[chr(code)] = g
            self.widths[chr(code)] = w
        self.yoff = {}
        if sheet == "font/ascii":
            self._extra("font/accented", ascent=10)

    def _extra(self, sheet, ascent):
        """Glyphs from another bitmap provider of the default font (umlauts etc.), as in default.json."""
        import json
        providers = json.loads(jar().read("assets/minecraft/font/include/default.json"))["providers"]
        prov = next(p for p in providers if p.get("file", "").endswith(sheet.split("/")[-1] + ".png"))
        img = mc_texture(sheet)
        rows = prov["chars"]
        cw, ch = img.width // len(rows[0]), img.height // len(rows)
        a = np.array(img)[:, :, 3]
        for r, line in enumerate(rows):
            for c, char in enumerate(line):
                if char == "\x00" or char in self.glyphs:
                    continue
                g = img.crop((c * cw, r * ch, c * cw + cw, r * ch + ch))
                cols = np.where(a[r * ch:r * ch + ch, c * cw:c * cw + cw].max(axis=0) > 0)[0]
                self.glyphs[char] = g
                self.widths[char] = int(cols.max()) + 1 if len(cols) else 0
                self.yoff[char] = 7 - ascent

    def width(self, text, bold=False):
        return sum(self.widths.get(c, 5) + 1 + (1 if bold else 0) for c in text) - 1

    def draw(self, img, x, y, text, color=0xFFFFFF, shadow=True, bold=False, alpha=255, alt=None, alt_mask=None):
        """Draws at 1x onto img. alt: second Font for characters where alt_mask[i] is True (scramble)."""
        def put(px, py, ch, col, font):
            g = font.glyphs.get(ch) or font.glyphs["?"]
            tint = Image.new("RGBA", g.size, col + (alpha,))
            mask = g.getchannel("A").point(lambda v: v * alpha // 255)
            py += font.yoff.get(ch, 0)
            img.paste(tint, (px, py), mask)
            if bold:
                img.paste(tint, (px + 1, py), mask)

        cx = x
        for i, ch in enumerate(text):
            font = alt if (alt is not None and alt_mask is not None and alt_mask[i] and ch != " ") else self
            c = rgb(color)
            if shadow:
                put(cx + 1, y + 1, ch, tuple(v // 4 for v in c), font)
            put(cx, y, ch, c, font)
            cx += self.widths.get(ch, 5) + 1 + (1 if bold else 0)
        return cx


_font = None
_sga = None


def font():
    global _font
    if _font is None:
        _font = Font()
    return _font


def sga():
    global _sga
    if _sga is None:
        _sga = Font("font/ascii_sga")
    return _sga


def upscale(img, s):
    return img.resize((img.width * s, img.height * s), Image.NEAREST)


def text_image(text, scale, color=0xFFFFFF, bold=False, shadow=True, reveal=1.0, seed=0):
    """Text as RGBA at the given scale. reveal < 1 shows the remaining letters as enchanting glyphs."""
    f = font()
    w = f.width(text, bold) + 2
    top = 3 if any(c in f.yoff for c in text) else 0
    img = Image.new("RGBA", (w, 10 + top), (0, 0, 0, 0))
    mask = None
    if reveal < 1.0:
        rng = np.random.default_rng(seed)
        order = rng.permutation(len(text))
        shown = int(round(reveal * len(text)))
        mask = [True] * len(text)
        for i in order[:shown]:
            mask[i] = False
    f.draw(img, 0, top, text, color, shadow=shadow, bold=bold, alt=sga() if mask else None, alt_mask=mask)
    return upscale(img, scale)


def tooltip(lines, scale):
    """An item tooltip: lines = [(text, color)], first line is the item name."""
    f = font()
    w = max(f.width(t) for t, _ in lines) + 8
    h = 8 + len(lines) * 10 + (2 if len(lines) > 1 else 0)
    img = Image.new("RGBA", (w + 2, h + 2), (0, 0, 0, 0))
    px = img.load()
    bg = (16, 0, 16, 240)
    for yy in range(1, h + 1):
        for xx in range(1, w + 1):
            px[xx, yy] = bg
    for xx in range(2, w):
        px[xx, 0] = bg
        px[xx, h + 1] = bg
    for yy in range(2, h):
        px[0, yy] = bg
        px[w + 1, yy] = bg
    # purple border, gradient top -> bottom
    for yy in range(2, h):
        t = (yy - 2) / max(h - 3, 1)
        col = (int(80 + (40 - 80) * t), 0, int(255 + (127 - 255) * t), 200)
        px[1, yy] = col
        px[w, yy] = col
    for xx in range(2, w):
        px[xx, 1] = (80, 0, 255, 200)
        px[xx, h] = (40, 0, 127, 200)
    y = 4
    for i, (t, c) in enumerate(lines):
        f.draw(img, 5, y, t, c)
        y += 10 + (2 if i == 0 else 0)
    return upscale(img, scale)


def toast(title, desc, icon, scale, title_color=0xFFFF00):
    """An advancement toast (160x32) with a 16x16 icon."""
    img = mc_texture("gui/sprites/toast/advancement").copy()
    img.alpha_composite(icon.resize((16, 16), Image.NEAREST), (8, 8))
    f = font()
    f.draw(img, 30, 7, title, title_color, shadow=False)
    f.draw(img, 30, 18, desc, 0xFFFFFF, shadow=False)
    return upscale(img, scale)


def dirt_background(w, h, scale=4, darken=0.25):
    """The classic options background: dirt texture, darkened."""
    d = mc_texture("block/dirt").convert("RGB")
    d = upscale(d, scale)
    tile = np.array(d).astype(np.float32) * darken
    reps_y = h // tile.shape[0] + 1
    reps_x = w // tile.shape[1] + 1
    return np.tile(tile, (reps_y, reps_x, 1))[:h, :w].astype(np.uint8)
