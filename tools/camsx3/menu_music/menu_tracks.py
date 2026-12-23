"""cAmSX3 menu music, second set: five relaxing full-length tracks, all original (numpy only).

    python -I menu_tracks.py <out_dir> [name]

Unlike menu_music.py's short loops these are written to end: the app plays one, then another.
44.1 kHz, stereo, 16-bit WAV.
"""
import sys, wave
from functools import lru_cache
import numpy as np

SR = 44100
TAU = 2 * np.pi


def hz(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def tt(n):
    return np.arange(n) / SR


def shape(n, a, r):
    e = np.ones(n)
    na, nr = max(1, min(int(a * SR), n)), max(1, min(int(r * SR), n))
    e[:na] = np.linspace(0, 1, na)
    e[n - nr:] *= np.linspace(1, 0, nr) ** 1.5
    return e


def filtered(x, lo=None, hi=None):
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    if hi: X = X / (1 + (f / hi) ** 4)
    if lo: X = X * (f / lo) ** 4 / (1 + (f / lo) ** 4)
    return np.fft.irfft(X, len(x))


# ---- instruments: (midi note, seconds) -> mono

@lru_cache(None)
def saw(m, d, bright=1.0, close=2.0, a=0.004, r=0.06):
    """A filtered saw: high harmonics die first, `close` says how fast."""
    n = int((d + r) * SR); t = tt(n); f = hz(m); out = np.zeros(n)
    for k in range(1, 22):
        if f * k > 11000: break
        amp = np.exp(-k * (0.10 / bright + close * 0.05 * np.minimum(t, 1.5))) / k
        out += amp * (np.sin(TAU * f * 1.003 * k * t) + np.sin(TAU * f * 0.997 * k * t + k))
    return out * 0.6 * shape(n, a, r)


@lru_cache(None)
def pad(m, d, a=0.7, r=1.4):
    n = int((d + r) * SR); t = tt(n); f = hz(m); out = np.zeros(n)
    for det, ph in ((0.9955, 0.0), (1.0, 1.1), (1.0048, 2.3)):
        for k in range(1, 9):
            out += np.sin(TAU * f * det * k * t + ph * k) / k ** 1.7
    return out / 3 * shape(n, a, r)


@lru_cache(None)
def keys(m, d, v=1.0):
    """Electric piano, two operators."""
    n = int((d + 0.35) * SR); t = tt(n); f = hz(m)
    body = np.sin(TAU * f * t + 1.7 * v * np.exp(-t * 3.2) * np.sin(TAU * f * t))
    tine = 0.16 * v * np.sin(TAU * f * 14 * t) * np.exp(-t * 26) if f * 14 < 15000 else 0
    trem = 1 + 0.10 * np.sin(TAU * 4.6 * t)
    return (body + tine) * trem * np.exp(-t * 1.3) * shape(n, 0.003, 0.35)


@lru_cache(None)
def fm_bell(m, d):
    n = int((d + 0.6) * SR); t = tt(n); f = hz(m)
    return np.sin(TAU * f * t + 1.4 * np.exp(-t * 5) * np.sin(TAU * f * 3.5 * t)) * np.exp(-t * 2.8) * shape(n, 0.002, 0.5)


@lru_cache(None)
def slap(m, d):
    """FM bass with a hard front."""
    n = int((d + 0.05) * SR); t = tt(n); f = hz(m)
    x = np.sin(TAU * f * t + 2.6 * np.exp(-t * 13) * np.sin(TAU * f * 2 * t) + 0.7 * np.exp(-t * 5) * np.sin(TAU * f * t))
    return np.tanh(1.5 * x * np.exp(-t * 2.0)) * shape(n, 0.002, 0.05)


@lru_cache(None)
def deep(m, d):
    n = int((d + 0.07) * SR); t = tt(n); f = hz(m)
    return np.tanh(1.6 * (np.sin(TAU * f * t) + 0.22 * np.sin(TAU * 2 * f * t))) * shape(n, 0.006, 0.07)


@lru_cache(None)
def pulse(m, d, duty=0.25, vib=0.0, decay=0.0):
    """The old sound chips' pulse wave, band-limited."""
    n = int((d + 0.02) * SR); t = tt(n); f = hz(m)
    ph = f * t + vib * np.clip(t - 0.15, 0, 0.3) * np.sin(TAU * 5.8 * t) / 5.8
    out = np.zeros(n)
    for k in range(1, 26):
        if f * k > 12000: break
        out += np.sin(np.pi * k * duty) / k * np.cos(TAU * k * ph)
    return out * np.exp(-t * decay) * shape(n, 0.002, 0.02)


@lru_cache(None)
def lead(m, d, a=0.02):
    """Soft square lead with late vibrato."""
    n = int((d + 0.25) * SR); t = tt(n); f = hz(m)
    ph = f * t + 0.045 * np.clip(t - 0.25, 0, 0.4) * f / 24 * np.sin(TAU * 5.2 * t)
    out = sum(np.sin(TAU * k * ph) / k ** 1.55 for k in (1, 2, 3, 5, 7) if f * k < 12000)
    return out * shape(n, a, 0.25)


# ---- drums

_r = np.random.default_rng(11)


def _noise(d, lo, hi):
    x = filtered(_r.standard_normal(int(d * SR)), lo, hi)
    return x / np.abs(x).max()


def make_kit(punch=1.0, bright=1.0):
    k = {}
    t = tt(int(0.32 * SR))
    k['k'] = np.sin(TAU * (46 * t + 95 / 30 * (1 - np.exp(-t * 30)))) * np.exp(-t * (11 / punch)) * shape(len(t), 0.001, 0.05)
    k['k'][:200] += 0.25 * _noise(200 / SR, 1500, 9000) * np.linspace(1, 0, 200)
    t = tt(int(0.24 * SR))
    k['s'] = 0.75 * _noise(0.24, 900, 9000 * bright)[:len(t)] * np.exp(-t * 17) + 0.55 * np.sin(TAU * 188 * t) * np.exp(-t * 26)
    t = tt(int(0.05 * SR)); k['h'] = _noise(0.05, 7000, 15000)[:len(t)] * np.exp(-t * 85)
    t = tt(int(0.28 * SR)); k['o'] = _noise(0.28, 6500, 14000)[:len(t)] * np.exp(-t * 13)
    t = tt(int(0.26 * SR)); c = _noise(0.26, 900, 6000)[:len(t)]
    k['c'] = c * sum(np.where(t >= s, np.exp(-(t - s) * w), 0) for s, w in ((0, 130), (0.011, 130), (0.022, 18)))
    t = tt(int(0.09 * SR)); k['r'] = np.sin(TAU * 1720 * t) * np.exp(-t * 60) * 0.7
    t = tt(int(2.2 * SR)); k['x'] = _noise(2.2, 3500, 13000)[:len(t)] * np.exp(-t * 2.2)
    return k


KIT = make_kit()
LEVEL = dict(k=0.62, s=0.34, h=0.10, o=0.11, c=0.27, r=0.13, x=0.15)


def reverb_of(x, secs, seed, damp=4500):
    n = int(secs * SR)
    ir = np.random.default_rng(seed).standard_normal(n) * np.exp(-np.arange(n) / SR * (6.9 / secs))
    ir = filtered(ir, 220, damp); ir /= np.sqrt((ir ** 2).sum())
    size = 1 << int(np.ceil(np.log2(len(x) + n)))
    return np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:len(x)]


