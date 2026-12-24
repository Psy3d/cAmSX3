"""cAmSX3 boot sounds, second set: ten stings around one four-note signature, all original (numpy only).

    python -I boot_sounds.py <out_dir> [name ...]

The signature is degrees 5-1-2-5 of each sting's key: three notes and a landing. It follows CamBootSplash:
0.35 s wordmark rises | 0.60 | 0.85 the red bar starts | 1.45 the bar is complete | 2.55-2.9 fade.
Instruments come from ../menu_music/menu_tracks.py, so the stings sit with the menu music that follows.
Writes 32 kHz stereo 16-bit WAVs, 3.4 s, ready for res/raw. The app ships only `signature` of these (user, 2026-12-25).
"""
import os, sys, wave
import numpy as np

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "menu_music"))
from menu_tracks import SR, TAU, KIT, hz, tt, shape, filtered, note, keys, fm_bell, slap, deep, pulse, lead, flute, felt, reverb_of, strings  # noqa: E402

LEN = 3.4
N = int(LEN * SR)
T1, T2, T3, LAND = 0.35, 0.60, 0.85, 1.45
OUT_SR = 32000


class Sting:
    def __init__(self):
        self.dry = np.zeros((2, N)); self.wet = np.zeros((2, N))

    def add(self, x, at, gain=1.0, pan=0.0, rev=0.25):
        """x: mono, or (2, n) stereo. pan -1..1."""
        i = int(at * SR)
        if x.ndim == 1:
            a = (pan + 1) * np.pi / 4
            x = np.stack([x * np.cos(a), x * np.sin(a)])
        x = x[:, :N - i] * gain
        self.dry[:, i:i + x.shape[1]] += x
        self.wet[:, i:i + x.shape[1]] += x * rev
        return self

    def mix(self, secs=2.0, damp=6000, drive=1.0, fade_from=2.5):
        y = np.stack([self.dry[c] + reverb_of(self.wet[c], secs, 40 + c, damp) for c in (0, 1)])
        y = np.stack([filtered(c, 30) + 0.8 * filtered(c, 2500) for c in y])  # and some air on top
        # Same loudness for all: the loudest 400 ms, with the bass counted less, as ears do.
        k = np.stack([filtered(c, 150) for c in y])
        w = int(0.4 * SR); p = np.convolve((k ** 2).mean(0), np.ones(w) / w, "valid")
        y *= 0.17 / np.sqrt(p.max())
        y = np.tanh(y * 1.2 * drive) / (1.2 * drive)
        y *= min(1.0, 0.80 / np.abs(y).max())
        m = np.ones(N); f = int(fade_from * SR)
        m[f:] = np.cos(np.linspace(0, np.pi / 2, N - f)) ** 1.4
        m[:200] *= np.linspace(0, 1, 200)
        return y * m


# ---- sounds

def rng(seed): return np.random.default_rng(seed)


def supersaw(names, d, a=0.01, r=0.9, bright=(900, 6000), seed=1):
    """Seven detuned saws a note, stereo, the filter opening from bright[0] to bright[1] over the note."""
    rs = rng(seed); n = int((d + r) * SR); t = tt(n); out = np.zeros((2, n))
    for m in names.split():
        f = hz(note(m))
        for v in range(7):
            fv = f * 2 ** ((v - 3) * 5.5 / 1200); ph = rs.random() * TAU
            x = sum(np.sin(k * (TAU * fv * t + ph)) / k for k in range(1, 40) if fv * k < 12000)
            p = (v / 3 - 1) * 0.85 * (-1) ** v
            out[0] += x * np.cos((p + 1) * np.pi / 4); out[1] += x * np.sin((p + 1) * np.pi / 4)
    lo = np.stack([filtered(c, None, bright[0]) for c in out]); hi = np.stack([filtered(c, None, bright[1]) for c in out])
    o = np.clip(t / max(d * 0.6, 0.01), 0, 1) ** 1.3 if a > 0.1 else np.exp(-t * 1.6)
    return (lo * (1 - o) + hi * o) / 7 * shape(n, a, r)


