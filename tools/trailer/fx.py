"""Minecraft-themed transitions and frame effects. Frames are uint8 arrays (H, W, 3)."""
import numpy as np
from PIL import Image

import mc


def ease(u):
    u = min(max(u, 0.0), 1.0)
    return u * u * (3 - 2 * u)


def ease_out(u):
    u = min(max(u, 0.0), 1.0)
    return 1 - (1 - u) ** 3


def over(dst, rgba, x, y, alpha=1.0):
    """Alpha-composites an RGBA image/array onto dst at (x, y), in place."""
    if isinstance(rgba, Image.Image):
        rgba = np.asarray(rgba)
    h, w = rgba.shape[:2]
    H, W = dst.shape[:2]
    x0, y0 = max(x, 0), max(y, 0)
    x1, y1 = min(x + w, W), min(y + h, H)
    if x1 <= x0 or y1 <= y0 or alpha <= 0:
        return dst
    src = rgba[y0 - y:y1 - y, x0 - x:x1 - x]
    a = src[:, :, 3:4].astype(np.float32) * (alpha / 255.0)
    region = dst[y0:y1, x0:x1].astype(np.float32)
    dst[y0:y1, x0:x1] = (region * (1 - a) + src[:, :, :3].astype(np.float32) * a).astype(np.uint8)
    return dst


def mix(a, b, t):
    return (a.astype(np.float32) * (1 - t) + b.astype(np.float32) * t).astype(np.uint8)


def scale_frame(f, s, cx=0.5, cy=0.5):
    """Zoom into the frame by s >= 1 around (cx, cy)."""
    if abs(s - 1) < 1e-4:
        return f
    H, W = f.shape[:2]
    w, h = W / s, H / s
    x0, y0 = (W - w) * cx, (H - h) * cy
    img = Image.fromarray(f).resize((W, H), Image.BILINEAR, box=(x0, y0, x0 + w, y0 + h))
    return np.asarray(img).copy()


