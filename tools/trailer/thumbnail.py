"""YouTube thumbnail (1280x720) from a heartbeat frame, the HypeBlock face and game-font titles.

    python tools/trailer/thumbnail.py   ->  build/trailer/thumbnail-en.jpg, thumbnail-de.jpg
"""
import os
import subprocess

import numpy as np
from PIL import Image, ImageFilter

import fx
import mc

W, H = 1280, 720
FRAME = 412  # heartbeat shot: the lamp heart fully lit
OUT = os.path.join(mc.ROOT, "build/trailer")

TEXT = {
    "en": ("YOUR HEART", "= REDSTONE", "Real heart rate in Minecraft"),
    "de": ("DEIN PULS", "= REDSTONE", "Echter Herzschlag in Minecraft"),
}


def background():
    shot = os.path.join(mc.ROOT, "build/run/trailer/shots/heartbeat.mp4")
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", shot, "-vf",
                          f"select=eq(n\\,{FRAME}),scale={W}:{H}", "-frames:v", "1",
                          "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True, check=True).stdout
    f = np.frombuffer(raw, np.uint8).reshape(H, W, 3)
    f = fx.Grade(W, H, vignette=0.5)(f, vignette=1.0, sat=1.25, exposure=1.7)
    img = Image.fromarray(f).filter(ImageFilter.GaussianBlur(2.5))
    a = np.asarray(img).astype(np.float32)
    # darken the left side for the text
    ramp = np.clip(1 - np.linspace(0, 1, W) * 1.6, 0, 1)[None, :, None]
    a = a * (1 - 0.72 * ramp)
    return a.astype(np.uint8).copy()


def glow(frame, cx, cy, radius, color, strength):
    yy, xx = np.ogrid[0:H, 0:W]
    d = ((xx - cx) ** 2 + (yy - cy) ** 2) / radius ** 2
    g = np.exp(-d * 2)[:, :, None] * np.array(color, np.float32) * strength
    frame[:] = np.clip(frame.astype(np.float32) + g, 0, 255).astype(np.uint8)


def make(lang):
    l1, l2, sub = TEXT[lang]
    f = background()
    # the HypeBlock face, big, on the right
    glow(f, 1060, 330, 300, (255, 40, 60), 0.55)
    face = mc.hb_texture("hypeblock_active").resize((352, 352), Image.NEAREST)
    shadow = Image.new("RGBA", face.size, (0, 0, 0, 170))
    fx.over(f, Image.composite(shadow, Image.new("RGBA", face.size, (0, 0, 0, 0)), face.getchannel("A")), 892, 168)
    fx.over(f, face, 880, 150)
    # titles in the game font
    fx.over(f, mc.text_image(l1, 10, 0xFFFFFF, bold=True), 60, 150)
    fx.over(f, mc.text_image(l2, 10, 0xFF5555, bold=True), 60, 280)
    fx.over(f, mc.text_image(sub, 4, 0xFFFF55), 64, 440)
    # a HUD-style heart rate tile
    tile = mc.text_image("128 BPM", 5, 0xFFFFFF)
    x, y = 64, 540
    f[y - 14:y + tile.height + 12, x - 14:x + tile.width + 90] = (
        f[y - 14:y + tile.height + 12, x - 14:x + tile.width + 90].astype(np.float32) * 0.35).astype(np.uint8)
    heart = mc.hb_texture("hypeblock_active").crop((3, 3, 13, 13)).resize((60, 60), Image.NEAREST)
    fx.over(f, heart, x, y - 6)
    fx.over(f, tile, x + 76, y)
    path = os.path.join(OUT, f"thumbnail-{lang}.jpg")
    Image.fromarray(f).save(path, quality=90)
    print("wrote", path, os.path.getsize(path) // 1024, "KB")


def make_vertical(lang):
    """1080x1920 for YouTube Shorts: titles on top, the HypeBlock in the middle, lamp heart below."""
    VW, VH = 1080, 1920
    l1, l2, sub = TEXT[lang]
    shot = os.path.join(mc.ROOT, "build/run/trailer/shots-vertical/heartbeat.mp4")
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", shot, "-vf", f"select=eq(n\\,158),scale={VW}:{VH}",
                          "-frames:v", "1", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True, check=True).stdout
    f = np.frombuffer(raw, np.uint8).reshape(VH, VW, 3)
    f = fx.Grade(VW, VH, vignette=0.5)(f, vignette=1.0, sat=1.25, exposure=1.7)
    a = np.asarray(Image.fromarray(f).filter(ImageFilter.GaussianBlur(2.0))).astype(np.float32)
    ramp = np.clip(1 - np.linspace(0, 1, VH) * 1.7, 0, 1)[:, None, None]  # dark at the top for the text
    f = (a * (1 - 0.75 * ramp)).astype(np.uint8).copy()
    yy, xx = np.ogrid[0:VH, 0:VW]
    d = ((xx - VW / 2) ** 2 + (yy - 930) ** 2) / 380 ** 2
    f[:] = np.clip(f + np.exp(-d * 2)[:, :, None] * np.array([255, 40, 60], np.float32) * 0.55, 0, 255).astype(np.uint8)
    t1 = mc.text_image(l1, 13, 0xFFFFFF, bold=True)
    t2 = mc.text_image(l2, 13, 0xFF5555, bold=True)
    fx.over(f, t1, (VW - t1.width) // 2, 230)
    fx.over(f, t2, (VW - t2.width) // 2, 400)
    face = mc.hb_texture("hypeblock_active").resize((448, 448), Image.NEAREST)
    shadow = Image.composite(Image.new("RGBA", face.size, (0, 0, 0, 170)), Image.new("RGBA", face.size, (0, 0, 0, 0)), face.getchannel("A"))
    fx.over(f, shadow, (VW - 448) // 2 + 14, 720)
    fx.over(f, face, (VW - 448) // 2, 700)
    st = mc.text_image(sub, 5, 0xFFFF55)
    sx, sy = (VW - st.width) // 2, 1200
    f[sy - 14:sy + st.height + 10, sx - 20:sx + st.width + 20] = (
        f[sy - 14:sy + st.height + 10, sx - 20:sx + st.width + 20].astype(np.float32) * 0.3).astype(np.uint8)
    fx.over(f, st, sx, sy)
    tile = mc.text_image("128 BPM", 7, 0xFFFFFF)
    heart = mc.hb_texture("hypeblock_active").crop((3, 3, 13, 13)).resize((84, 84), Image.NEAREST)
    tw = 84 + 24 + tile.width
    x, y = (VW - tw) // 2, 1330
    f[y - 18:y + 84 + 14, x - 20:x + tw + 20] = (f[y - 18:y + 84 + 14, x - 20:x + tw + 20].astype(np.float32) * 0.35).astype(np.uint8)
    fx.over(f, heart, x, y - 6)
    fx.over(f, tile, x + 108, y + 6)
    path = os.path.join(OUT, f"thumbnail-short-{lang}.jpg")
    Image.fromarray(f).save(path, quality=90)
    print("wrote", path, os.path.getsize(path) // 1024, "KB")


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for lang in TEXT:
        make(lang)
        make_vertical(lang)