def riser(d, lo=400, hi=9000, seed=3):
    """Air that climbs, left and right a little apart."""
    n = int(d * SR); u = np.linspace(0, 1, n); out = np.zeros((2, n)); cs = np.geomspace(lo, hi, 7)
    for c in (0, 1):
        x = rng(seed + c).standard_normal(n)
        for j, f in enumerate(cs):
            b = filtered(x, f * 0.7, f * 1.4); b /= np.sqrt((b ** 2).mean())
            out[c] += b * np.exp(-((u * 6 - j) / 0.8) ** 2)
    return out * u ** 1.6 * shape(n, 0.02, 0.03) * 0.3


def boom(f=46, top=150, decay=2.6, d=1.6):
    n = int(d * SR); t = tt(n)
    x = np.sin(TAU * (f * t + (top - f) / 26 * (1 - np.exp(-t * 26)))) * np.exp(-t * decay)
    x[:260] += 0.3 * rng(8).standard_normal(260) * np.linspace(1, 0, 260)
    return np.tanh(1.5 * x) * shape(n, 0.001, 0.3)


def crash(d=1.9, seed=5, decay=2.4):
    n = int(d * SR); t = tt(n)
    x = np.stack([filtered(rng(seed + c).standard_normal(n), 3000, 12000) for c in (0, 1)])
    return x / np.abs(x).max() * np.exp(-t * decay) * shape(n, 0.001, 0.3)


def coin(f=1.0, decay=7.0, seed=2):
    """A struck coin: partials that do not line up."""
    n = int(0.9 * SR); t = tt(n); r = rng(seed); x = np.zeros(n)
    for k, (p, a) in enumerate(((3150, 0.7), (4730, 1.0), (4790, 0.6), (7420, 0.55), (10350, 0.3), (12900, 0.15))):
        x += a * np.sin(TAU * p * f * t + r.random() * 6) * np.exp(-t * decay * (1 + 0.35 * k))
    x[:90] += r.standard_normal(90) * np.linspace(1, 0, 90)
    return x / 3 * shape(n, 0.0005, 0.1)


def clunk(f=95, seed=4):
    """A relay or a coin mech: a dull knock with a click on it."""
    n = int(0.16 * SR); t = tt(n); x = rng(seed).standard_normal(n)
    return (np.sin(TAU * f * t) * np.exp(-t * 38) + 0.5 * filtered(x, 1200, 5200) * np.exp(-t * 170) + 0.35 * np.sin(TAU * f * 4.3 * t) * np.exp(-t * 60)) * shape(n, 0.0005, 0.03)


def taiko(f=62, d=1.1, seed=6):
    n = int(d * SR); t = tt(n)
    x = np.sin(TAU * (f * t + f * 0.9 / 18 * (1 - np.exp(-t * 18)))) * np.exp(-t * 4.2) + 0.4 * np.sin(TAU * f * 1.59 * t) * np.exp(-t * 9)
    return np.tanh(1.7 * (x + 0.5 * filtered(rng(seed).standard_normal(n), 300, 2600) * np.exp(-t * 45))) * shape(n, 0.001, 0.2)


def gong(f=98, d=2.0):
    n = int(d * SR); t = tt(n); r = rng(12); x = np.zeros(n)
    for k, p in enumerate((1, 1.48, 1.93, 2.41, 2.97, 3.62, 4.37, 5.29, 6.4, 7.7)):
        x += np.sin(TAU * f * p * t + r.random() * 6) * np.exp(-t * (0.7 + 0.22 * k)) * (1 - np.exp(-t * 60 / (1 + k * 1.6))) / (1 + 0.28 * k)
    return x / 3 * shape(n, 0.002, 0.4)


def guitar(names, d, gain=9.0, seed=9):
    """Plucked strings into an overdriven amp: two takes, one a side."""
    out = []; n = int(d * SR)
    for side in (0, 1):
        r = rng(seed + side); x = np.zeros(n)
        for m in names.split():
            f = hz(note(m)) * (1.0015 if side else 0.9985); t = tt(n)
            pick = 0.17 + 0.03 * side
            for k in range(1, 30):
                if f * k > 6500: break
                x += np.sin(np.pi * k * pick) / k * np.sin(TAU * f * k * (1 + 0.00006 * k * k) * t + r.random()) * np.exp(-t * (0.7 + 0.16 * k))
        y = np.tanh(gain * filtered(x, 90, 5000)); out.append(filtered(filtered(y, 85, 4200), None, 5200))
    return np.stack(out) * shape(n, 0.002, 0.35)


