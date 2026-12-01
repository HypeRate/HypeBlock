"""Score, sound design and voice-over mix for the trailer, then muxes the final video.

    python tools/trailer/mix.py [--lang en] [--no-vo]

Reads build/trailer/timeline.json (from render.py) and build/trailer/vo/<lang>/*.mp3, writes
build/trailer/audio.wav and build/trailer/HypeBlock-Trailer[-de].mp4. The music is synthesised here
(D minor, 100 BPM, heartbeat kick), so there are no licensing questions.
"""
import argparse
import json
import os
import subprocess
import sys

import numpy as np
from scipy import signal

sys.path.insert(0, os.path.dirname(__file__))
import mc  # noqa: E402
from script import LINES  # noqa: E402

SR = 44100
OUT = os.path.join(mc.ROOT, "build/trailer")
rng = np.random.default_rng(42)

NOTE = {n: i for i, n in enumerate(["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"])}
NOTE.update({"Db": 1, "Eb": 3, "Gb": 6, "Ab": 8, "Bb": 10})


def hz(name):
    """'A4' -> 440."""
    n, octave = name[:-1], int(name[-1])
    return 440.0 * 2 ** ((NOTE[n] + 12 * (octave + 1) - 69) / 12)


def tt(seconds):
    return np.arange(int(seconds * SR)) / SR


def env_adsr(n, a, d, s, r, sustain_len=None):
    a, d, r = int(a * SR), int(d * SR), int(r * SR)
    hold = max(0, n - a - d - r) if sustain_len is None else int(sustain_len * SR)
    e = np.concatenate([np.linspace(0, 1, max(a, 1)), np.linspace(1, s, max(d, 1)),
                        np.full(hold, s), np.linspace(s, 0, max(r, 1))])
    return e[:n] if len(e) >= n else np.pad(e, (0, n - len(e)))


def lowpass(x, cutoff, order=2):
    sos = signal.butter(order, min(cutoff, SR / 2 - 100), "low", fs=SR, output="sos")
    return signal.sosfilt(sos, x)


def highpass(x, cutoff, order=2):
    sos = signal.butter(order, cutoff, "high", fs=SR, output="sos")
    return signal.sosfilt(sos, x)


def bandpass(x, lo, hi, order=2):
    sos = signal.butter(order, [lo, hi], "band", fs=SR, output="sos")
    return signal.sosfilt(sos, x)


def saw(f, t, phase=0.0):
    return 2 * ((f * t + phase) % 1) - 1


# ---------------------------------------------------------------- instruments

def pad(freqs, dur, bright=1800, gain=0.12):
    t = tt(dur + 1.5)
    x = np.zeros_like(t)
    for f in freqs:
        for det in (-0.006, 0.0, 0.0065):
            x += saw(f * (1 + det), t, rng.uniform())
    x = lowpass(x / (len(freqs) * 3), bright, 2)
    lfo = 1 + 0.15 * np.sin(2 * np.pi * 0.25 * t)
    return x * env_adsr(len(t), 0.8, 0.5, 0.85, 1.4, dur - 1.3 if dur > 1.3 else 0) * gain * lfo


def pluck(f, dur=1.6, gain=0.18, bright=1.0):
    """Celesta-ish pluck: a few harmonics with fast decays."""
    t = tt(dur)
    x = np.zeros_like(t)
    for k, (amp, dec) in enumerate([(1.0, 2.2), (0.45, 3.5), (0.22, 5.0), (0.12, 7.0), (0.05, 9.0)]):
        x += amp * bright ** k * np.sin(2 * np.pi * f * (k + 1) * t) * np.exp(-dec * t)
    x += 0.3 * np.sin(2 * np.pi * f * 4.01 * t) * np.exp(-14 * t)
    return x * np.minimum(1, t / 0.003) * gain


def bass(f, dur, gain=0.28):
    t = tt(dur + 0.2)
    x = np.sin(2 * np.pi * f * t) + 0.35 * lowpass(saw(f, t), 400)
    return x * env_adsr(len(t), 0.01, 0.2, 0.7, 0.15) * gain


def heartbeat(gain=0.9):
    """lub-dub: two pitched thumps."""
    def thump(f0, f1, dur, g):
        t = tt(dur)
        f = f1 + (f0 - f1) * np.exp(-t * 28)
        ph = 2 * np.pi * np.cumsum(f) / SR
        return np.sin(ph) * np.exp(-t * 11) * g * np.minimum(1, t / 0.002)
    lub = thump(115, 44, 0.45, 1.0)
    dub = thump(135, 52, 0.4, 0.7)
    out = np.zeros(int(0.7 * SR))
    out[:len(lub)] += lub
    o = int(0.24 * SR)
    out[o:o + len(dub)] += dub[:len(out) - o]
    return np.tanh(out * 1.6) * gain