class Song:
    """Time is in beats. `duck` puts a part on the bus that breathes with the kick."""

    def __init__(self, bpm, bars, swing=0.0, tail=5.0):
        self.beat = 60 / bpm; self.swing = swing
        self.n = int((bars * 4 * self.beat + tail) * SR)
        self.bus = {b: np.zeros((2, self.n)) for b in ('dry', 'duck', 'rev', 'echo')}
        self.kicks = []

    def at(self, b):
        # Swing: the off-sixteenths come late.
        s = b * 4
        late = self.swing * self.beat / 4 if abs(s - round(s)) < 1e-6 and int(round(s)) % 2 else 0
        return b * self.beat + late

    def put(self, x, b, gain=1.0, pan=0.0, rev=0.0, echo=0.0, duck=False):
        i = int(self.at(b) * SR); x = x[:max(0, self.n - i)] * gain
        for c, g in enumerate((np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4))):
            self.bus['duck' if duck else 'dry'][c, i:i + len(x)] += x * g
            if rev: self.bus['rev'][c, i:i + len(x)] += x * g * rev
            if echo: self.bus['echo'][c, i:i + len(x)] += x * g * echo

    def drums(self, bar, lanes, gain=1.0):
        """lanes: {'k': 'x...x...'}, 16 steps; x full, o soft."""
        for d, row in lanes.items():
            for i, ch in enumerate(row):
                if ch == '.': continue
                v = 1.0 if ch == 'x' else 0.45
                b = bar * 4 + i * 4 / len(row)
                if d == 'k': self.kicks.append((self.at(b), v))
                self.put(KIT[d], b, LEVEL[d] * v * gain, {'h': 0.25, 'o': 0.3, 'r': -0.35}.get(d, 0.0), {'s': 0.18, 'c': 0.3, 'x': 0.4, 'r': 0.3}.get(d, 0.0))

    def notes(self, inst, bar, text, gain, step=0.25, **kw):
        """'C4:2 . E4 ...': note:steps, '.' a rest of one step, '.:4' of four."""
        extra = kw.pop('args', {}); b = bar * 4.0
        for w in text.split():
            name, _, ln = w.partition(':'); ln = float(ln or 1)
            if name != '.':
                self.put(inst(note(name), round(ln * step * self.beat * 0.94, 4), **extra), b, gain, **kw)
            b += ln * step

    def mix(self, rev_s=2.2, wet=0.5, echo_beats=0.75, feedback=0.42, depth=0.45, rms=0.125):
        d = int(echo_beats * self.beat * SR); e = self.bus['echo']; out_e = np.zeros_like(e)
        for i in range(1, 7):
            src = e if i % 2 else e[::-1]          # side to side
            if d * i < self.n: out_e[:, d * i:] += src[:, :self.n - d * i] * feedback ** i
        env = np.ones(self.n); m = int(0.26 * SR)
        for s, v in self.kicks:
            i = int(s * SR); seg = env[i:i + m]
            seg[:] = np.minimum(seg, 1 - depth * v * (1 - np.linspace(0, 1, m)[:len(seg)]) ** 1.6)
        out = self.bus['dry'] + self.bus['duck'] * env + out_e * 0.8
        for c in (0, 1):
            out[c] += wet * reverb_of(self.bus['rev'][c] + out_e[c] * 0.35, rev_s, 20 + c) * env
            out[c] = filtered(out[c], 28)
        out *= rms / np.sqrt((out ** 2).mean())
        out = np.tanh(out * 1.25) / 1.25
        out *= min(1.0, 0.89 / np.abs(out).max())
        fade = int(2.0 * SR); out[:, -fade:] *= np.linspace(1, 0, fade) ** 2
        return out