def glide(m0, m1, d, slide=0.09):
    """A mono synth lead that slides into its note."""
    n = int((d + 0.35) * SR); t = tt(n); m = m1 + (m0 - m1) * np.exp(-t / slide)
    f = 440 * 2 ** ((m - 69) / 12) * (1 + 0.006 * np.clip(t - 0.3, 0, 0.5) * np.sin(TAU * 5.4 * t)); ph = TAU * np.cumsum(f) / SR
    x = sum(np.sin(k * ph) / k for k in range(1, 18) if hz(max(m0, m1)) * k < 11000)
    return filtered(x, None, 4200) * shape(n, 0.006, 0.35)


def motif(s, inst, names, gain, times=(T1, T2, T3, LAND), last=1.4, rev=0.45, pans=(-0.25, 0.2, -0.1, 0.0), accent=1.25):
    """The signature: three notes and the landing."""
    for i, (nm, at) in enumerate(zip(names.split(), times)):
        d = last if i == 3 else (times[i + 1] - at) * 1.1
        s.add(inst(note(nm), round(d, 3)), at, gain * (accent if i == 3 else 1), pans[i], rev)


def arp(s, inst, names, start, end, gain, d=0.18, rev=0.4, width=0.7, grow=0.5):
    ns = names.split()
    for i, nm in enumerate(ns):
        u = i / max(1, len(ns) - 1)
        s.add(inst(note(nm), d), start + (end - start) * i / len(ns), gain * (1 - grow + grow * u), width * (-1) ** i, rev)


def roll(s, names, at, gain, inst, d=1.6, strum=0.012, spread=0.6, rev=0.35):
    ns = names.split()
    for i, nm in enumerate(ns):
        s.add(inst(note(nm), d), at + i * strum, gain, (i / max(1, len(ns) - 1) * 2 - 1) * spread, rev)


# ---- the ten

def signature():
    """The main one: the signature in the clear, a synth-brass swell, and a deep hit as the bar completes. C."""
    s = Sting()
    s.add(supersaw("C3 G3 D4", 1.25, a=0.9, r=0.15, bright=(350, 2600)), 0.1, 0.16, rev=0.4)
    motif(s, fm_bell, "G4 C5 D5 G5", 0.20); motif(s, lambda m, d: felt(m, d, 0.9), "G4 C5 D5 G5", 0.24)
    s.add(riser(0.6, 500, 8000), T3, 0.13, rev=0.3)
    s.add(boom(49, 160), LAND, 0.52, rev=0.12)
    s.add(supersaw("C3 G3 C4 E4 G4 D5", 0.9, a=0.012, r=1.0, bright=(1100, 5200)), LAND, 0.17, rev=0.4)
    s.add(crash(), LAND, 0.09, rev=0.3)
    arp(s, fm_bell, "G5 C6 D6 G6", LAND + 0.12, LAND + 0.72, 0.045, 0.5, 0.7, grow=0.0)
    return s.mix(2.3, 7000)


def coin_up():
    """A coin goes in: it drops, rattles down the chute, the mech clicks, and the game wakes in chip sound. D."""
    s = Sting()
    for at, f, g, p in ((0.02, 1.0, 0.30, -0.5), (0.13, 1.06, 0.17, -0.2), (0.205, 0.97, 0.12, 0.1), (0.255, 1.1, 0.08, 0.3)):
        s.add(coin(f, 9), at, g, p, 0.15)
    s.add(clunk(110), T1 - 0.02, 0.5, 0.2, 0.1); s.add(clunk(80, 7), T1 + 0.05, 0.35, 0.25, 0.1)
    chip = lambda m, d: pulse(m, d, 0.25, 0.5, 1.4)
    motif(s, chip, "A4 D5 E5 A5", 0.20, last=1.1, rev=0.2)
    arp(s, lambda m, d: pulse(m, d, 0.125, 0, 9), "D4 F#4 A4 D5 E5 F#5 A5 D6 E6 F#6", T3, LAND, 0.10, 0.10, 0.15)
    for i, b in enumerate(("D2", "D2", "A2", "D3")): s.add(slap(note(b), 0.13), T2 + i * 0.2125, 0.22, 0, 0.05)
    s.add(KIT['k'], LAND, 0.55, 0, 0.05); s.add(KIT['c'], LAND, 0.20, 0, 0.3); s.add(crash(1.2, 5, 4), LAND, 0.07)
    roll(s, "D3 A3 D4 F#4 A4 E5", LAND, 0.085, lambda m, d: pulse(m, d, 0.5, 0.4, 1.7), 1.3, 0.0, 0.7, 0.3)
    s.add(slap(note("D2"), 1.0), LAND, 0.30, 0, 0.05)
    s.add(coin(1.0, 4), LAND + 0.55, 0.07, 0.4, 0.6)
    return s.mix(1.1, 7000)