def kick(gain=0.8):
    t = tt(0.5)
    f = 45 + 120 * np.exp(-t * 35)
    return np.tanh(np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 7) * 2) * gain


def snare(gain=0.35):
    t = tt(0.35)
    n = bandpass(rng.standard_normal(len(t)), 900, 7000) * np.exp(-t * 18)
    tone = np.sin(2 * np.pi * 190 * t) * np.exp(-t * 25)
    return (n * 0.9 + tone * 0.5) * gain


def hat(gain=0.08, dur=0.06):
    t = tt(dur)
    return highpass(rng.standard_normal(len(t)), 7000) * np.exp(-t * 60) * gain


def impact(gain=1.0, length=3.5):
    t = tt(length)
    f = 32 + 60 * np.exp(-t * 6)
    sub = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 1.3)
    noise = lowpass(rng.standard_normal(len(t)), 2500) * np.exp(-t * 4) * 0.5
    crack = highpass(rng.standard_normal(len(t)), 2000) * np.exp(-t * 30) * 0.4
    return np.tanh((sub + noise + crack) * 1.4) * gain


def riser(dur, gain=0.25):
    t = tt(dur)
    u = t / dur
    n = rng.standard_normal(len(t))
    # sweep: blend of band-passed noise slices with rising centre
    out = np.zeros_like(t)
    seg = int(0.05 * SR)
    for i in range(0, len(t), seg):
        c = 300 + 6000 * u[i] ** 2
        out[i:i + seg] = bandpass(n[i:i + seg + 2000], c * 0.7, min(c * 1.4, 20000))[:len(out[i:i + seg])]
    tone = saw(110 * 2 ** (u * 2), t) * 0.15
    return (out + lowpass(tone, 3000)) * u ** 2 * gain


def whoosh(dur=0.7, gain=0.2):
    t = tt(dur)
    u = t / dur
    n = rng.standard_normal(len(t))
    out = lowpass(n, 2500) * np.sin(np.pi * u) ** 2
    return highpass(out, 200) * gain


def crunch(gain=0.5):
    """Block break: a few gritty noise grains."""
    out = np.zeros(int(0.5 * SR))
    for k in range(5):
        t = tt(0.09)
        g = bandpass(rng.standard_normal(len(t)), 300 + 300 * k, 3500) * np.exp(-t * 45)
        o = int(k * 0.045 * SR)
        out[o:o + len(t)] += g * (1 - k * 0.12)
    return np.tanh(out * 2) * gain


def tick(gain=0.25):
    t = tt(0.05)
    return (np.sin(2 * np.pi * 2400 * t) * np.exp(-t * 160) + highpass(rng.standard_normal(len(t)), 4000) * np.exp(-t * 300) * 0.5) * gain


def chime(freqs, gain=0.15):
    t = tt(3.0)
    x = np.zeros_like(t)
    for f in freqs:
        for k, (r, a) in enumerate([(1, 1.0), (2.76, 0.4), (5.4, 0.2)]):
            x += a * np.sin(2 * np.pi * f * r * t) * np.exp(-t * (1.2 + k * 1.5))
    return x * gain / len(freqs)


def blip(gain=0.12):
    """GUI click."""
    t = tt(0.06)
    return np.sin(2 * np.pi * 1300 * t) * np.exp(-t * 90) * gain


# ---------------------------------------------------------------- arrangement

class Track:
    def __init__(self, total):
        self.n = int((total + 4) * SR)
        self.buses = {k: np.zeros((self.n, 2)) for k in ("music", "drums", "sfx", "vo")}

    def add(self, bus, t, x, gain=1.0, pan=0.0):
        i = int(t * SR)
        if i >= self.n or i + len(x) <= 0:
            return
        if i < 0:
            x, i = x[-i:], 0
        x = x[:self.n - i]
        l, r = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
        self.buses[bus][i:i + len(x), 0] += x * gain * l * 1.414
        self.buses[bus][i:i + len(x), 1] += x * gain * r * 1.414


