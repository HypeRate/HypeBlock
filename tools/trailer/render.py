"""Cuts the HypeBlock trailer from the recorded shots (build/run/trailer/shots/*.mp4).

    python tools/trailer/render.py [--scale 0.5] [--from 20 --to 40]

Writes build/trailer/video.mp4 (no sound) and build/trailer/timeline.json (cue times for mix.py).
The edit is the CLIPS list below: shots with their in point and length, the transition into the
next clip, and the overlays (titles, tooltips, toasts) in clip-local seconds.
"""
import argparse
import json
import os
import subprocess

import numpy as np

import fx
import mc

ROOT = mc.ROOT
SHOTS = os.path.join(ROOT, "build/run/trailer/shots")
OUT = os.path.join(ROOT, "build/trailer")
FPS = 30

HB_ICON = mc.hb_texture("hypeblock_active")
LANG = "en"
DE = {'EVERY GAME HAS A PULSE.': 'JEDES SPIEL HAT EINEN PULS.', 'Your real heart rate in Minecraft': 'Dein echter Puls in Minecraft', 'Heart rate HUD': 'Puls im HUD', 'Type /hr <your HypeRate ID>': 'Tippe /hr <deine HypeRate-ID>', 'Live from your watch or strap': 'Live von Uhr oder Brustgurt', 'Grey: a heart rate is missing': 'Grau: ein Puls fehlt', 'Dark red: ready': 'Dunkelrot: bereit', 'Orange: counting down': 'Orange: Countdown', 'Bright red: signal on!': 'Hellrot: Signal an!', 'Output: Heartbeat': 'Ausgang: Herzschlag', 'A redstone pulse on every beat': 'Ein Redstone-Impuls pro Schlag', 'Output: Signal strength': 'Ausgang: Signalstärke', '60-160 BPM = power 1-15': '60-160 BPM = Stärke 1-15', 'Power': 'Stärke', 'Trigger: below 80 BPM': 'Auslöser: unter 80 BPM', 'Hold it for 5 seconds': '5 Sekunden lang halten', 'Advancement Made!': 'Fortschritt erzielt!', 'Inner Peace': 'Innere Ruhe', 'Over 110 BPM': 'Über 110 BPM', 'Warning lamp: at once': 'Warnlampe: sofort', 'Bridge: after 5 seconds': 'Brücke: nach 5 Sekunden', 'Challenge Complete!': 'Aufgabe erledigt!', 'Lava? No problem.': 'Lava? Kein Problem.', 'For map makers': 'Für Map-Bauer', 'TRAPS.': 'FALLEN.', 'DOORS.': 'TÜREN.', 'BOSS FIGHTS.': 'BOSSKÄMPFE.', 'RACES.': 'RENNEN.', 'YOUR HEART IS': 'DEIN HERZ IST', 'THE NEW REDSTONE.': 'DAS NEUE REDSTONE.', 'Free mod for Minecraft Java 26.3 - Fabric': 'Kostenlose Mod für Minecraft Java 26.3 - Fabric', 'Loading terrain': 'Gelände wird geladen'}


def T(text):
    return DE.get(text, text) if LANG == "de" else text



# ---------------------------------------------------------------- the edit

def clips():
    # out: transition into the next clip (name, seconds)
    return [
        dict(name="intro", gen="intro", dur=5.0, out=("crack", 1.3)),
        dict(name="overview", src=0.0, dur=14.0, out=("block", 1.0), vignette=1.2),
        dict(name="hud", src=0.6, dur=10.4, out=("mosaic", 0.8), vignette=0.4),
        dict(name="states", src=0.0, dur=15.0, out=("redstone", 1.1)),
        dict(name="heartbeat", src=0.0, dur=13.5, out=("punch", 0.5), vignette=1.0, exposure=1.6),
        dict(name="strength", src=0.0, dur=14.5, out=("block", 1.0)),
        dict(name="calmdoor", src=0.0, dur=15.0, out=("crack", 1.3), vignette=0.5),
        dict(name="bridge", src=0.0, dur=17.0, out=("dirt", 1.6), vignette=0.6),
        dict(name="settings", src=0.3, dur=10.5, out=("mosaic", 0.8), vignette=0.2),
        dict(name="command", src=0.0, dur=10.5, out=("chunks", 1.5), vignette=0.4),
        dict(name="finale", src=0.0, dur=16.0, out=("fade", 1.2), vignette=1.0, exposure=1.5),
        dict(name="end", gen="end", dur=9.0, out=None),
    ]