NAMES = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}


def note(s):
    m = NAMES[s[0]]; i = 1
    while s[i] in '#b': m += 1 if s[i] == '#' else -1; i += 1
    return m + 12 * (int(s[i:]) + 1)


def chord(song, inst, bar, names, beats, gain, start=0.0, spread=0.7, strum=0.0, args=None, **kw):
    ns = names.split()
    for j, x in enumerate(ns):
        p = (j / max(1, len(ns) - 1) - 0.5) * 2 * spread
        song.put(inst(note(x), round(beats * song.beat * 0.96, 4), **(args or {})), bar * 4 + start + j * strum, gain, p, **kw)


# ---- the soft side: a mellow flute, a felt piano, brushed drums, tunes that never repeat exactly

@lru_cache(None)
def flute(m, d, a=0.09):
    n = int((d + 0.5) * SR); t = tt(n); f = hz(m)
    ph = f * t + 0.10 * np.clip(t - 0.35, 0, 0.6) * f / 60 * np.sin(TAU * 4.7 * t)
    return (np.sin(TAU * ph) + 0.16 * np.sin(TAU * 2 * ph) + 0.05 * np.sin(TAU * 3 * ph)) * shape(n, a, 0.5)


@lru_cache(None)
def felt(m, d, v=0.6):
    """A piano with felt on the strings: few harmonics, a soft front."""
    n = int((d + 1.2) * SR); t = tt(n); f = hz(m); out = np.zeros(n)
    for k in range(1, 9):
        fk = f * k * (1 + 0.0004 * k * k)
        if fk > 7000: break
        out += np.sin(TAU * fk * t) * np.exp(-t * (0.8 + 0.55 * k + f / 900)) / k ** (2.1 - 0.5 * v)
    return out * shape(n, 0.006, 1.0)


def soft_kit():
    return {k: filtered(v, None, dict(k=1800, s=3200, c=3000, h=8500, o=7500, x=6000, r=2600)[k]) for k, v in KIT.items()}


SOFT = soft_kit()

# (start, length) in beats over two bars; every one leaves room to breathe.
PHRASES = [((0.5, 1), (1.5, 0.5), (2, 2.5)), ((1, 0.5), (1.5, 0.5), (2, 1), (3.5, 2.5)), ((0, 1.5), (1.5, 1.5), (4, 2.5)),
           ((2, 1), (3, 0.5), (3.5, 0.5), (4, 3)), ((0.5, 0.5), (1, 1), (2.5, 2), (5, 0.5), (5.5, 1.5)), ((1.5, 3),)]