def reverb(x, seconds=2.8, wet=0.3, seed=0):
    r = np.random.default_rng(seed)
    t = tt(seconds)
    out = np.zeros_like(x)
    for ch in range(2):
        ir = r.standard_normal(len(t)) * np.exp(-t * 6.9 / seconds)
        ir = lowpass(ir, 5000)
        ir /= np.sqrt(np.sum(ir ** 2))
        out[:, ch] = signal.fftconvolve(x[:, ch], ir)[:len(x)]
    return x * (1 - wet) + out * wet * 1.6


CHORDS = {  # D minor: i - VI - III - VII
    "Dm": (["D3", "A3", "D4", "F4", "A4", "E5"], "D2"),
    "Bb": (["Bb2", "F3", "Bb3", "D4", "F4", "C5"], "Bb1"),
    "F": (["F2", "C3", "F3", "A3", "C4", "G4"], "F2"),
    "C": (["C3", "G3", "C4", "E4", "G4", "D5"], "C2"),
}
PROG = ["Dm", "Bb", "F", "C"]
BEAT = 0.6           # 100 BPM
BAR = 4 * BEAT
MELODY = [  # finale lead, (beat offset, note, beats)
    (0, "A4", 1.5), (1.5, "G4", 0.5), (2, "F4", 1), (3, "E4", 1),
    (4, "D4", 1), (5, "F4", 1), (6, "A4", 2),
    (8, "C5", 1), (9, "Bb4", 0.5), (9.5, "A4", 1.5), (11, "G4", 0.5), (11.5, "F4", 0.5),
    (12, "E4", 2), (14, "G4", 1), (15, "A4", 1),
]


