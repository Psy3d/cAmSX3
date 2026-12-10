"""cAmSX3 menu music samples: five calm, seamless loops, all our own (numpy only).

    python -I menu_music.py <out_dir>

Each track renders a little past its loop length; the tail (reverb, held notes) is folded back
onto the start, so the WAV loops without a click or a gap. 44.1 kHz, stereo, 16-bit.
"""
import sys, wave
import numpy as np

SR = 44100
rng = np.random.default_rng(3)


def mtof(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def env(n, a, r, sus=1.0):
    """Attack a seconds, hold, release r seconds at the end."""
    e = np.full(n, sus, dtype=np.float64)
    na, nr = min(int(a * SR), n), min(int(r * SR), n)
    if na: e[:na] = np.linspace(0, sus, na) ** 2 * (1 / max(sus, 1e-9)) * sus
    if nr: e[n - nr:] *= np.linspace(1, 0, nr) ** 2
    return e


def t_of(n):
    return np.arange(n) / SR


def soft_saw(f, n, harm=10, roll=1.6, detune=0.0):
    t = t_of(n)
    out = np.zeros(n)
    for k in range(1, harm + 1):
        if f * k > SR / 2.2: break
        out += np.sin(2 * np.pi * f * (1 + detune) * k * t + k) / k ** roll
    return out


def pad(f, n, a=2.5, r=3.0):
    v = sum(soft_saw(f, n, detune=d) for d in (-0.004, 0.0, 0.0045)) / 3
    v += 0.5 * np.sin(2 * np.pi * f / 2 * t_of(n))
    return v * env(n, a, r)


def epiano(f, n, vel=1.0):
    t = t_of(n)
    idx = 1.8 * vel * np.exp(-t * 3.0)
    tone = np.sin(2 * np.pi * f * t + idx * np.sin(2 * np.pi * f * t))
    tine = 0.12 * vel * np.sin(2 * np.pi * f * 7.0 * t) * np.exp(-t * 18)
    return (tone + tine) * np.exp(-t * 1.1) * env(n, 0.004, 0.3)


def bell(f, n, vel=1.0):
    t = t_of(n)
    out = np.zeros(n)
    for ratio, amp, dec in ((1, 1, 1.6), (2.76, 0.45, 3.2), (5.4, 0.22, 6.0), (8.93, 0.1, 9.0)):
        out += amp * np.sin(2 * np.pi * f * ratio * t) * np.exp(-t * dec)
    return out * vel * env(n, 0.002, 0.4)


def pluck(f, n, vel=1.0):
    t = t_of(n)
    out = sum(np.sin(2 * np.pi * f * k * t) * np.exp(-t * (2.2 + 2.5 * k)) / k ** 1.2 for k in range(1, 7))
    return out * vel * env(n, 0.003, 0.25)


def sub(f, n):
    t = t_of(n)
    return (np.sin(2 * np.pi * f * t) + 0.15 * np.sin(4 * np.pi * f * t)) * env(n, 0.08, 0.6)


def noise_band(n, lo, hi):
    x = rng.standard_normal(n)
    X = np.fft.rfft(x)
    fr = np.fft.rfftfreq(n, 1 / SR)
    X *= np.exp(-0.5 * ((np.log(fr + 1) - np.log((lo * hi) ** 0.5)) / 0.6) ** 2)
    y = np.fft.irfft(X, n)
    return y / (np.abs(y).max() + 1e-9)


def reverb(x, secs=3.5, seed=0, damp=4000):
    n = int(secs * SR)
    r = np.random.default_rng(seed)
    ir = r.standard_normal(n) * np.exp(-np.arange(n) / SR * (6.9 / secs))
    IR = np.fft.rfft(ir)
    fr = np.fft.rfftfreq(n, 1 / SR)
    IR *= 1 / (1 + (fr / damp) ** 2)
    ir = np.fft.irfft(IR, n)
    ir /= np.sqrt((ir ** 2).sum())
    m = len(x) + n
    y = np.fft.irfft(np.fft.rfft(x, m) * np.fft.rfft(ir, m), m)[: len(x)]
    return y


class Track:
    def __init__(self, loop_s, tail_s=7.0):
        self.L = int(loop_s * SR)
        self.N = self.L + int(tail_s * SR)
        self.dry = np.zeros((2, self.N))
        self.wet = np.zeros((2, self.N))

    def add(self, sig, at_s, pan=0.0, gain=1.0, send=0.5):
        i = int(at_s * SR) % self.L
        sig = sig * gain
        n = min(len(sig), self.N - i)
        lg, rg = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
        for c, g in ((0, lg), (1, rg)):
            self.dry[c, i:i + n] += sig[:n] * g * (1 - send * 0.5)
            self.wet[c, i:i + n] += sig[:n] * g * send
            # A note that runs past the end wraps to the start, as it will when the loop plays.
            if len(sig) > n:
                rest = sig[n:]
                k = min(len(rest), self.N)
                self.dry[c, :k] += rest[:k] * g * (1 - send * 0.5)
                self.wet[c, :k] += rest[:k] * g * send

    def render(self, rev_s=3.5, wet=0.45):
        out = self.dry.copy()
        for c in (0, 1):
            out[c] += wet * reverb(self.wet[c], rev_s, seed=10 + c)
        loop = out[:, : self.L].copy()
        tail = out[:, self.L:]
        loop[:, : tail.shape[1]] += tail
        # Loudness: same RMS for every track, peaks kept under -1 dBFS.
        rms = np.sqrt((loop ** 2).mean())
        loop *= 0.12 / (rms + 1e-9)
        peak = np.abs(loop).max()
        if peak > 0.89: loop *= 0.89 / peak
        return loop


def write(path, x):
    pcm = (np.clip(x.T, -1, 1) * 32767).astype("<i2")
    with wave.open(path, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(pcm.tobytes())


def chord(t, notes, at, dur, **kw):
    for j, m in enumerate(notes):
        t.add(pad(mtof(m), int(dur * SR)), at, pan=(j / max(len(notes) - 1, 1) - 0.5) * 0.8, **kw)


# 1. Drift: warm pads, Cmaj9 - Am9 - Fmaj7#11 - G6sus, sparse bells. 64 BPM feel.
def drift():
    bar = 7.5
    prog = [[48, 55, 59, 62, 64], [45, 52, 55, 59, 60], [41, 48, 52, 55, 59], [43, 50, 55, 57, 62]]
    t = Track(bar * 8)
    for b in range(8):
        chord(t, prog[b % 4], b * bar, bar + 2.5, gain=0.16, send=0.6)
        t.add(sub(mtof(prog[b % 4][0] - 12), int(bar * SR)), b * bar, gain=0.25, send=0.1)
    mel = [(0.0, 76), (2.5, 79), (5.0, 74), (8.5, 72), (11.0, 76), (16.0, 79), (18.5, 81), (21.0, 76),
           (24.5, 74), (27.0, 72), (32.0, 76), (36.0, 74), (41.0, 79), (45.5, 77), (48.0, 76), (53.0, 72)]
    for at, m in mel:
        t.add(bell(mtof(m), int(4 * SR), 0.7), at + 0.7, pan=rng.uniform(-0.5, 0.5), gain=0.2, send=0.8)
    return t.render(4.5, 0.55)


# 2. Night Arcade: soft electric piano in D dorian over a round sub bass, lo-fi and slow.
def night_arcade():
    beat = 60 / 72
    t = Track(beat * 4 * 16)
    prog = [[50, 57, 60, 65], [55, 59, 62, 66], [48, 55, 59, 64], [53, 57, 60, 64]]  # Dm9 G13 Cmaj7 Fmaj7
    for b in range(16):
        notes = prog[b % 4]
        at = b * 4 * beat
        for j, m in enumerate(notes):
            t.add(epiano(mtof(m), int(3.5 * SR), 0.6), at + j * 0.02, pan=-0.3 + j * 0.2, gain=0.22, send=0.4)
        arp = [notes[1] + 12, notes[2] + 12, notes[3] + 12, notes[2] + 12]
        for k, m in enumerate(arp):
            if (b + k) % 3 == 2: continue
            t.add(epiano(mtof(m), int(2 * SR), 0.35), at + (k + 0.5) * beat, pan=0.4 - k * 0.25, gain=0.14, send=0.6)
        t.add(sub(mtof(notes[0] - 12), int(3.6 * beat * SR)), at, gain=0.35, send=0.05)
        t.add(sub(mtof(notes[0] - 12 + 7), int(0.9 * beat * SR)), at + 3 * beat, gain=0.18, send=0.05)
    hiss = noise_band(t.N, 3000, 9000) * 0.012
    t.dry += hiss
    return t.render(2.5, 0.35)


# 3. Glass: crystal plucks on an A major pentatonic pattern with echoes, an airy pad under it.
def glass():
    step = 60 / 84 / 2
    t = Track(step * 16 * 12)
    scale = [69, 71, 73, 76, 78, 81, 83, 85, 88]
    pads = [[57, 64, 69, 71], [54, 61, 66, 69], [50, 57, 62, 66], [52, 59, 64, 68]]
    for p in range(12):
        chord(t, pads[(p // 3) % 4], p * 16 * step, 16 * step + 2, gain=0.08, send=0.8)
    pattern = [0, 2, 4, 3, 5, 4, 2, 1, 0, 2, 4, 6, 5, 3, 4, 2]
    for p in range(12):
        shift = [0, -1, -2, -1][(p // 3) % 4]
        for s, deg in enumerate(pattern):
            if (s * 7 + p * 3) % 11 == 0: continue
            m = scale[max(0, min(len(scale) - 1, deg + shift + (p % 2)))]
            at = (p * 16 + s) * step
            v = 0.5 + 0.3 * np.sin(s / 16 * np.pi)
            t.add(pluck(mtof(m), int(1.6 * SR), v), at, pan=np.sin(s * 0.8) * 0.6, gain=0.2, send=0.55)
            t.add(pluck(mtof(m), int(1.2 * SR), v * 0.35), at + 3 * step, pan=-np.sin(s * 0.8) * 0.6, gain=0.2, send=0.8)
    return t.render(3.8, 0.5)


# 4. Tide: a slow drone with soft swells of filtered noise, and wind chimes now and then.
def tide():
    t = Track(80.0)
    for root, at in ((38, 0), (41, 20), (36, 40), (43, 60)):
        chord(t, [root, root + 7, root + 12, root + 16, root + 19], at, 26, gain=0.1, send=0.7)
    n = t.N
    tt = t_of(n)
    for c, ph in ((0, 0.0), (1, 1.7)):
        swell = 0.5 + 0.5 * np.sin(2 * np.pi * tt / 10.0 + ph)
        t.wet[c] += noise_band(n, 250, 1400) * swell ** 2 * 0.05
    chimes = [74, 78, 81, 83, 86, 90]
    at = 1.0
    while at < 78:
        t.add(bell(mtof(chimes[rng.integers(len(chimes))]), int(5 * SR), rng.uniform(0.3, 0.6)),
              at, pan=rng.uniform(-0.8, 0.8), gain=0.16, send=0.9)
        at += rng.uniform(1.5, 6.0)
    return t.render(5.0, 0.6)


# 5. Neon Rain: mellow synthwave, a slow pad, a gentle pulse bass and a soft lead, no drums.
def neon_rain():
    beat = 60 / 80
    bars = 16
    t = Track(beat * 4 * bars)
    prog = [[45, 52, 57, 60, 64], [41, 48, 53, 57, 60], [36, 43, 48, 52, 55], [43, 50, 55, 59, 62]]  # Am F C G
    for b in range(bars):
        ch = prog[b % 4]
        at = b * 4 * beat
        chord(t, ch[1:], at, 4 * beat + 1.5, gain=0.1, send=0.6)
        for e in range(8):
            t.add(sub(mtof(ch[0] - 12 + (12 if e % 4 == 3 else 0)), int(0.42 * beat * SR)) * 0.8,
                  at + e * beat / 2, gain=0.28, send=0.1)
        for e in range(16):
            if (e + b) % 2: continue
            t.add(noise_band(int(0.05 * SR), 6000, 12000) * env(int(0.05 * SR), 0.001, 0.04),
                  at + e * beat / 4, pan=0.3, gain=0.025, send=0.2)
    lead = [(0, 76), (1.5, 74), (2, 72), (4, 69), (8, 72), (9.5, 74), (10, 76), (12, 79), (16, 81), (18, 79),
            (20, 76), (24, 74), (25.5, 72), (26, 74), (28, 76), (32, 76), (34, 79), (36, 81), (40, 79),
            (42, 76), (44, 74), (48, 72), (52, 74), (56, 76), (60, 69)]
    for bt, m in lead:
        t.add(pad(mtof(m), int(1.8 * beat * SR), a=0.08, r=0.8) * 0.9, bt * beat, pan=-0.15, gain=0.12, send=0.65)
    return t.render(3.2, 0.5)


TRACKS = [("1_drift", drift), ("2_night_arcade", night_arcade), ("3_glass", glass),
          ("4_tide", tide), ("5_neon_rain", neon_rain)]

if __name__ == "__main__":
    out = sys.argv[1]
    for name, fn in TRACKS:
        x = fn()
        write(f"{out}\\camsx3_menu_{name}.wav", x)
        print(name, "%.1f s" % (x.shape[1] / SR))