def wander(song, inst, bar, chords, scale, seed, lo, hi, gain, **kw):
    """A tune over two-bar phrases: steps through the scale, rests on the chord. `chords` is one per bar."""
    r = np.random.default_rng(seed)
    pcs = {note(x + '0') % 12 for x in scale.split()}
    notes = [m for m in range(lo, hi + 1) if m % 12 in pcs]
    i = len(notes) // 2; last = None
    for p in range(0, len(chords), 2):
        choice = int(r.integers(len(PHRASES)))
        if choice == last: choice = (choice + 1) % len(PHRASES)
        last = choice
        for at, ln in PHRASES[choice]:
            i = int(np.clip(i + r.choice([-2, -1, -1, 1, 1, 2, 3]), 0, len(notes) - 1))
            if i in (0, len(notes) - 1): i = len(notes) // 2
            m = notes[i]
            if ln >= 1.5:
                home = {note(x) % 12 for x in chords[min(p + int(at // 4), len(chords) - 1)].split()}
                m = min((x for x in notes if x % 12 in home), key=lambda x: abs(x - m)); i = notes.index(m)
            song.put(inst(m, round(ln * song.beat, 4)), bar * 4 + p * 4 + at, gain * r.uniform(0.8, 1.05), r.uniform(-0.2, 0.2), **kw)


def brush(song, bar, lanes, gain=1.0):
    r = np.random.default_rng(bar + 900)
    for d, row in lanes.items():
        for i, ch in enumerate(row):
            if ch == '.': continue
            v = (1.0 if ch == 'x' else 0.4) * r.uniform(0.75, 1.0)
            b = bar * 4 + i / 4
            if d == 'k': song.kicks.append((song.at(b), v))
            song.put(SOFT[d], b, LEVEL[d] * v * gain, {'h': 0.25, 'o': 0.3, 'r': -0.4}.get(d, 0.0), 0.25 if d != 'k' else 0.0)


def rain(song, gain, seed=5):
    """Rain on a window: a soft bed, and drops here and there."""
    r = np.random.default_rng(seed)
    for c in (0, 1):
        x = filtered(r.standard_normal(song.n), 500, 4200)
        slow = np.interp(np.arange(song.n), np.linspace(0, song.n, 24), r.uniform(0.7, 1.0, 24))
        song.bus['dry'][c] += x / np.sqrt((x ** 2).mean()) * gain * slow * np.minimum(1, np.arange(song.n) / (4 * SR))


# 1. Night Arcade: After Hours. The same four chords as Night Arcade, later at night: brushed drums,
#    a warm pad, a second section, and a flute that wanders over it.
def after_hours():
    s = Song(76, 44, swing=0.24)
    A = ['D3 A3 C4 E4 F4', 'G3 B3 E4 F4 A4', 'C3 G3 B3 D4 E4', 'F3 A3 C4 E4 G4']
    B = ['Bb3 D4 F4 A4', 'A3 C4 E4 G4', 'G3 Bb3 D4 F4', 'A3 D4 E4 G4']
    ra, rb = ['D2', 'G1', 'C2', 'F1'], ['Bb1', 'A1', 'G1', 'A1']
    prog = [(B if (b // 8) in (2, 4) and b % 8 < 8 else A)[b % 4] for b in range(44)]
    for b in range(43):
        i = b % 4; sect = b // 8; br = sect in (2, 4); c = prog[b]
        if b >= 40: c = A[i] if b < 42 else 'D3 A3 C4 E4 F4 A4'
        chord(s, keys, b, c, 3.4 if b < 42 else 7, 0.095, strum=0.03, spread=0.5, args=dict(v=0.6), rev=0.4)
        chord(s, pad, b, c, 4, 0.028, rev=0.6)
        t = c.split(); r = np.random.default_rng(b)
        for k in range(1, 8):
            if r.random() < 0.42 and b < 42: s.put(keys(note(t[(k * 2 + b) % len(t)]) + 12, 0.9, 0.35), b * 4 + k / 2, 0.055, 0.45 - (k % 3) * 0.4, 0.5, 0.35)
        if b >= 4 and b < 42:
            root = (rb if br else ra)[i]
            s.notes(deep, b, f'{root}:6 .:2 {root}:3 .:1 {root}:3 .:1', 0.17)
        if 8 <= b < 40 and not 24 <= b < 26: brush(s, b, dict(k='x......o..x.....', s='....x.......x...', h='x.o.x.o.x.o.x.oo'), 0.62)
        elif 4 <= b < 8: brush(s, b, dict(h='x...o...x...o...'), 0.5)
    for start in (12, 28): wander(s, flute, start, prog[start:start + 4], 'D E F G A C', 40 + start, 69, 84, 0.075, rev=0.5, echo=0.3)
    wander(s, flute, 16, prog[16:24], 'D E F G A C', 3, 69, 86, 0.075, rev=0.5, echo=0.3)
    wander(s, flute, 32, prog[32:40], 'D E F G A C', 8, 69, 86, 0.075, rev=0.5, echo=0.3)
    return s.mix(2.8, 0.5, depth=0.15)


# 2. Rooftop Lights: a slow city-pop evening, B flat major. Electric piano, soft bells, light drums.
def rooftop_lights():
    s = Song(84, 48, swing=0.16)
    A = ['Eb3 G3 Bb3 D4 F4', 'D3 F3 A3 C4 E4', 'G3 Bb3 D4 F4 A4', 'C3 Eb3 G3 Bb3 D4']
    B = ['Eb3 G3 Bb3 D4', 'F3 A3 C4 Eb4 G4', 'Bb3 D4 F4 A4', 'G3 Bb3 D4 F4']
    A = [A[0], 'D3 F3 A3 C4', A[2], A[3]]
    ra, rb = ['Eb2', 'D2', 'G1', 'C2'], ['Eb2', 'F1', 'Bb1', 'G1']
    prog = [(B if (b // 8) in (2, 3, 5) else A)[b % 4] for b in range(48)]; prog[44:] = ['Eb3 G3 Bb3 D4 F4', 'F3 A3 C4 G4', 'Bb2 F3 A3 C4 D4 F4', '']
    for b in range(47):
        i = b % 4; sect = b // 8; br = sect in (2, 3, 5); c = prog[b]
        chord(s, pad, b, c, 4, 0.036, rev=0.55)
        if b == 46: chord(s, keys, b, c, 7, 0.10, strum=0.09, rev=0.6); continue
        chord(s, keys, b, c, 2.2, 0.082, strum=0.02, args=dict(v=0.55), rev=0.4)
        chord(s, keys, b, c, 1.2, 0.055, start=2.5, args=dict(v=0.4), rev=0.45, echo=0.15)
        root = (rb if br else ra)[i]; fifth = {'Eb2': 'Bb1', 'D2': 'A1', 'G1': 'D2', 'C2': 'G1', 'F1': 'C2', 'Bb1': 'F2'}[root]
        if 4 <= b < 44: s.notes(deep, b, f'{root}:5 .:1 {root}:2 {fifth}:4 .:2 {root}:2', 0.155)
        if 8 <= b < 24 or 28 <= b < 44: brush(s, b, dict(k='x.....o.x.......', s='....x.......x..o', h='x.x.x.x.x.x.x.x.'), 0.58)
        elif 24 <= b < 28: brush(s, b, dict(r='x.....o.....x...'), 0.5)
        if sect in (1, 3, 5) and b < 44:
            t = c.split(); r = np.random.default_rng(b + 70)
            for q in range(8):
                if r.random() < 0.45: s.put(felt(note(t[int(r.integers(len(t)))]) + 24, 0.5, 0.4), b * 4 + q / 2, 0.06, r.uniform(-0.7, 0.7), 0.6, 0.4)
    wander(s, flute, 12, prog[12:16], 'Bb C D F G', 21, 70, 86, 0.07, rev=0.5, echo=0.25)
    wander(s, flute, 16, prog[16:24], 'Bb C D F G', 22, 70, 86, 0.075, rev=0.5, echo=0.25)
    wander(s, flute, 32, prog[32:44], 'Bb C D F G', 25, 70, 86, 0.075, rev=0.5, echo=0.25)
    return s.mix(2.6, 0.5, depth=0.18)


# 3. Rain Check: felt piano by a window in the rain, F major, 66. No drums.
def rain_check():
    s = Song(66, 36)
    A = ['F3 C4 E4 G4 A4', 'D3 A3 C4 E4 F4', 'Bb2 F3 A3 C4 D4', 'C3 G3 Bb3 D4 F4']; B = ['Bb2 F3 A3 C4', 'A2 E3 G3 C4', 'G2 D3 F3 Bb3 A3', 'C3 G3 Bb3 E4']
    prog = [(B if (b // 8) in (1, 3) and b % 8 >= 4 else A)[b % 4] for b in range(36)]; prog[34] = 'F2 C3 A3 E4 G4 C5'
    for b in range(35):
        c = prog[b]; t = c.split(); r = np.random.default_rng(b + 60)
        chord(s, pad, b, c, 4, 0.030, rev=0.7)
        if b == 34: chord(s, felt, b, c, 6, 0.16, strum=0.14, rev=0.6); continue
        s.put(felt(note(t[0]) - (12 if note(t[0]) > 46 else 0), 3.4, 0.5), b * 4, 0.19, -0.2, 0.35)
        order = [1, 2, 3, len(t) - 1, 2, 3, 1] if b % 2 else [1, 3, 2, len(t) - 1, 3, 2, 3]
        for q, k in enumerate(order):
            if q and r.random() < 0.22: continue
            s.put(felt(note(t[k]), 1.6, 0.45), b * 4 + 0.5 + q / 2, 0.095 * r.uniform(0.75, 1.05), -0.35 + k * 0.18, 0.45)
    for start, n, seed in ((4, 8, 31), (16, 8, 33), (24, 10, 37)): wander(s, felt, start, prog[start:start + n], 'F G A C D E', seed, 72, 88, 0.17, rev=0.55, echo=0.15)
    wander(s, flute, 24, prog[24:32], 'F G A C D', 39, 65, 79, 0.045, rev=0.7)
    rain(s, 0.010)
    return s.mix(3.6, 0.55)


# 4. Standby: a title screen left on overnight. Wide string pads that drift out of tune and back,
#    a low bass that throbs very softly, slow breaths of air. G minor / F major, no drums.
def strings(names, d, seed, a=1.3, r=2.6):
    """An ensemble: every note is six voices, each wandering in pitch by itself. Stereo."""
    rs = np.random.default_rng(seed); n = int((d + r) * SR); t = tt(n); out = np.zeros((2, n))
    knots = max(4, int((d + r) * 1.6))
    for j, m in enumerate(names):
        f = hz(m)
        for v in range(6):
            cents = np.interp(t, np.linspace(0, d + r, knots), rs.normal(0, 8, knots)) + (v - 2.5) * 4.5
            ph = np.cumsum(f * 2 ** (cents / 1200)) / SR + rs.random()
            z = np.exp(1j * TAU * ph).astype(np.complex64); w = z.copy(); x = w.imag.copy()
            for k in range(2, 11):
                if f * k >= 9000: break
                w *= z; x += w.imag * float(k ** -(1.3 if m < 72 else 1.8))
            pan = (1 if v % 2 else -1) * (0.55 + 0.09 * v)
            out[0] += x * np.cos((pan + 1) * np.pi / 4); out[1] += x * np.sin((pan + 1) * np.pi / 4)
    return out / 6 * shape(n, a, r)


def lay(s, x, b, gain, rev):
    """Put a stereo sound at beat b."""
    i = int(s.at(b) * SR); x = x[:, :s.n - i] * gain
    s.bus['dry'][:, i:i + x.shape[1]] += x; s.bus['rev'][:, i:i + x.shape[1]] += x * rev


def throb(s, m, b, d, gain):
    """The bass note pressed again and again, so soft it is only a pulse."""
    n = int((d + 0.8) * SR); t = tt(n); f = hz(m)
    x = np.sin(TAU * f * t + 0.5 * np.sin(TAU * 0.6 * t)) + 0.25 * np.sin(TAU * 2 * f * t)
    s.put(x * (0.72 + 0.28 * np.cos(TAU * t / (s.beat / 4))) * shape(n, 0.25, 0.8), b, gain, 0, 0.05)


def air(s, gain, period, seed):
    r = np.random.default_rng(seed); t = tt(s.n)
    for c in (0, 1):
        x = filtered(r.standard_normal(s.n), 3500, 9000)
        s.bus['dry'][c] += x / np.sqrt((x ** 2).mean()) * gain * (0.25 + 0.75 * (0.5 - 0.5 * np.cos(TAU * t / period + c * 0.6)) ** 2)


def standby():
    s = Song(54, 34, tail=6.0)
    # One chord a bar (4.4 s). The top voice moves by a step or stays.
    verse = ['Bb3 D4 F4 A4 C5', 'A3 C4 F4 G4 C5', 'G3 Bb3 D4 F4 A4', 'A3 D4 E4 F4 A4', 'Bb3 D4 F4 G4 D5', 'C4 E4 G4 Bb4 D5', 'A3 C4 E4 F4 C5', 'A3 C4 F4 G4 A4']
    low = ['Bb1', 'F1', 'G1', 'D2', 'Eb2', 'C2', 'F1', 'F1']
    mid = ['Bb3 D4 G4 A4', 'C4 E4 G4 D5', 'A3 C4 E4 G4', 'A3 D4 F4 E5', 'Bb3 D4 F4 A4', 'Bb3 C4 E4 G4', 'A3 C4 G4 A4', 'A3 C4 F4 G4']
    midlow = ['G1', 'C2', 'A1', 'D2', 'Bb1', 'C2', 'F1', 'F1']
    prog = verse + verse + mid + verse + ['A3 C4 F4 G4 C5']; roots = low + low + midlow + low + ['F1']
    for b, c in enumerate(prog):
        d = (4 if b < 32 else 6) * s.beat; ns = [note(x) for x in c.split()]
        lay(s, strings(ns, d, 100 + b), b * 4, 0.085, 0.7)
        # High strings, an octave up, thin, only some of the time.
        if b % 8 in (2, 3, 6) or 16 <= b < 24: lay(s, strings([ns[-1] + 12, ns[-2] + 12], d, 400 + b, a=2.0), b * 4, 0.055, 0.8)
        throb(s, note(roots[b]), b * 4, d, 0.135)
    # Glass notes, few, far back. Written, not picked at random: they answer the chords.
    for bar, at, nm, ln in ((8, 1, 'F5', 2), (9, 2.5, 'G5', 1.5), (11, 1, 'E5', 2), (12, 3, 'D5', 1), (14, 1, 'C5', 2), (15, 0.5, 'G5', 2),
                            (17, 1, 'D5', 1.5), (18, 2, 'E5', 2), (20, 1, 'F5', 2), (21, 3, 'G5', 1), (22, 2, 'C5', 2), (24, 1.5, 'F5', 2),
                            (25, 2, 'G5', 2), (27, 1, 'E5', 1.5), (28, 2.5, 'D5', 1.5), (30, 1, 'C5', 2), (32, 1, 'G5', 3)):
        s.put(felt(note(nm) + 12, round(ln * s.beat, 3), 0.35), bar * 4 + at, 0.10, 0.4 * np.sin(bar * 2.1), 0.9, 0.5)
    air(s, 0.006, 9.1, 77)
    return s.mix(5.0, 0.6, echo_beats=0.75, feedback=0.45)


# 5. Afterimage: Standby's sister, a little warmer. C minor / E flat. The strings swell instead of
#    holding, a glassy voice sings a long slow line across the middle, and high notes fall like embers.
@lru_cache(None)
def glass_voice(m, d):
    n = int((d + 1.6) * SR); t = tt(n); f = hz(m)
    ph = f * t + 0.12 * np.clip(t - 0.8, 0, 1) * f / 60 * np.sin(TAU * 4.3 * t)
    x = np.sin(TAU * ph + 0.55 * np.exp(-t * 0.8) * np.sin(TAU * 2 * ph)) + 0.18 * np.sin(TAU * 3 * ph + 1)
    return x * shape(n, 0.35, 1.6)


def afterimage():
    s = Song(50, 32, tail=7.0)
    one = ['Eb3 G3 Bb3 D4 F4', 'C3 G3 Bb3 D4 Eb4', 'Ab3 C4 Eb4 G4 Bb4', 'Bb3 C4 F4 G4', 'C4 Eb4 G4 Bb4', 'G3 Bb3 D4 F4', 'Ab3 C4 Eb4 G4', 'G3 Bb3 C4 F4']
    lo1 = ['Eb2', 'C2', 'Ab1', 'Bb1', 'C2', 'G1', 'Ab1', 'Bb1']
    two = ['Ab3 C4 Eb4 Bb4', 'Bb3 D4 F4 C5', 'G3 Bb3 D4 F4 Bb4', 'C4 Eb4 G4 Bb4', 'F3 Ab3 C4 Eb4 G4', 'G3 Bb3 Eb4 F4', 'Ab3 C4 Eb4 G4 Bb4', 'Bb3 C4 Eb4 F4']
    lo2 = ['Ab1', 'Bb1', 'G1', 'C2', 'F1', 'Eb2', 'Ab1', 'Bb1']
    prog = one + two + one + two[:6] + ['Ab3 C4 Eb4 G4', 'Eb3 G3 Bb3 D4 F4']; roots = lo1 + lo2 + lo1 + lo2[:6] + ['Ab1', 'Eb2']
    for b, c in enumerate(prog):
        d = (4 if b < 31 else 6) * s.beat; ns = [note(x) for x in c.split()]
        x = strings(ns, d, 700 + b, a=1.6, r=3.0); t = tt(x.shape[1])
        lay(s, x * (0.62 + 0.38 * np.sin(np.pi * np.clip(t / (d + 0.6), 0, 1)) ** 1.5), b * 4, 0.095, 0.75)
        if b >= 4: lay(s, strings([ns[-1] + 12, ns[-3] + 12], d, 900 + b, a=2.4), b * 4, 0.030 + 0.020 * (b // 8 % 2), 0.9)
        if b >= 2: throb(s, note(roots[b]), b * 4, d, 0.12)
        if b >= 8:                                     # embers: chord notes, high to low, thinning out
            for q, k in enumerate((-1, -2, -3)):
                if (b * 5 + q * 3) % 7 < 4: s.put(felt(ns[k] + 24, 1.0, 0.3), b * 4 + 0.75 + q * 0.75, 0.055 - 0.012 * q, (-1) ** b * (0.7 - q * 0.4), 0.9, 0.55)
    line = [(8, 1, 'G4', 5), (9, 2, 'F4', 2), (10, 0, 'D4', 4), (11, 0.5, 'Eb4', 3), (12, 1, 'C5', 5), (13, 2, 'Bb4', 2), (14, 0.5, 'G4', 5), (15, 2, 'F4', 2),
            (18, 1, 'Eb5', 3), (19, 0.5, 'D5', 3), (20, 1, 'Bb4', 5), (22, 0, 'C5', 3), (22, 3, 'Bb4', 1), (23, 0, 'G4', 3),
            (24, 1, 'Eb5', 5), (25, 2, 'D5', 2), (26, 0, 'Bb4', 4), (27, 1, 'G4', 3), (28, 1, 'Ab4', 3), (29, 0, 'G4', 6)]
    for bar, at, nm, ln in line: s.put(glass_voice(note(nm), round(ln * s.beat, 3)), bar * 4 + at, 0.085, 0.15 * np.sin(bar), 0.9, 0.25)
    air(s, 0.006, 10.3, 78)
    return s.mix(5.5, 0.6, echo_beats=0.75, feedback=0.5)


TRACKS = dict(after_hours=after_hours, rooftop_lights=rooftop_lights, rain_check=rain_check, standby=standby, afterimage=afterimage)

# The menu gets a shorter cut: (bpm, first bar out, first bar back in, crossfade in seconds). Each join
# lands on a bar line where the harmony carries on by itself.
CUTS = dict(after_hours=(76, 16, 32, 0.05), rooftop_lights=(84, 24, 40, 0.05), rain_check=(66, 12, 24, 0.5),
            standby=(54, 8, 16, 1.2), afterimage=(50, 8, 16, 1.2))


def cut(name, x):
    bpm, out, back, fade = CUTS[name]; bar = 240 / bpm * SR; n = int(fade * SR)
    a, b = int(out * bar), int(back * bar); w = np.sin(np.linspace(0, np.pi / 2, n))
    join = x[:, a - n:a] * w[::-1] + x[:, b - n:b] * w
    return np.concatenate([x[:, :a - n], join, x[:, b:]], axis=1)


if __name__ == "__main__":
    out = sys.argv[1]
    for name in sys.argv[2:] or TRACKS:
        x = cut(name, TRACKS[name]())
        with wave.open(f"{out}\\menu_{name}.wav", "wb") as w:
            w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
            w.writeframes((np.clip(x.T, -1, 1) * 32767).astype("<i2").tobytes())
        sec = np.sqrt((x ** 2).mean(0)[: x.shape[1] // SR * SR].reshape(-1, SR).mean(1))
        f = np.fft.rfftfreq(x.shape[1], 1 / SR); P = np.abs(np.fft.rfft(x.mean(0))) ** 2
        bands = [P[(f >= a) & (f < b)].sum() / P.sum() * 100 for a, b in ((20, 120), (120, 500), (500, 2000), (2000, 6000), (6000, 20000))]
        print(f"{name}: {x.shape[1] / SR:.0f}s peak {np.abs(x).max():.2f} rms {np.sqrt((x ** 2).mean()):.3f} | low/lowmid/mid/high/air % " + "/".join(f"{b:.0f}" for b in bands),
              "| level per 8s " + " ".join(f"{v:.2f}" for v in sec[::8]))