def compose(tl, tr):
    c = {x["name"]: x for x in tl["clips"]}
    ev = tl["events"]
    total = tl["total"]

    # --- transitions: whooshes, the crack, the punch
    for x in tl["clips"]:
        if not x["out"]:
            continue
        name, d = x["out"]
        t0 = x["end"] - d
        if name == "crack":
            for k in range(4):
                tr.add("sfx", t0 + k * d * 0.12, crunch(0.25 + 0.05 * k), pan=rng.uniform(-0.3, 0.3))
            tr.add("sfx", t0 + d * 0.5, crunch(0.7))
            tr.add("sfx", t0 + d * 0.5, impact(0.55, 2.5))
        elif name == "punch":
            tr.add("sfx", t0 + d * 0.5 - 0.02, heartbeat(1.0))
            tr.add("sfx", t0 + d * 0.5, impact(0.35, 2.0))
        elif name == "dirt":
            tr.add("sfx", t0, whoosh(0.6, 0.25))
            tr.add("sfx", t0 + d * 0.7, whoosh(0.6, 0.25))
        elif name == "fade":
            pass
        else:
            tr.add("sfx", t0, whoosh(d + 0.2, 0.22), pan=-0.2)
        if name in ("block", "chunks"):
            for k in range(8):
                tr.add("sfx", t0 + d * (0.1 + k * 0.1), blip(0.05), pan=rng.uniform(-0.6, 0.6))

    # --- intro: heartbeats in the dark, low drone
    ov = c["overview"]
    for k in range(4):
        tr.add("drums", 0.35 + k * 1.0, heartbeat(0.75 + 0.05 * k))
    drone = pad([hz("D2"), hz("A2")], ov["start"] + 1.0, bright=500, gain=0.18)
    tr.add("music", 0.0, drone * np.minimum(1, tt(len(drone) / SR) / 2.5))

    # --- overview: calm, wide pads and sparse plucks
    t = ov["start"] + 0.65
    logo = ev["logo"]
    bar = 0
    while t < logo + 1.7:
        ch = PROG[bar % 4]
        notes, b = CHORDS[ch]
        tr.add("music", t, pad([hz(n) for n in notes[:4]], BAR + 0.2, bright=1400, gain=0.16))
        tr.add("music", t, bass(hz(b), BAR * 0.95, 0.18))
        for k in range(4):
            n = notes[2 + (k * 3 + bar) % 4]
            tr.add("music", t + k * BEAT + rng.uniform(0, 0.04), pluck(hz(n) * 2, 2.0, 0.07), pan=rng.uniform(-0.5, 0.5))
        t += BAR
        bar += 1

    # --- logo: riser and the big hit, heartbeat pulses with the logo
    tr.add("sfx", logo + 1.7 - 2.6, riser(2.6, 0.3))
    hit = logo + 1.7
    tr.add("sfx", hit, impact(1.0, 4.0))
    tr.add("music", hit, pad([hz(n) for n in ["D2", "A2", "D3", "F3", "A3", "D4"]], 3.0, bright=2500, gain=0.2))
    for k in range(4):
        tr.add("drums", logo + 2.2 + k * 0.75 - 0.02, heartbeat(0.55))

    # --- groove from the HUD on: heartbeat kick, arp, pads, bass
    g0 = c["hud"]["start"] + 0.3
    calm0, calm1 = c["calmdoor"]["start"] + 0.6, ev["door_open"]
    bridge0, bridge1 = c["bridge"]["start"], ev["bridge_open"]
    fin = c["finale"]
    end = c["end"]
    t = g0
    bar = 0
    while t < fin["start"] + 0.2:
        ch = PROG[bar % 4]
        notes, b = CHORDS[ch]
        calm = calm0 <= t < calm1
        tense = bridge0 <= t < bridge1
        intensity = 0.6 if t < c["states"]["start"] else (0.8 if t < c["heartbeat"]["start"] else 1.0)
        if calm:
            tr.add("music", t, pad([hz(n) for n in notes[:4]], BAR + 0.2, bright=900, gain=0.14))
            tr.add("music", t, pluck(hz(notes[4]) * 2, 2.4, 0.05))
        elif tense:
            tr.add("music", t, pad([hz("D3"), hz("A3"), hz("Eb4")], BAR + 0.2, bright=1200, gain=0.12))
            tr.add("music", t, bass(hz("D2"), BAR, 0.2))
            for k in range(16):
                tr.add("music", t + k * BEAT / 4, pluck(hz("D5") if k % 4 else hz("A5"), 0.3, 0.035), pan=0.3 if k % 2 else -0.3)
        else:
            tr.add("music", t, pad([hz(n) for n in notes[:5]], BAR + 0.2, bright=2000, gain=0.13))
            for k in range(4):
                tr.add("music", t + k * BEAT, bass(hz(b) * (2 if k == 3 else 1), BEAT * 0.9, 0.22))
            arp = [notes[2], notes[3], notes[4], notes[3], notes[5], notes[4], notes[3], notes[4]]
            for k in range(8):
                tr.add("music", t + k * BEAT / 2, pluck(hz(arp[k]), 0.9, 0.06 * intensity, bright=0.8), pan=-0.4 if k % 2 else 0.4)
        # drums
        if not calm:
            for k in range(4):
                if k in (0, 2) and not tense:
                    tr.add("drums", t + k * BEAT - 0.01, heartbeat(0.55 * intensity))
                if tense and k == 0:
                    tr.add("drums", t, kick(0.5))
                if intensity >= 1.0 and not tense:
                    tr.add("drums", t + k * BEAT + BEAT / 2, hat(0.05), pan=0.3)
                    if k in (1, 3):
                        tr.add("drums", t + k * BEAT, snare(0.12))
        t += BAR
        bar += 1

    # calm door: breath-like noise swell and the chime when it opens
    tr.add("sfx", calm0 + 2.5, lowpass(rng.standard_normal(int(3 * SR)), 600) * np.sin(np.pi * tt(3.0) / 3.0) ** 2 * 0.06)
    tr.add("sfx", calm1, chime([hz("D5"), hz("F#5"), hz("A5")], 0.25))
    tr.add("sfx", calm1 + 0.3, chime([hz("D6")], 0.1))
    # bridge: lamp click, countdown ticks, riser, the hit
    tr.add("sfx", ev["bridge_lamp"], impact(0.3, 1.5))
    for k in range(5):
        tr.add("sfx", ev["bridge_open"] - 5 + k, tick(0.3 + 0.05 * k))
    tr.add("sfx", bridge1 - 2.2, riser(2.2, 0.28))
    tr.add("sfx", bridge1, impact(0.9, 3.5))
    # states: a click on each change
    for s in ev["states"][1:]:
        tr.add("sfx", s, blip(0.15))

    # --- finale: big
    f0 = fin["start"]
    tr.add("sfx", f0 + 0.2, impact(0.6, 3.0))
    t = f0
    bar = 0
    words = [3.2, 4.1, 5.0, 6.0]
    while t < end["start"] + 0.5:
        ch = PROG[bar % 4]
        notes, b = CHORDS[ch]
        tr.add("music", t, pad([hz(n) for n in notes], BAR + 0.2, bright=3200, gain=0.16))
        for k in range(4):
            tr.add("music", t + k * BEAT, bass(hz(b), BEAT * 0.9, 0.26))
            tr.add("drums", t + k * BEAT, kick(0.55))
            tr.add("drums", t + k * BEAT + BEAT / 2, hat(0.06))
            if k in (1, 3):
                tr.add("drums", t + k * BEAT, snare(0.2))
        t += BAR
        bar += 1
    for beat, note, beats in MELODY:
        for rep in (0, 16):
            at = f0 + 8 * BEAT + (beat + rep) * BEAT
            if at < end["start"]:
                tr.add("music", at, pad([hz(note)], beats * BEAT * 0.9, bright=4000, gain=0.1), pan=0.1)
                tr.add("music", at, pluck(hz(note) * 2, 1.2, 0.08))
    for w in words:
        tr.add("sfx", f0 + w, impact(0.45, 1.6))
    tr.add("sfx", f0 + 8.0 - 1.8, riser(1.8, 0.25))
    tr.add("sfx", f0 + 8.0, impact(1.0, 4.0))

    # --- end card: logo hit, last heartbeats, silence
    e0 = end["start"]
    tr.add("sfx", e0 + 1.0, impact(0.8, 4.5))
    tr.add("music", e0 + 1.0, pad([hz(n) for n in ["D2", "A2", "D3", "F3", "A3", "E4"]], 6.0, bright=1500, gain=0.18))
    for k in range(7):
        g = 0.6 * (1 - k / 8)
        tr.add("drums", e0 + 2.0 + k * 0.85 - 0.02, heartbeat(g))