def crt():
    """The monitor comes on: a degauss thump, hum and static, then the picture settles into a clear chord. F."""
    s = Sting(); n = int(1.5 * SR); t = tt(n)
    thump = np.sin(TAU * 50 * t + 2.2 * np.sin(TAU * 100 * t)) * np.exp(-t * 5.5) * (1 + 0.5 * np.sin(TAU * 12 * t))
    s.add(thump * shape(n, 0.004, 0.3), 0.0, 0.42, 0, 0.15); s.add(clunk(120), 0.0, 0.45, 0, 0.1)
    whine = np.sin(TAU * np.cumsum(500 + 6200 * (1 - np.exp(-t * 3.2))) / SR) * np.exp(-t * 2.6)
    s.add(whine * shape(n, 0.05, 0.4), 0.03, 0.022, 0.3, 0.3)
    for c, p in ((1, -0.8), (2, 0.8)):
        x = filtered(rng(30 + c).standard_normal(n), 1800, 9000); x *= (rng(33 + c).random(n // 400 + 1) ** 3).repeat(400)[:n]
        s.add(x / np.abs(x).max() * np.exp(-t * 2.4) * shape(n, 0.01, 0.4), 0.04, 0.17, p, 0.1)
    motif(s, fm_bell, "C5 F5 G5 C6", 0.14, rev=0.6); motif(s, lambda m, d: flute(m, d, 0.03), "C5 F5 G5 C6", 0.11, rev=0.6)
    s.add(strings([note(x) for x in "F3 C4 G4 A4 C5".split()], 1.9, 5, a=1.0, r=0.9), T2, 0.16, rev=0.5)
    s.add(deep(note("F1"), 1.3), LAND, 0.28, 0, 0.1)
    roll(s, "F3 C4 E4 G4 A4 C5", LAND, 0.10, keys, 1.6, 0.02, 0.6, 0.5)
    return s.mix(2.6, 6500)


def neon():
    """Neon tubes flicker and catch, one by one, and an eighties night opens up. A minor to F."""
    s = Sting(); n = int(1.5 * SR); t = tt(n)
    buzz = sum(np.sin(TAU * 120 * k * t) / k ** 0.8 for k in range(1, 26)); buzz = filtered(buzz, 300, 5000); buzz /= np.abs(buzz).max()
    gate = np.zeros(n)
    for a, b, g in ((0.04, 0.09, 1), (0.14, 0.17, 0.7), (0.25, 0.29, 0.9), (0.35, 0.44, 1), (0.60, 0.66, 0.9), (0.85, 1.45, 0.45)): gate[int(a * SR):int(b * SR)] = g
    gate = np.convolve(gate, np.ones(60) / 60, "same")
    s.add(buzz * gate, 0, 0.11, -0.2, 0.2)
    for at, p in ((0.04, -0.6), (0.14, 0.4), (0.25, -0.3), (T1, 0.5), (T2, -0.5), (T3, 0.2)): s.add(coin(0.55, 40, 3), at, 0.16, p, 0.4)
    motif(s, lambda m, d: glide(m - 2, m, d, 0.03), "E4 A4 B4 E5", 0.10, rev=0.45)
    for i in range(5): s.add(slap(note("A1"), 0.11), T3 + i * 0.12, 0.22, 0, 0.04)
    s.add(riser(0.6, 700, 9000, 9), T3, 0.10)
    toms = lambda f: np.sin(TAU * (f * tt(9000) + f / 20 * (1 - np.exp(-tt(9000) * 20)))) * np.exp(-tt(9000) * 11)
    for i, (f, p) in enumerate(((210, -0.6), (165, 0.0), (125, 0.6))): s.add(toms(f), 1.21 + i * 0.08, 0.36, p, 0.5)
    s.add(KIT['k'], LAND, 0.6, 0, 0.05); sn = KIT['s']; s.add(np.concatenate([sn, np.zeros(4000)]), LAND, 0.34, 0, 1.3)
    s.add(supersaw("F2 C3 A3 C4 E4 G4", 1.0, a=0.008, r=0.9, bright=(1000, 5500), seed=4), LAND, 0.17, rev=0.35)
    arp(s, lambda m, d: pulse(m, d, 0.3, 0, 7), "A4 C5 E5 G5 A5 C6 E6 G6", LAND + 0.12, LAND + 1.08, 0.055, 0.12, 0.6, grow=-0.6)
    return s.mix(1.7, 6500)


def after_hours():
    """The smooth one, from the same club as the menu track: electric piano, a finger snap, a flute. D minor 9."""
    s = Sting(); n = int(LEN * SR)
    x = filtered(rng(50).standard_normal(n), 800, 5000); s.add(x / np.abs(x).max(), 0, 0.012, 0, 0)
    for i in rng(51).integers(0, n - 3000, 16): s.add(filtered(np.r_[1.0, np.zeros(400)], 700, 6000), i / SR, 0.35, rng(int(i)).uniform(-0.6, 0.6), 0)
    motif(s, lambda m, d: keys(m, d, 0.8), "A4 D5 E5 A5", 0.24, times=(T1, T2, T3 + 0.04, LAND), rev=0.35)
    roll(s, "G2 F3 B3 E4", T3, 0.10, lambda m, d: keys(m, d, 0.6), 0.5, 0.012)
    for at in (T2, LAND + 0.5): s.add(filtered(KIT['c'], None, 5000), at, 0.20, 0.15, 0.5)
    s.add(filtered(KIT['k'], None, 1800), LAND, 0.5, 0, 0.05)
    s.add(deep(note("D2"), 1.2), LAND, 0.30, 0, 0.05)
    roll(s, "D3 A3 C4 E4 F4 A4", LAND, 0.135, lambda m, d: keys(m, d, 0.7), 1.7, 0.028, 0.6, 0.4)
    s.add(flute(note("E5"), 0.9, 0.12), LAND + 0.25, 0.10, 0.3, 0.7)
    for i in range(3): s.add(filtered(KIT['h'], None, 8500), LAND + 0.25 + i * 0.25, 0.10, 0.3, 0.2)
    return s.mix(2.0, 5000)


def marquee():
    """The LED wall lights up column by column, left to right, faster and faster, and shows the name. E."""
    s = Sting(); at, i = 0.04, 0
    scale = [note(x) for x in "E4 F#4 G#4 B4 C#5 E5 F#5 G#5 B5 C#6 E6 F#6 G#6 B6".split()]
    while at < LAND - 0.01:
        u = at / LAND
        s.add(fm_bell(scale[min(int(u * len(scale)), len(scale) - 1)] + (12 if i % 4 == 3 else 0), 0.08), at, 0.035 + 0.06 * u, u * 1.8 - 0.9, 0.35)
        s.add(KIT['r'][:1600], at, 0.05 + 0.04 * u, u * 1.8 - 0.9, 0.1)
        at += 0.085 - 0.048 * u; i += 1
    motif(s, lambda m, d: lead(m, d, 0.01), "B4 E5 F#5 B5", 0.13, last=1.2, rev=0.4)
    s.add(boom(41, 130), LAND, 0.42, 0, 0.1)
    for j, nm in enumerate("E3 B3 E4 G#4 B4 F#5 B5 E6".split()):
        s.add(fm_bell(note(nm), 1.5), LAND, 0.12, j / 3.5 - 1, 0.6)
    s.add(strings([note(x) for x in "E3 B3 F#4 G#4".split()], 1.2, 8, a=0.08, r=0.8), LAND, 0.14, rev=0.5)
    return s.mix(2.2, 8000)


def final_round():
    """Two fighters walk in: war drums, a gong, low strings, one hard hit. D minor."""
    s = Sting()
    s.add(gong(73, 2.4), 0.0, 0.16, 0, 0.5)
    for at, f, g, p in ((T1, 66, 0.55, -0.35), (T2, 66, 0.5, 0.35), (T3, 58, 0.62, 0), (1.0, 84, 0.26, -0.5), (1.1, 84, 0.3, 0.5), (1.2, 78, 0.36, -0.4), (1.28, 78, 0.42, 0.4), (1.36, 72, 0.5, 0)):
        s.add(taiko(f, 0.9, int(f)), at, g, p, 0.35)
    brass = lambda m, d: filtered(sum(np.sin(TAU * hz(m) * k * tt(int((d + .3) * SR)) + 0.3 * k * np.exp(-tt(int((d + .3) * SR)) * 9)) / k ** 0.9 for k in range(1, 16)), None, 2600) * shape(int((d + .3) * SR), 0.03, 0.3)
    motif(s, brass, "A2 D3 E3 A3", 0.22, last=1.0, rev=0.45); motif(s, brass, "A3 D4 E4 A4", 0.13, last=1.0, rev=0.45)
    s.add(riser(0.6, 200, 5000, 14), T3, 0.10)
    s.add(taiko(52, 1.5, 3), LAND, 0.95, 0, 0.35); s.add(boom(37, 120, 2.2), LAND, 0.42)
    s.add(crash(1.9, 6, 2.6), LAND, 0.14, 0, 0.4); s.add(gong(147, 1.9), LAND, 0.13, 0.1, 0.5)
    s.add(strings([note(x) for x in "D3 A3 D4 E4 A4".split()], 1.0, 21, a=0.03, r=0.9), LAND, 0.22, rev=0.5)
    return s.mix(2.4, 5500, drive=1.3)


def night_drive():
    """City lights at speed: a running bass, a lead that slides, wide pads. G minor."""
    s = Sting()
    step = 0.6 / 5  # sixteenths at 125 bpm; the landing is on the grid
    for i in range(12):
        at = LAND - (12 - i) * step
        s.add(slap(note(("G1", "G2", "G1", "Bb1")[i % 4]), 0.09), at, 0.12 + 0.012 * i, 0, 0.05)
        s.add(KIT['h'], at, 0.03 + 0.008 * i, 0.3 * (-1) ** i, 0.1)
        if i % 4 == 0: s.add(KIT['k'], at, 0.30 + 0.02 * i, 0, 0.05)
    prev = note("D4")
    for nm, at, d in (("D5", T1, 0.24), ("G5", T2, 0.24), ("A5", T3, 0.56), ("D6", LAND, 1.0)):
        s.add(glide(prev, note(nm) - 12, d, 0.045), at, 0.13, 0.1, 0.5); prev = note(nm) - 12
    s.add(riser(0.6, 600, 10000, 17), T3, 0.10)
    s.add(KIT['k'], LAND, 0.6, 0, 0.05); s.add(crash(1.9, 11, 2.2), LAND, 0.11, 0, 0.3)
    s.add(slap(note("Eb2"), 1.2), LAND, 0.30, 0, 0.05)
    s.add(supersaw("Eb3 Bb3 D4 F4 G4 D5", 1.0, a=0.01, r=0.9, bright=(1300, 6000), seed=6), LAND, 0.16, rev=0.4)
    for i in range(1, 8): s.add(pulse(note("G5 D6 Bb5 F6 G6 D6 Bb6 G6".split()[i]), 0.09, 0.25, 0, 10), LAND + i * step, 0.075 * 0.8 ** i, 0.7 * (-1) ** i, 0.5)
    return s.mix(1.8, 7000)


def rooftop():
    """The quiet one: rain far off, a felt piano plays the signature, warm strings answer. B flat."""
    s = Sting(); n = int(LEN * SR)
    for c, p in ((1, -0.9), (2, 0.9)):
        x = filtered(rng(70 + c).standard_normal(n), 500, 4200); s.add(x / np.abs(x).max() * shape(n, 0.4, 0.8), 0, 0.035, p, 0.1)
    motif(s, lambda m, d: felt(m, d + 0.5, 0.55), "F4 Bb4 C5 F5", 0.34, rev=0.55, accent=1.1)
    motif(s, lambda m, d: felt(m, d + 0.5, 0.4), "F5 Bb5 C6 F6", 0.10, rev=0.8, accent=1.0)
    s.add(felt(note("Bb2"), 1.0, 0.5), T1, 0.20, -0.2, 0.4); s.add(felt(note("Eb3"), 0.6, 0.5), T3, 0.18, 0.2, 0.4)
    s.add(strings([note(x) for x in "Bb2 F3 D4 F4 A4".split()], 1.9, 31, a=0.9, r=0.9), T3, 0.17, rev=0.6)
    roll(s, "Bb2 F3 C4 D4 A4", LAND, 0.17, lambda m, d: felt(m, d, 0.5), 1.8, 0.045, 0.5, 0.5)
    s.add(deep(note("Bb1"), 1.4), LAND, 0.14, 0, 0.1)
    s.add(flute(note("D5"), 0.8, 0.2), LAND + 0.45, 0.07, 0.35, 0.8)
    return s.mix(3.0, 5000)


def overdrive():
    """Loud: a palm-muted guitar riff, a snare fill, and a power chord with everything on it. E."""
    s = Sting()
    mute = lambda nm: guitar(nm, 0.13, 7) * np.exp(-tt(int(0.13 * SR)) * 16)
    for i in range(9): s.add(mute("E2 B2"), T1 + i * 0.1222, 0.15 + 0.01 * i, 0, 0.08)
    motif(s, lambda m, d: guitar_line(m, d), "B3 E4 F#4 B4", 0.16, last=1.2, rev=0.35)
    for at in (T1, T2 - 0.005, T3): s.add(KIT['k'], at, 0.5, 0, 0.05)
    for i in range(8): s.add(KIT['s'], T3 + 0.12 + i * 0.06, 0.12 + 0.03 * i, -0.4 + 0.1 * i, 0.25)
    s.add(riser(0.45, 800, 9000, 19), 0.0, 0.14)
    s.add(KIT['k'], LAND, 0.65, 0, 0.05); s.add(KIT['s'], LAND, 0.32, 0, 0.5); s.add(crash(1.9, 13, 2.0), LAND, 0.17, 0, 0.3)
    s.add(guitar("E2 B2 E3 B3", 1.9, 10), LAND, 0.23, rev=0.25); s.add(slap(note("E1"), 1.5), LAND, 0.32, 0, 0.05)
    return s.mix(1.3, 6500, drive=1.4)


def guitar_line(m, d):
    """One sung note on the overdriven guitar, mono, with vibrato."""
    n = int((d + 0.25) * SR); t = tt(n); f = hz(m)
    ph = TAU * f * t + 0.16 * np.clip(t - 0.2, 0, 0.6) * f / 30 * np.sin(TAU * 5.6 * t)
    x = np.tanh(5 * sum(np.sin(k * ph) / k ** 1.2 for k in range(1, 9)) * np.exp(-t * 0.5))
    return filtered(x, 200, 3800) * shape(n, 0.004, 0.25)


SOUNDS = dict(signature=signature, coin_up=coin_up, crt=crt, neon=neon, after_hours=after_hours,
              marquee=marquee, final_round=final_round, night_drive=night_drive, rooftop=rooftop, overdrive=overdrive)


def save(path, y):
    m = int(round(N * OUT_SR / SR)); m += m % 2
    z = np.stack([np.fft.irfft(np.fft.rfft(c)[:m // 2 + 1], m) * (m / N) for c in y])
    z[:, -640:] *= np.linspace(1, 0, 640)
    with wave.open(path, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(OUT_SR)
        w.writeframes((np.clip(z.T, -1, 1) * 32767).astype("<i2").tobytes())


if __name__ == "__main__":
    out = sys.argv[1]
    for name in sys.argv[2:] or SOUNDS:
        y = SOUNDS[name]()
        save(os.path.join(out, f"splash_{name}.wav"), y)
        f = np.fft.rfftfreq(N, 1 / SR); P = np.abs(np.fft.rfft(y.mean(0))) ** 2
        bands = [P[(f >= a) & (f < b)].sum() / P.sum() * 100 for a, b in ((20, 120), (120, 500), (500, 2000), (2000, 6000), (6000, 16000))]
        lv = [np.sqrt((y[:, int(a * SR):int(b * SR)] ** 2).mean()) for a, b in ((0, .35), (.35, .6), (.6, .85), (.85, 1.45), (1.45, 1.8), (1.8, 2.5), (2.5, 3.0), (3.0, 3.4))]
        side = ((y[0] - y[1]) ** 2).mean() / (y ** 2).mean() / 2
        print(f"{name:12} peak {np.abs(y).max():.2f} side {side:.2f} | sub/low/mid/high/air % " + "/".join(f"{b:.0f}" for b in bands) + " | level " + " ".join(f"{v:.3f}" for v in lv))