# Overlays per clip: (t0, t1, draw(frame, local_t, overlay_t, S)) in clip-local seconds.
# Event times in the footage (seen in the recorded shots).
STATE_TIMES = [0.0, 3.0, 6.5, 9.5]   # offline, idle, counting, active on the pedestal
DOOR_OPEN = 8.5
BRIDGE_LAMP = 3.0
BRIDGE_OPEN = 8.0
LOGO_START = 8.6                       # in the overview clip


def fade_alpha(lt, t0, t1, edge=0.3):
    return max(0.0, min(1.0, (lt - t0) / edge, (t1 - lt) / edge))


_cache = {}


def cached(key, make):
    if key not in _cache:
        _cache[key] = make()
    return _cache[key]


def centered_text(frame, text, y, scale, color=0xFFFFFF, bold=False, alpha=1.0, reveal=1.0, seed=0):
    img = mc.text_image(text, scale, color, bold=bold, reveal=reveal, seed=seed) if reveal < 1 else \
        cached(("t", text, scale, color, bold), lambda: mc.text_image(text, scale, color, bold=bold))
    fx.over(frame, img, (frame.shape[1] - img.width) // 2, int(y), alpha)


def tooltip_at(frame, lines, x, y, S, lt, t0, t1, slide=True):
    img = cached(("tip", tuple(lines), S), lambda: mc.tooltip(lines, max(2, int(round(4 * S)))))
    a = fade_alpha(lt, t0, t1, 0.25)
    dx = int((1 - fx.ease_out(min(1, (lt - t0) / 0.35))) * -40 * S) if slide else 0
    fx.over(frame, img, int(x * S) + dx, int(y * S), a)


def toast_at(frame, title, desc, S, lt, t0, t1, color=0xFFFF00):
    img = cached(("toast", title, desc, S), lambda: mc.toast(title, desc, HB_ICON, max(2, int(round(5 * S))), color))
    W = frame.shape[1]
    inn = fx.ease_out((lt - t0) / 0.4)
    out = fx.ease((lt - (t1 - 0.4)) / 0.4)
    x = int(W - img.width * (inn - out))
    fx.over(frame, img, x - int(30 * S * (inn - out)), int(40 * S))


def overlays():
    G = 0xAAAAAA
    o = {}

    def logo(frame, lt, S, t_build):
        H, W = frame.shape[:2]
        dark = fx.ease((t_build + 0.6) / 1.2) * 0.7
        frame[:] = (frame.astype(np.float32) * (1 - dark)).astype(np.uint8)
        L = cached(("logo", S), lambda: fx.PixelLogo(int(22 * S)))
        beat = t_build - 2.2
        pulse = max(0.0, 1 - (beat % 0.75) / 0.25) if beat > 0 else 0.0
        L.draw(frame, (W - L.size) // 2, int(H * 0.17), t_build, build=1.3, pulse=pulse)
        if t_build > 1.7:
            r = min(1.0, (t_build - 1.7) / 0.9)
            centered_text(frame, "HYPEBLOCK", H * 0.17 + L.size + 40 * S, int(12 * S), bold=True, reveal=r, seed=7)
        if t_build > 2.8:
            a = min(1.0, (t_build - 2.8) / 0.5)
            centered_text(frame, T("Your real heart rate in Minecraft"), H * 0.17 + L.size + 170 * S, int(4 * S), G, alpha=a)

    o["intro"] = [(0.6, 4.4, lambda f, lt, S: centered_text(
        f, T("EVERY GAME HAS A PULSE."), f.shape[0] / 2 - 40 * S, int(7 * S),
        alpha=fade_alpha(lt, 0.6, 4.4, 0.4), reveal=min(1.0, (lt - 0.6) / 1.0), seed=3))]
    o["overview"] = [(LOGO_START - 0.6, 99, lambda f, lt, S: logo(f, lt, S, lt - LOGO_START))]
    o["hud"] = [(1.2, 8.6, lambda f, lt, S: tooltip_at(
        f, [(T("Heart rate HUD"), 0xFFFFFF), (T("Type /hr <your HypeRate ID>"), G), (T("Live from your watch or strap"), G)],
        24, 150, S, lt, 1.2, 8.6))]

    state_lines = [("HypeBlock", 0xFFFFFF), (T("Grey: a heart rate is missing"), 0xAAAAAA),
                   (T("Dark red: ready"), 0xCC3333), (T("Orange: counting down"), 0xFFAA00),
                   (T("Bright red: signal on!"), 0xFF5555)]

    def states(f, lt, S):
        n = 1 + sum(1 for t in STATE_TIMES if lt >= t + 0.3)
        tooltip_at(f, state_lines[:n], 1240, 360, S, lt, 0.5, 14.3, slide=False)

    o["states"] = [(0.5, 14.3, states)]
    o["heartbeat"] = [(1.0, 9.0, lambda f, lt, S: tooltip_at(
        f, [(T("Output: Heartbeat"), 0xFFFFFF), (T("A redstone pulse on every beat"), G)], 70, 820, S, lt, 1.0, 9.0))]

    def strength(f, lt, S):
        tooltip_at(f, [(T("Output: Signal strength"), 0xFFFFFF), (T("60-160 BPM = power 1-15"), G)], 70, 820, S, lt, 0.8, 13.0)
        bpm = 60 if lt < 1.55 else min(160, 60 + 5 * int((lt - 1.0) / 0.55))
        power = max(1, min(15, int(round(1 + (bpm - 60) / 100 * 14))))
        a = fade_alpha(lt, 0.8, 13.0)
        t1 = mc.text_image(f"{bpm} BPM", int(6 * S), 0xFF5555, bold=True)
        t2 = mc.text_image(f"{T('Power')} {power}", int(4 * S), 0xFFFFFF)
        x = f.shape[1] - int(90 * S) - t1.width
        fx.over(f, t1, x, int(80 * S), a)
        fx.over(f, t2, f.shape[1] - int(90 * S) - t2.width, int(80 * S) + t1.height + int(10 * S), a)

    o["strength"] = [(0.8, 13.0, strength)]
    o["calmdoor"] = [
        (0.8, 8.2, lambda f, lt, S: tooltip_at(
            f, [(T("Trigger: below 80 BPM"), 0xFFFFFF), (T("Hold it for 5 seconds"), G)], 70, 820, S, lt, 0.8, 8.2)),
        (DOOR_OPEN + 0.2, DOOR_OPEN + 4.4, lambda f, lt, S: toast_at(
            f, T("Advancement Made!"), T("Inner Peace"), S, lt, DOOR_OPEN + 0.2, DOOR_OPEN + 4.4)),
    ]
    o["bridge"] = [
        (0.6, 7.8, lambda f, lt, S: tooltip_at(
            f, [(T("Over 110 BPM"), 0xFFFFFF), (T("Warning lamp: at once"), G), (T("Bridge: after 5 seconds"), G)],
            70, 780, S, lt, 0.6, 7.8)),
        (BRIDGE_OPEN + 0.3, BRIDGE_OPEN + 4.6, lambda f, lt, S: toast_at(
            f, T("Challenge Complete!"), T("Lava? No problem."), S, lt, BRIDGE_OPEN + 0.3, BRIDGE_OPEN + 4.6, 0xFF55FF)),
    ]
    o["command"] = [(1.0, 9.4, lambda f, lt, S: tooltip_at(
        f, [(T("For map makers"), 0xFFFFFF), ("/hypeblock bpm <player>", G), ("/hypeblock value <x y z>", G)],
        70, 800, S, lt, 1.0, 9.4))]

    words = [("TRAPS.", 3.2), ("DOORS.", 4.1), ("BOSS FIGHTS.", 5.0), ("RACES.", 6.0)]

    def finale(f, lt, S):
        H = f.shape[0]
        for i, (w, t) in enumerate(words):
            nxt = words[i + 1][1] if i + 1 < len(words) else 7.2
            if t <= lt < nxt:
                k = 1 + 0.15 * (1 - fx.ease_out((lt - t) / 0.3))
                centered_text(f, T(w), H / 2 - 50 * S * k, int(round(9 * S * k)), bold=True, alpha=fade_alpha(lt, t, nxt, 0.12))
        if lt >= 8.0:
            a = fade_alpha(lt, 8.0, 14.6, 0.5)
            centered_text(f, T("YOUR HEART IS"), H / 2 - 110 * S, int(7 * S), alpha=a, bold=True)
            centered_text(f, T("THE NEW REDSTONE."), H / 2 - 10 * S, int(9 * S), 0xFF5555, alpha=a, bold=True,
                          reveal=min(1.0, (lt - 8.6) / 0.9) if lt < 9.5 else 1.0, seed=9)

    o["finale"] = [(3.0, 15.0, finale)]
    return o


# ---------------------------------------------------------------- generated clips

def gen_intro(lt, W, H, S):
    f = np.zeros((H, W, 3), np.uint8)
    # a dark red glow on every heartbeat (lub-dub at 60 BPM, matches mix.py)
    beat = (lt - 0.35) % 1.0 if lt > 0.35 else 1.0
    g = 0.22 * max(0.0, 1 - beat / 0.35) + 0.12 * max(0.0, 1 - abs(beat - 0.28) / 0.25)
    if g > 0:
        yy, xx = np.ogrid[0:H, 0:W]
        d = ((xx - W / 2) / (W * 0.55)) ** 2 + ((yy - H / 2) / (H * 0.6)) ** 2
        glow = np.exp(-d * 2.5)[:, :, None] * np.array([150, 10, 20], np.float32) * g
        f = np.clip(glow, 0, 255).astype(np.uint8)
    return f


def gen_end(lt, W, H, S):
    f = cached(("dirt", W, H), lambda: mc.dirt_background(W, H, int(8 * S), 0.18)).copy()
    L = cached(("logo_end", S), lambda: fx.PixelLogo(int(16 * S), seed=11))
    beat = lt - 2.0
    pulse = max(0.0, 1 - (beat % 0.85) / 0.25) if 0 < beat < 6.5 else 0.0
    L.draw(f, (W - L.size) // 2, int(H * 0.12), lt + 0.3, build=1.0, pulse=pulse)
    y = H * 0.12 + L.size + 30 * S
    if lt > 1.0:
        centered_text(f, "HYPEBLOCK", y, int(11 * S), bold=True, reveal=min(1.0, (lt - 1.0) / 0.8), seed=12)
    if lt > 2.0:
        a = min(1.0, (lt - 2.0) / 0.5)
        centered_text(f, T("Free mod for Minecraft Java 26.3 - Fabric"), y + 130 * S, int(4 * S), 0xAAAAAA, alpha=a)
    if lt > 2.6:
        a = min(1.0, (lt - 2.6) / 0.5)
        centered_text(f, "minecraft.hyperate.io", y + 200 * S, int(6 * S), 0xFFFF55, alpha=a, bold=True)
    if lt > 3.4:
        a = min(1.0, (lt - 3.4) / 0.5)
        centered_text(f, "Powered by HypeRate", y + 300 * S, int(4 * S), 0xFF5555, alpha=a)
    fade = fx.ease((lt - 8.0) / 1.0)
    if fade > 0:
        f = (f.astype(np.float32) * (1 - fade)).astype(np.uint8)
    return f


GENERATORS = {"intro": gen_intro, "end": gen_end}


# ---------------------------------------------------------------- reading shots

class Reader:
    def __init__(self, name, src, W, H, shots=None):
        self.W, self.H = W, H
        path = os.path.join(shots or SHOTS, name + ".mp4")
        self.proc = subprocess.Popen(
            ["ffmpeg", "-loglevel", "error", "-ss", f"{src:.3f}", "-i", path,
             "-vf", f"scale={W}:{H}:flags=lanczos", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"],
            stdout=subprocess.PIPE)
        self.index = -1
        self.last = np.zeros((H, W, 3), np.uint8)

    def frame(self, index):
        while self.index < index:
            buf = self.proc.stdout.read(self.W * self.H * 3)
            self.index += 1
            if len(buf) == self.W * self.H * 3:
                self.last = np.frombuffer(buf, np.uint8).reshape(self.H, self.W, 3).copy()
        return self.last

    def close(self):
        self.proc.kill()


# ---------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--scale", type=float, default=1.0)
    ap.add_argument("--from", dest="t_from", type=float, default=0)
    ap.add_argument("--to", dest="t_to", type=float, default=1e9)
    ap.add_argument("--out", default=None)
    ap.add_argument("--lang", default="en", choices=["en", "de"])
    args = ap.parse_args()
    global LANG
    LANG = args.lang
    if args.out is None:
        args.out = os.path.join(OUT, f"video-{LANG}.mp4")
    S = args.scale
    W, H = int(1920 * S) // 2 * 2, int(1080 * S) // 2 * 2
    cl = layout(clips())
    timeline = {"total": cl[-1]["end"], "fps": FPS,
                "clips": [{k: c[k] for k in ("name", "start", "end", "dur")} | {"out": c["out"]} for c in cl],
                "events": {"logo": cl[1]["start"] + LOGO_START,
                           "door_open": cl[6]["start"] + DOOR_OPEN,
                           "bridge_lamp": cl[7]["start"] + BRIDGE_LAMP,
                           "bridge_open": cl[7]["start"] + BRIDGE_OPEN,
                           "states": [cl[3]["start"] + s for s in STATE_TIMES]}}
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "timeline.json"), "w") as fh:
        json.dump(timeline, fh, indent=1)
    run_edit(cl, overlays(), GENERATORS, W, H, S, args.out, args.t_from, args.t_to)


def layout(cl):
    """Start/end of every clip; each one overlaps the next by its out transition."""
    t = 0.0
    for c in cl:
        c["start"] = t
        c["end"] = t + c["dur"]
        t = c["end"] - (c["out"][1] if c["out"] else 0)
    return cl


def transitions(W, H, S):
    k = min(W, H) / 1080
    return {
        "crack": fx.CrackShatter(W, H, cell=max(8, int(120 * k))),
        "block": fx.BlockWipe(W, H, cell=max(8, int(120 * k))),
        "mosaic": fx.Mosaic(max_block=max(4, int(96 * k))),
        "redstone": fx.RedstoneWipe(W, H),
        "punch": fx.HeartPunch(),
        "chunks": fx.ChunkLoad(W, H, cell=max(8, int(135 * k))),
        "dirt": fx.DirtLoading(W, H, S, T("Loading terrain")),
        "fade": fx.Fade(),
    }


def run_edit(cl, ovl, generators, W, H, S, out, t_from=0.0, t_to=1e9, shots=None, crf=17):
    """Renders a laid-out clip list with transitions and overlays to an mp4 (no sound)."""
    total = cl[-1]["end"]
    print(f"total {total:.2f} s")
    grade = fx.Grade(W, H)
    trans = transitions(W, H, S)
    readers = {}
    t_from, t_to = max(0, t_from), min(total, t_to)
    enc = subprocess.Popen(
        ["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}",
         "-r", str(FPS), "-i", "-", "-c:v", "libx264", "-preset", "medium", "-crf", str(crf),
         "-pix_fmt", "yuv420p", "-movflags", "+faststart", out], stdin=subprocess.PIPE)

    def clip_frame(i, c, gt):
        lt = gt - c["start"]
        if "gen" in c:
            f = generators[c["gen"]](lt, W, H, S)
        else:
            if i not in readers:
                readers[i] = Reader(c.get("shot", c["name"]), c["src"], W, H, shots)
            f = grade(readers[i].frame(int(round(lt * FPS))), vignette=c.get("vignette", 1.0) * 0.8, exposure=c.get("exposure", 1.0))
        for t0, t1, draw in ovl.get(c["name"], []):
            if t0 <= lt < t1:
                draw(f, lt, S)
        return f

    for n in range(int(t_from * FPS), int(t_to * FPS)):
        gt = n / FPS
        active = [i for i, c in enumerate(cl) if c["start"] <= gt < c["end"]]
        if len(active) == 1:
            frame = clip_frame(active[0], cl[active[0]], gt)
        else:
            a, b = active[0], active[1]
            A = clip_frame(a, cl[a], gt)
            B = clip_frame(b, cl[b], gt)
            name, d = cl[a]["out"]
            frame = trans[name](A, B, (gt - cl[b]["start"]) / d)
        for i in list(readers):
            if gt >= cl[i]["end"]:
                readers.pop(i).close()
        enc.stdin.write(np.ascontiguousarray(frame).tobytes())
        if n % 150 == 0:
            print(f"{gt:6.1f} / {t_to:.1f} s", flush=True)
    enc.stdin.close()
    enc.wait()
    for r in readers.values():
        r.close()
    print("wrote", out)


if __name__ == "__main__":
    main()