def load_vo(lang, tl):
    c = {x["name"]: x for x in tl["clips"]}
    placed = []
    d = os.path.join(OUT, "vo", lang)
    for lid, clip, at, en, de in LINES:
        path = os.path.join(d, lid + ".mp3")
        if not os.path.exists(path):
            continue
        raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", path, "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"],
                             capture_output=True, check=True).stdout
        x = np.frombuffer(raw, np.float32).astype(np.float64)
        # trim leading silence so the line starts on its cue
        nz = np.where(np.abs(x) > 0.01)[0]
        if len(nz):
            x = x[max(0, nz[0] - int(0.03 * SR)):nz[-1] + int(0.15 * SR)]
        placed.append((lid, c[clip]["start"] + at, x))
    return placed


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--lang", default="en")
    ap.add_argument("--no-vo", action="store_true")
    args = ap.parse_args()
    tl = json.load(open(os.path.join(OUT, "timeline.json")))
    total = tl["total"]
    tr = Track(total)
    compose(tl, tr)

    vo = [] if args.no_vo else load_vo(args.lang, tl)
    for i, (lid, t, x) in enumerate(vo):
        end = t + len(x) / SR
        if i + 1 < len(vo) and end > vo[i + 1][1] - 0.1:
            print(f"warning: {lid} ({len(x) / SR:.2f} s) runs into the next line by {end - vo[i + 1][1]:.2f} s")
        tr.add("vo", t, x, 1.0)

    music = reverb(tr.buses["music"], 3.2, 0.35, 1)
    drums = reverb(tr.buses["drums"], 1.2, 0.12, 2)
    sfx = reverb(tr.buses["sfx"], 2.0, 0.2, 3)
    voice = tr.buses["vo"]

    # duck music under the voice
    env = np.abs(voice[:, 0])
    env = lowpass(env, 6, 1)
    env = np.convolve(env, np.ones(int(0.25 * SR)) / int(0.25 * SR), mode="same")
    duck = 1 - 0.62 * np.clip(env / 0.03, 0, 1)
    bed = (music + drums * 0.9) * duck[:, None] + sfx * (0.6 + 0.4 * duck[:, None])
    mixed = bed * 0.75 + voice * 2.1

    n = int(total * SR)
    mixed = mixed[:n]
    fade = int(0.8 * SR)
    mixed[-fade:] *= np.linspace(1, 0, fade)[:, None]
    peak = np.max(np.abs(mixed))
    mixed = np.tanh(mixed / peak * 1.4) / np.tanh(1.4) * 0.92
    wav = os.path.join(OUT, f"audio-{args.lang}.wav")
    from scipy.io import wavfile
    wavfile.write(wav, SR, (mixed * 32767).astype(np.int16))
    print("wrote", wav, f"({len(vo)} voice lines)")

    video = os.path.join(OUT, f"video-{args.lang}.mp4")
    name = "HypeBlock-Trailer" + ("" if args.lang == "en" else "-" + args.lang) + ".mp4"
    final = os.path.join(OUT, name)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", video, "-i", wav, "-map", "0:v", "-map", "1:a",
                    "-c:v", "copy", "-c:a", "aac", "-b:a", "256k", "-shortest", "-movflags", "+faststart", final], check=True)
    print("wrote", final)


if __name__ == "__main__":
    main()