def pixelate(f, block):
    if block <= 1:
        return f
    H, W = f.shape[:2]
    img = Image.fromarray(f)
    small = img.resize((max(1, W // block), max(1, H // block)), Image.BOX)
    return np.asarray(small.resize((W, H), Image.NEAREST)).copy()


class Grade:
    """Light cinematic grade: a bit of contrast and saturation, vignette."""

    def __init__(self, W, H, vignette=0.28):
        yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
        d = ((xx - W / 2) / (W / 2)) ** 2 + ((yy - H / 2) / (H / 2)) ** 2
        self.vig = (1 - vignette * np.clip(d - 0.25, 0, None) / 1.75)[:, :, None].astype(np.float32)
        x = np.arange(256, dtype=np.float32) / 255
        curve = x + 0.10 * np.sin((x - 0.5) * np.pi) * (1 - np.abs(2 * x - 1)) * 1.6
        self.lut = np.clip(curve * 255, 0, 255).astype(np.uint8)

    def __call__(self, f, vignette=1.0, sat=1.12, exposure=1.0):
        f = self.lut[f].astype(np.float32)
        if exposure != 1.0:
            f = 255 * (1 - (1 - f / 255) ** exposure)
        luma = f @ np.array([0.299, 0.587, 0.114], dtype=np.float32)
        f = luma[:, :, None] + (f - luma[:, :, None]) * sat
        if vignette > 0:
            f = f * (1 - vignette + vignette * self.vig)
        return np.clip(f, 0, 255).astype(np.uint8)


# ---------------------------------------------------------------- transitions
# Each takes (A, B, p) with p in [0, 1] and returns the frame.

class CrackShatter:
    """A giant block-breaking crack runs over the frame, then it bursts into block pieces."""

    def __init__(self, W, H, seed=1, cell=120):
        self.W, self.H, self.cell = W, H, cell
        side = max(W, H)
        self.cracks = []
        for k in range(10):
            t = mc.mc_texture(f"block/destroy_stage_{k}").resize((side, side), Image.NEAREST)
            t = t.crop(((side - W) // 2, (side - H) // 2, (side - W) // 2 + W, (side - H) // 2 + H))
            self.cracks.append(np.asarray(t).astype(np.float32) / 255)
        rng = np.random.default_rng(seed)
        self.pieces = []
        for gy in range(0, H, cell):
            for gx in range(0, W, cell):
                cx = (gx + cell / 2 - W / 2) / (W / 2)
                cy = (gy + cell / 2 - H / 2) / (H / 2)
                vx = cx * rng.uniform(300, 900) + rng.uniform(-200, 200)
                vy = -rng.uniform(300, 1100) + cy * 300
                self.pieces.append((gx, gy, vx, vy, rng.uniform(0.0, 0.25)))

    def crack(self, f, stage):
        """Like the game: the crack multiplies the colour (x2); on dark frames it glows red."""
        c = self.cracks[stage]
        a = c[:, :, 3:4]
        f = f.astype(np.float32)
        mult = 1 - a + a * (c[:, :, :3] * 2)
        out = f * mult
        dark = 1 - np.clip(f.mean(axis=2, keepdims=True) / 90, 0, 1)
        out = out + a * (1 - c[:, :, :3]) * dark * np.array([230, 30, 40], np.float32)
        return np.clip(out, 0, 255).astype(np.uint8)

    def __call__(self, A, B, p):
        split = 0.5
        if p < split:
            q = p / split
            stage = min(int(q * 10), 9)
            out = A.copy()
            shake = int(6 * q)
            if shake:
                out = np.roll(out, (np.random.randint(-shake, shake + 1), np.random.randint(-shake, shake + 1)), axis=(0, 1))
            return self.crack(out, stage)
        q = (p - split) / (1 - split)
        crackedA = self.crack(A, 9)
        out = mix(B, np.zeros_like(B), 0.5 * (1 - q))
        T = 1.1
        c = self.cell
        for gx, gy, vx, vy, delay in self.pieces:
            tt = max(0.0, q - delay) / (1 - delay) * T
            if tt <= 0:
                out[gy:gy + c, gx:gx + c] = crackedA[gy:gy + c, gx:gx + c]
                continue
            s = max(0.05, 1 - tt / T * 0.85)
            x = gx + vx * tt
            y = gy + vy * tt + 0.5 * 2600 * tt * tt
            size = max(2, int(c * s))
            piece = crackedA[gy:gy + c, gx:gx + c]
            if piece.size == 0:
                continue
            img = np.asarray(Image.fromarray(piece).resize((size, size), Image.NEAREST))
            rgba = np.dstack([img, np.full(img.shape[:2], 255, np.uint8)])
            over(out, rgba, int(x + (c - size) / 2), int(y + (c - size) / 2), 1.0)
        return out


class Mosaic:
    """Pixelates into big blocks and back out into the next shot."""

    def __init__(self, max_block=96):
        self.max_block = max_block

    def __call__(self, A, B, p):
        tri = 1 - abs(2 * p - 1)
        block = int(round(1 + (self.max_block - 1) * tri ** 1.6))
        src = A if p < 0.5 else B
        return pixelate(src, block)


class BlockWipe:
    """The next shot is placed block by block, diagonally across the screen, each block popping in."""

    def __init__(self, W, H, cell=120, seed=2):
        self.cell = cell
        rng = np.random.default_rng(seed)
        cols, rows = (W + cell - 1) // cell, (H + cell - 1) // cell
        self.cells = []
        for r in range(rows):
            for c in range(cols):
                key = (c / cols) * 0.75 + (r / rows) * 0.25 + rng.uniform(0, 0.12)
                self.cells.append((c * cell, r * cell, key / 0.87))

    def __call__(self, A, B, p):
        out = A.copy()
        c = self.cell
        for x, y, key in self.cells:
            local = (p - key * 0.72) / 0.28
            if local <= 0:
                continue
            if local >= 1:
                out[y:y + c, x:x + c] = B[y:y + c, x:x + c]
                continue
            s = 0.3 + 0.7 * ease_out(local)
            size = max(2, int(c * s))
            piece = B[y:y + c, x:x + c]
            img = np.asarray(Image.fromarray(piece).resize((size, size), Image.NEAREST)).astype(np.float32)
            flash = (1 - local) * 0.6
            img = img * (1 - flash) + 255 * flash
            rgba = np.dstack([img.astype(np.uint8), np.full(img.shape[:2], 255, np.uint8)])
            over(out, rgba, x + (c - size) // 2, y + (c - size) // 2)
        return out


class RedstoneWipe:
    """A glowing redstone line sweeps across; behind it the next shot is 'powered on'."""

    def __init__(self, W, H, seed=3):
        self.W, self.H = W, H
        self.xx = np.arange(W, dtype=np.float32)[None, :]
        rng = np.random.default_rng(seed)
        self.sparks = [(rng.uniform(0, H), rng.uniform(-60, 60), rng.uniform(0, 1), rng.integers(6, 16)) for _ in range(140)]
        dust = mc.mc_texture("block/redstone_dust_line0")
        a = np.asarray(dust)[:, :, 3]
        self.dust_mask = a  # 16x16, a horizontal line in the middle

    def __call__(self, A, B, p):
        W, H = self.W, self.H
        edge = -150 + ease(p) * (W + 300)
        left = (self.xx < edge)[:, :, None]
        out = np.where(left, B, A).astype(np.float32)
        d = (self.xx - edge)
        glow = np.exp(-(d / 70) ** 2) + 0.5 * np.exp(-(np.clip(-d, 0, None) / 400)) * (d < 0)
        glow = glow[:, :, None] * np.array([1.0, 0.12, 0.05], dtype=np.float32)
        out = out + glow * 255 * 0.9
        core = np.exp(-(d / 10) ** 2)[:, :, None] * np.array([1.0, 0.25, 0.15], dtype=np.float32)
        out = out + core * 255
        out = np.clip(out, 0, 255).astype(np.uint8)
        for sy, off, ph, size in self.sparks:
            age = (p * 3 + ph) % 1
            x = int(edge - off - age * 120)
            y = int(sy + np.sin(ph * 30) * 20 - age * 60)
            if 0 <= x < W - size and 0 <= y < H - size:
                v = 1 - age
                out[y:y + size, x:x + size] = np.clip(
                    out[y:y + size, x:x + size] * (1 - v) + np.array([255, 40, 30]) * v, 0, 255).astype(np.uint8)
        return out


class HeartPunch:
    """A hard cut on a heartbeat: zoom punch, red flash, colour split."""

    def __call__(self, A, B, p):
        if p < 0.5:
            q = p / 0.5
            f = scale_frame(A, 1 + 0.07 * q * q)
            flash = 0.5 * q * q
        else:
            q = (p - 0.5) / 0.5
            f = scale_frame(B, 1.07 - 0.07 * ease_out(q))
            flash = 0.55 * (1 - q) ** 2
        f = f.astype(np.float32)
        if flash > 0.02:
            shift = int(14 * flash)
            r = np.roll(f[:, :, 0], shift, axis=1)
            b = np.roll(f[:, :, 2], -shift, axis=1)
            f = np.dstack([r, f[:, :, 1], b])
            f = f * (1 - flash) + np.array([255, 30, 50], dtype=np.float32) * flash * 0.8 + f * flash * 0.2
        return np.clip(f, 0, 255).astype(np.uint8)


class ChunkLoad:
    """The next shot loads in chunk by chunk, spiralling out from the centre."""

    def __init__(self, W, H, cell=135, seed=4):
        self.cell = cell
        rng = np.random.default_rng(seed)
        cols, rows = (W + cell - 1) // cell, (H + cell - 1) // cell
        cells = []
        for r in range(rows):
            for c in range(cols):
                cx, cy = (c + 0.5) * cell - W / 2, (r + 0.5) * cell - H / 2
                dist = np.hypot(cx, cy) / np.hypot(W / 2, H / 2)
                ang = (np.arctan2(cy, cx) / (2 * np.pi)) % 1
                cells.append((c * cell, r * cell, dist * 0.85 + ang * 0.1 + rng.uniform(0, 0.08)))
        mx = max(k for _, _, k in cells)
        self.cells = [(x, y, k / mx) for x, y, k in cells]

    def __call__(self, A, B, p):
        dim = 1 - 0.75 * ease(p * 1.4)
        out = (A.astype(np.float32) * dim).astype(np.uint8)
        c = self.cell
        for x, y, key in self.cells:
            local = (p - key * 0.75) / 0.25
            if local <= 0:
                continue
            v = ease(local)
            out[y:y + c, x:x + c] = (B[y:y + c, x:x + c].astype(np.float32) * v + out[y:y + c, x:x + c] * (1 - v)).astype(np.uint8)
        return out


class DirtLoading:
    """The old options/loading screen: dirt falls over the frame, 'Loading terrain...', dirt falls away."""

    def __init__(self, W, H, scale, label="Loading terrain"):
        self.W, self.H = W, H
        self.bg = mc.dirt_background(W, H, scale=int(8 * scale))
        self.scale = scale
        self.texts = [mc.text_image(label + "." * i, max(1, int(5 * scale))) for i in range(4)]

    def __call__(self, A, B, p):
        H = self.H
        out = None
        if p < 0.3:
            y = int(-H + ease(p / 0.3) * H)
            out = A.copy()
            out[max(0, y):y + H] = self.bg[max(0, -y):H - max(0, y) + max(0, -y)][:out[max(0, y):y + H].shape[0]]
        elif p < 0.7:
            out = self.bg.copy()
        else:
            y = int(ease((p - 0.7) / 0.3) * H)
            out = B.copy()
            out[y:] = self.bg[:H - y]
        if 0.22 < p < 0.78:
            t = self.texts[int(p * 12) % 4]
            a = min(1, (p - 0.22) / 0.06, (0.78 - p) / 0.06)
            over(out, t, (self.W - self.texts[3].width) // 2, (self.H - t.height) // 2, a)
        return out


class Fade:
    def __init__(self, color=(0, 0, 0)):
        self.color = np.array(color, dtype=np.float32)

    def __call__(self, A, B, p):
        if p < 0.5:
            return mix(A, np.broadcast_to(self.color, A.shape).astype(np.uint8), ease(p / 0.5))
        return mix(np.broadcast_to(self.color, B.shape).astype(np.uint8), B, ease((p - 0.5) / 0.5))


# ---------------------------------------------------------------- logo

class PixelLogo:
    """The HypeBlock face, built pixel by pixel like falling sand (bottom rows land first)."""

    def __init__(self, px, seed=5):
        self.tex = np.asarray(mc.hb_texture("hypeblock_active"))
        self.px = px
        rng = np.random.default_rng(seed)
        self.items = []
        for r in range(16):
            for c in range(16):
                col = self.tex[r, c]
                if col[3] == 0:
                    continue
                delay = (15 - r) / 15 * 0.55 + rng.uniform(0, 0.25)
                self.items.append((r, c, tuple(int(v) for v in col[:3]), delay))
        self.size = 16 * px

    def draw(self, out, x0, y0, t, build=1.2, pulse=0.0, alpha=1.0):
        """t: seconds since the build started. pulse: 0..1 heartbeat scale bump."""
        px = self.px
        s = 1 + 0.06 * pulse
        p = max(1, int(round(px * s)))
        cx, cy = x0 + self.size / 2, y0 + self.size / 2
        for r, c, col, delay in self.items:
            lt = (t - delay * build) / (0.45 * build)
            if lt <= 0:
                continue
            land = min(lt, 1.0)
            fall = (1 - land) ** 2
            bounce = 0.0
            if 1.0 < lt < 1.4:
                bounce = np.sin((lt - 1.0) / 0.4 * np.pi) * 0.25
            x = cx + (c - 8) * p
            y = cy + (r - 8) * p - fall * 900 - bounce * p
            xi, yi = int(x), int(y)
            ye, xe = min(yi + p, out.shape[0]), min(xi + p, out.shape[1])
            if ye <= max(yi, 0) or xe <= max(xi, 0):
                continue
            region = out[max(yi, 0):ye, max(xi, 0):xe].astype(np.float32)
            a = alpha * min(1.0, lt * 3)
            out[max(yi, 0):ye, max(xi, 0):xe] = (region * (1 - a) + np.array(col, dtype=np.float32) * a).astype(np.uint8)
