"""cAmSX3 boot sounds, 2027 remix: all six, all original (numpy only, no samples).

    python -I boot_sounds_2027.py <out_dir> [name ...]

Same chords, melodies and order of events as the first versions (boot_sounds.py, splash_sound.py, splash_variants.py).
New in all six: glass notes and a run of small lights that follow the LED wall from left to right, a glint that crosses
with the wall's glint, a big hall with early reflections, lows that also carry on small speakers, 48 kHz, even loudness.

CamBootSplash: 0-1.0 s wall lights up | 0.35 wordmark | 0.85-1.45 red bar | 1.74-2.43 glint crosses | 2.55-2.9 fade.
"""
import os, sys, wave
import numpy as np

SR, LEN = 48000, 3.4
N = int(round(SR * LEN)); T = np.arange(N) / SR; TAU = 2 * np.pi
MARK, BAR, LAND = 0.35, 0.85, 1.45
LUFS, CEIL = -14.5, 10 ** (-2.0 / 20)
NAMES = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}


def hz(s):
    m = NAMES[s[0]] + s.count('#') - s[1:].count('b') + 12 * (int(s[-1]) + 1)
    return 440 * 2 ** ((m - 69) / 12)


def filt(x, lo=None, hi=None):
    X = np.fft.rfft(x); f = np.fft.rfftfreq(x.shape[-1], 1 / SR)
    if hi: X = X / np.sqrt(1 + (f / hi) ** 4)
    if lo: X = X * (f / lo) ** 2 / np.sqrt(1 + (f / lo) ** 4)
    return np.fft.irfft(X, x.shape[-1])


def curve(*pts):
    ts, vs = map(np.array, zip(*pts)); i = np.clip(np.searchsorted(ts, T, 'right') - 1, 0, len(ts) - 2)
    u = np.clip((T - ts[i]) / (ts[i + 1] - ts[i]), 0, 1)
    return vs[i] + (vs[i + 1] - vs[i]) * u * u * (3 - 2 * u)


def place(x, pan):
    a = (np.clip(pan, -1, 1) + 1) * np.pi / 4
    return np.stack([x * np.cos(a), x * np.sin(a)])


# ---- voices ----------------------------------------------------------------------------------------------------------
def ensemble(names, tone, voices=7, detune=8.0, vib=0.0, seed=1, width=1.0):
    """Many players per note, each drifting in its own way and sitting in its own place. tone(freq, k): harmonic level."""
    r = np.random.default_rng(seed); out = np.zeros((2, N))
    for j, nm in enumerate(names.split()):
        for v in range(voices):
            s = 2 * v / (voices - 1) - 1
            cents = s * detune + np.interp(T, np.linspace(0, LEN, 7), r.normal(0, detune * .3, 7)) + vib * np.sin(TAU * r.uniform(4.3, 5.5) * T + r.random() * 6)
            z = np.exp(1j * (TAU * np.cumsum(hz(nm) * 2 ** (cents / 1200)) / SR + r.random() * 6)); w = np.ones(N, complex); x = np.zeros(N)
            for k in range(1, 60):
                if hz(nm) * k > 14000: break
                w = w * z; g = tone(hz(nm) * k, k)
                if g > 2e-4: x += g * w.imag
            out += place(x, width * s * (-1) ** j)
    return out / voices


def vowel(*formants):
    return lambda f, k: k ** -0.9 * (0.03 + sum(g * np.exp(-((f - c) / w) ** 2) for c, w, g in formants))


def partials(nm, at, parts, attack, pan):
    """A struck thing: (ratio, level, decay per second). The ears get it a hair apart, which makes it wide."""
    out = []
    for side in (-1, 1):
        t = np.maximum(T - at - .00008 * (1 + side * pan), 0); x = np.zeros(N)
        for q, g, d in parts:
            if hz(nm) * q < 17000: x += g * np.sin(TAU * hz(nm) * q * (1 + side * .00005) * t) * np.exp(-t * d)
        out.append(x * np.minimum(t / attack, 1) * np.sqrt((1 + side * pan) / 2) * 1.2)
    return np.stack(out)


def glass(nm, at, pan=0., ring=1.0, attack=.004):
    if at == MARK: ring *= 2.6  # the wordmark's note is a touch, it must not get ahead of the swell
    return partials(nm, at, ((1, 1, 1.5 * ring), (2.0, .16, 2.6 * ring), (2.71, .13, 5 * ring), (5.15, .06, 11 * ring), (8.4, .03, 22 * ring)), attack, pan) * (1.0 if at == MARK else 1.4)


def piano(nm, at, decay=1.0, pan=0., bright=1.0):
    return partials(nm, at, [(k * np.sqrt(1 + .00035 * k * k), k ** (-1.75 / bright), decay * (.65 + .42 * k)) for k in range(1, 15)], .006, pan)


def fmbell(f, at, pan, decay=1.7):
    t = np.maximum(T - at, 0); out = []
    for s in (-1, 1):
        g = f * (1 + s * .00006)
        x = np.sin(TAU * g * t + 1.1 * np.exp(-t * 6) * np.sin(TAU * g * 3.5 * t)) + .3 * np.sin(TAU * 2 * g * t) * np.exp(-t * 3)
        out.append(x * (1 - np.exp(-t * 400)) * np.exp(-t * decay) * np.sqrt((1 + s * pan) / 2) * 1.2)
    return np.stack(out)


def air(lo, hi, seed):
    x = filt(np.random.default_rng(seed).standard_normal((2, N)), lo, hi)
    return x / np.sqrt((x ** 2).mean())


def low(nm, env, warm=.3):
    """A low note with enough overtones to be heard on a handheld's speakers."""
    p = TAU * hz(nm) * T; x = np.sin(p) + warm * np.sin(2 * p) + warm * .55 * np.sin(3 * p) + warm * .25 * np.sin(4 * p)
    return np.stack([x, x]) * env


def bloom(nm, warm=.35):
    """The soft landing under the finished bar: a low note that settles onto its pitch. No drum."""
    t = np.maximum(T - LAND + .03, 0); f = hz(nm) * (1 + .35 * np.exp(-t * 22)); p = TAU * np.cumsum(f * (t > 0)) / SR
    x = (np.sin(p) + warm * np.sin(2 * p) + warm * .5 * np.sin(3 * p)) * np.minimum(t / .03, 1) * np.exp(-t * 2.3)
    return np.stack([x, x])


# ---- the wall --------------------------------------------------------------------------------------------------------
def front_time(x):
    """When the wall's lit edge passes x (0 left, 1 right): -0.05 to 1.2 in 1 s, Android's FastOutSlowIn curve."""
    u = np.linspace(0, 1, 2000); bx = 3 * (1 - u) ** 2 * u * .4 + 3 * (1 - u) * u * u * .2 + u ** 3; by = 3 * (1 - u) * u * u + u ** 3
    return np.interp((x + .05) / 1.25, by, bx)


def wall(notes, seed, count=26):
    """Small lamps coming on from left to right with the wall, tuned to the chord."""
    r = np.random.default_rng(seed); ns = notes.split(); out = np.zeros((2, N))
    for i in range(count):
        x = (i + .5) / count; at = front_time(x) + r.uniform(-.008, .008)
        out += partials(ns[int(r.integers(len(ns)))], at, ((1, 1, 16), (2.71, .25, 40)), .002, (2 * x - 1) * .9) * r.uniform(.5, 1)
    return out


def glint(notes, seed):
    """The reflection that crosses the finished wall, left to right."""
    x = (T - 1.742) / .684; x = np.clip(x, -.3, 1.3); e = np.exp(-((x - .5) / .42) ** 2)
    y = sum(np.sin(TAU * hz(n) * T + i) * (.6 + .4 * np.sin(TAU * (5 + i) * T + i)) for i, n in enumerate(notes.split())) / len(notes.split())
    return place(y * e, 2 * x - 1) + air(6000, 13000, seed) * place(e, 2 * x - 1) * .22


def spread(lo, hi, seed, peak=LAND):
    """Breath that opens from the centre to both sides with the red bar."""
    x = air(lo, hi, seed); m = x.mean(0) * 1.4; o = curve((BAR, 0), (LAND, 1))
    return (m * (1 - o) + x * o) * curve((.45, 0), (peak, 1), (2.1, .16), (3.1, 0))


# ---- the hall and the master -----------------------------------------------------------------------------------------
def hall(x, secs, dark, seed=270):
    """Early reflections, then a tail whose highs die first, as in a big room."""
    n = int(secs * SR); size = 1 << int(np.ceil(np.log2(N + n))); t = np.arange(n) / SR; out = []
    for c in (0, 1):
        r = np.random.default_rng(seed + c); base = r.standard_normal(n); ir = np.zeros(n)
        for lo, hi, dec in ((140, 700, 1.0), (700, 3000, .8), (3000, dark, .5)):
            ir += filt(base, lo, hi) * np.exp(-t * 6.9 / (secs * dec))
        ir *= np.clip((t - .018) / .05, 0, 1); ir /= np.sqrt((ir ** 2).sum())
        for k in range(9):
            ir[int(r.uniform(.009, .07) * SR)] += .16 * r.choice((-1, 1)) * .88 ** k
        out.append(np.fft.irfft(np.fft.rfft(x[c] * .85 + x[1 - c] * .15, size) * np.fft.rfft(ir, size), size)[:N])
    return np.stack(out)


def kweight(x):
    """ITU-R BS.1770 weighting, 48 kHz."""
    z = np.exp(-1j * TAU * np.fft.rfftfreq(x.shape[-1], 1 / SR) / SR); X = np.fft.rfft(x)
    X = X * (1.53512485958697 - 2.69169618940638 * z + 1.19839281085285 * z * z) / (1 - 1.69065929318241 * z + .73248077421585 * z * z)
    X = X * (1 - 2 * z + z * z) / (1 - 1.99004745483398 * z + .99007225036621 * z * z)
    return np.fft.irfft(X, x.shape[-1])


def loudness(x):
    p = (kweight(x) ** 2).sum(0); w, h = int(.4 * SR), int(.1 * SR); c = np.concatenate([[0], np.cumsum(p)])
    b = np.array([(c[i + w] - c[i]) / w for i in range(0, N - w + 1, h)]); L = lambda q: -.691 + 10 * np.log10(q + 1e-12)
    b = b[L(b) > -70]; return L(b[L(b) > L(b.mean()) - 10].mean())


def limit(x):
    """Look-ahead limiter on the 4x oversampled peak, so nothing between the samples goes over either."""
    up = np.fft.irfft(np.fft.rfft(x), 4 * N) * 4; pk = np.abs(up).max(0).reshape(N, 4).max(1)
    need = np.minimum(1, CEIL / np.maximum(pk, 1e-9)); w = int(.004 * SR) | 1; pad = np.pad(need, w, mode='edge')
    mn = np.lib.stride_tricks.sliding_window_view(pad, 2 * w + 1).min(1); k = np.hanning(w + 2)[1:-1]; k /= k.sum()
    return x * np.convolve(np.pad(mn, w // 2, mode='edge'), k, 'valid')


def master(dry, wet, secs, dark, shine=.5, wide=-1.3):
    y = filt(dry + hall(wet, secs, dark), 30); y = y + shine * filt(y, 3200)
    m, s = y.mean(0), (y[0] - y[1]) / 2; s = filt(s, 150)  # lows in the middle
    s *= np.sqrt(10 ** (wide / 10) * (m ** 2).sum() / (s ** 2).sum())  # side this many dB under the middle: wide, but safe in mono
    y = np.stack([m + s, m - s]); y = y - .18 * filt(filt(y, 220), None, 420)  # less mud
    y *= curve((0, 0), (.02, 1), (2.5, 1), (3.385, 0)); y *= .2 / np.sqrt((y ** 2).mean()); y = np.tanh(y * 1.1) / 1.1
    for _ in range(6): y = limit(y * 10 ** ((LUFS - loudness(y)) / 20))
    return y


# ---- the six --------------------------------------------------------------------------------------------------------
def cinematic():
    """Deep and calm: wide strings open with the wordmark, a wave passes, one high glint. B flat major 9."""
    ch = "Bb2 F3 Bb3 D4 F4 C5"; roll = lambda c: lambda f, k: 1 / k / (1 + (f / c) ** 3)
    op = curve((.3, 0), (1.5, 1), (3.4, .7)); e = curve((.03, 0), (1.0, .75), (1.5, 1), (2.6, .9), (3.4, .5))
    st = (ensemble(ch, roll(480), 7, 9, 4, 101) * (1 - op) + ensemble(ch, roll(3600), 7, 9, 5, 102) * op) * e * .42
    bs = low("Bb1", curve((0, 0), (1.1, .8), (1.5, 1), (2.5, .8), (3.3, .2)), .3) * .17 + bloom("Bb1") * .24
    wv = spread(350, 1800, 103, 1.2) * .018 + spread(1800, 7000, 104) * .018
    gl = glass("F5", MARK, -.15, .9, .012) * .10 + glass("Bb6", LAND, -.3) * .075 + glass("F7", LAND + .02, .35) * .045 + glass("D6", LAND + .01, .1) * .05 + glass("C6", LAND, .5) * .04
    lamps = wall("Bb6 D7 F7 C7", 105) * .020; sh = glint("F7 Bb7 D7", 106) * .014
    return master(st + bs + wv + gl + lamps + sh, st * .6 + wv + gl * 1.5 + lamps * 1.3 + sh * 1.5, 3.2, 8500)


def dreamy():
    """A soft pad, a rising shimmer for the wordmark, bells that open outwards with the bar. D major 9."""
    ch = "D3 A3 E4 F#4 C#5"
    pad = ensemble(ch, lambda f, k: (1, .30, .12, .05, .025)[k - 1] if k < 6 else 0, 7, 8, 3, 201) * curve((0, 0), (.9, .65), (1.5, 1), (2.6, .9), (3.4, .45)) * .32
    def rise(a, b, g, p):
        q = curve((MARK, 0), (1.05, 1)); f = hz(a) * (hz(b) / hz(a)) ** q; v = np.sin(TAU * np.cumsum(f) / SR + .25 * np.sin(TAU * 5 * T)) * curve((MARK - .02, 0), (.55, .55), (1.05, 1), (1.9, .25), (2.8, 0))
        return place(v * g, p)
    up = rise("D5", "A5", .085, -.35) + rise("A5", "E6", .045, .35)
    arp = np.zeros((2, N))
    for k, nm in enumerate("A5 C#6 E6 F#6 A6 C#7".split()):
        p = .9 * k / 5 * (1 if k % 2 else -1); arp += fmbell(hz(nm), BAR + k * .12, p) * .085 / (1 + .15 * k)
    gl = glass("D5", MARK, 0, .9, .012) * .11 + glass("D6", LAND, .2) * .05 + glass("A5", LAND, -.3) * .05
    bs = low("D2", curve((.2, 0), (1.3, .7), (1.6, 1), (2.5, .7), (3.3, .1)), .28) * .13 + bloom("D2") * .30
    br = air(2500, 9000, 203) * curve((0, 0), (.6, .7), (1.45, 1), (2.3, .25), (3.2, 0)) * .012
    lamps = wall("A6 C#7 E7 F#7", 204, 22) * .014; sh = glint("A7 E7 C#7", 205) * .013
    return master(pad + up + arp + gl + bs + br + lamps + sh, pad * .6 + up * 1.3 + arp * 1.4 + gl * 1.4 + lamps + sh * 1.5, 3.4, 9000, .45)


def aurora():
    """A far-off choir opens from 'oo' to 'ah' under moving light. G major 9."""
    ch = "G3 D4 F#4 A4 B4"
    oo = ensemble(ch, vowel((330, 130, 1), (780, 160, .35)), 8, 10, 9, 301); ah = ensemble(ch, vowel((680, 190, 1), (1120, 220, .7), (2700, 450, .26), (3500, 500, .10)), 8, 10, 11, 302)
    op = curve((MARK, 0), (1.5, 1), (3.4, .7)); e = curve((.03, 0), (.7, .34), (1.47, 1), (2.6, .9), (3.4, .5))
    body = (oo * (1 - op) * 1.2 + ah * op) * e * .5
    top = ensemble("B5 D6 F#6", lambda f, k: (1, .14, .04)[k - 1] if k < 4 else 0, 6, 12, 5, 303) * curve((.7, 0), (1.5, 1), (3.4, .4)) * .07 * (.62 + .38 * np.sin(TAU * np.array([[3.1], [3.7]]) * T))
    bs = low("G2", curve((.1, 0), (1.2, .9), (2.5, .8), (3.3, .3)), .2) * .11 + low("G1", curve((.95, 0), (1.5, 1), (2.4, .8), (3.3, .2)), .4) * .16 + bloom("G1", .5) * .20
    br = spread(3000, 11000, 304) * .018
    gl = glass("D6", MARK, -.2, 1, .010) * .05 + glass("B5", LAND, -.45) * .05 + glass("F#6", LAND + .015, .45) * .05 + glass("A6", LAND + .03, 0) * .035
    lamps = wall("B6 D7 F#7 A6", 305) * .016; sh = glint("B6 F#7 D7", 306) * .020
    return master(body + top + bs + br + gl + lamps + sh, body * .75 + top * 1.5 + br + gl * 1.6 + lamps * 1.3 + sh * 1.6, 3.6, 8500, .8)


def horizon():
    """Sunrise: low strings, then warm horns (A flat, E flat, F and A flat) that crest with the bar. D flat major 9."""
    dark = lambda f, k: k ** -1.2 / (1 + (f / 650) ** 3); warm = lambda f, k: k ** -1.0 / (1 + (f / 3000) ** 3); ch = "Db3 Ab3 C4 Eb4 F4 Ab4"
    e = curve((0, 0), (.9, .55), (1.48, 1), (2.6, .9), (3.4, .45)); op = curve((MARK, 0), (1.48, 1), (2.4, .78), (3.4, .4))
    st = (ensemble(ch, dark, 7, 9, 5, 401) * (1 - op) + ensemble(ch, warm, 7, 9, 6, 402) * op) * e * .34
    horn = lambda f, k: k ** -.65 / (1 + (f / 1150) ** 4)
    h = (ensemble("Ab3", horn, 4, 4, 4, 403, .35) * curve((MARK - .03, 0), (.5, 1), (.95, .8), (1.3, 0)) + ensemble("Eb4", horn, 4, 4, 4, 404, .45) * curve((BAR - .02, 0), (1.02, .95), (1.45, .8), (1.8, 0))
         + ensemble("F4 Ab4", horn, 4, 4, 5, 405, .7) * curve((1.33, 0), (1.52, 1), (2.5, .8), (3.3, .2))) * .27
    bs = low("Db2", curve((0, 0), (1.1, .6), (1.5, 1), (2.6, .8), (3.3, .2)), .35) * .22 + bloom("Db2") * .24
    sw = spread(500, 4500, 406) * .022 + spread(4500, 12000, 407) * .008
    gl = glass("Ab5", MARK, .2, 1, .014) * .055 + glass("Db6", LAND, -.4) * .05 + glass("F6", LAND + .02, .4) * .05 + glass("Ab6", LAND + .04, .1) * .035
    lamps = wall("Ab6 Db7 F7 Eb7", 408) * .016; sh = glint("F7 Ab7 Db7", 409) * .013
    return master(st + h + bs + sw + gl + lamps + sh, st * .55 + h * .95 + sw + gl * 1.6 + lamps * 1.3 + sh * 1.5, 3.1, 8000)


def afterglow():
    """A few piano notes in a very big, warm room; a backwards one pulls into the chord. E major 9."""
    p = piano("B4", MARK, 1.0, -.35) * .30 + piano("F#5", .62, 1.1, .35) * .24 + piano("G#5", .9, 1.1, -.15) * .28
    for i, (nm, g) in enumerate((("E3", .55), ("B3", .42), ("D#4", .34), ("G#4", .34), ("B4", .32), ("F#5", .28))): p += piano(nm, LAND + i * .03, .75, (i / 2.5 - 1) * .7) * g
    p += piano("D#6", 2.05, .9, .5) * .13; p *= .8
    back = sum(piano(nm, LEN - LAND, 1.7, q)[:, ::-1] for nm, q in (("E4", -.7), ("B4", .7), ("F#5", 0))) * curve((0, 1), (LAND - .03, 1), (LAND, 0)) * .30
    bed = ensemble("E3 B3 D#4 F#4 G#4", lambda f, k: k ** -1.6 / (1 + (f / 2100) ** 2), 7, 9, 3, 501) * curve((.05, 0), (1.5, 1), (2.6, .95), (3.4, .5)) * .36
    bs = low("E2", curve((.7, 0), (1.5, 1), (2.6, .7), (3.3, .2)), .3) * .17 + bloom("E2") * .16 + bloom("E1", .7) * .12
    gl = glass("B5", MARK, -.3, 1, .006) * .045 + glass("F#6", .62, .4) * .022 + glass("G#6", .9, -.2) * .022 + glass("B6", LAND + .15, .5) * .03 + glass("D#7", 2.05, .5) * .02
    lamps = wall("B6 D#7 F#7 G#6", 502, 22) * .012; sh = glint("F#7 B7 D#7", 503) * .012; br = spread(2500, 10000, 504) * .009
    return master(p + back * .6 + bed + bs + gl + lamps + sh + br, p * 1.15 + back + bed * .6 + gl * 1.8 + lamps * 1.4 + sh * 1.6, 3.9, 8000, .55)


def deep_blue():
    """Under water, looking up: a dark chord clears, a long sliding voice rises, slow drops of light. A flat major 9."""
    ch = "Ab2 Eb3 G3 C4 Eb4 Bb4"
    murk = ensemble(ch, lambda f, k: k ** -1 / (1 + (f / 330) ** 3), 7, 11, 6, 601); clear = ensemble(ch, lambda f, k: k ** -1.2 / (1 + (f / 2700) ** 3), 7, 11, 6, 602)
    op = curve((.3, 0), (1.55, 1), (3.4, .8)); wob = 1 + .10 * np.sin(TAU * np.array([[.9], [1.1]]) * T)
    body = (murk * (1 - op) * 1.2 + clear * op) * wob * curve((0, 0), (.7, .6), (1.5, 1), (2.6, .95), (3.4, .5)) * .42
    g = curve((MARK, 0), (LAND, 1)); voice = np.zeros((2, N))
    for det, pn in ((-4, -.55), (0, 0), (4, .55)):
        f = hz("Eb4") * 2 ** (det / 1200) * (hz("C5") / hz("Eb4")) ** g * (1 + .006 * np.sin(TAU * 4.6 * T + det) * curve((1.3, 0), (2, 1))); ph = TAU * np.cumsum(f) / SR
        voice += place((np.sin(ph) + .25 * np.sin(2 * ph) + .09 * np.sin(3 * ph) + .03 * np.sin(4 * ph)) * curve((.3, 0), (.85, .7), (1.5, 1), (2.4, .5), (3.2, 0)) * .075, pn)
    dr = np.zeros((2, N))
    for nm, at, pn in (("Eb5", MARK, 0), ("G5", .85, -.7), ("Bb5", 1.12, .6), ("C6", LAND, -.25), ("Eb6", 1.80, .7), ("G6", 2.2, -.6)):
        dr += glass(nm, at, pn, 1.1, .010) * .085 + glass(nm, at + .19, -pn, 1.3, .010) * .028  # each drop has an echo on the other side
    bs = low("Ab1", curve((.1, 0), (1.0, .5), (1.5, 1), (2.6, .8), (3.3, .2)), .38) * .28 + bloom("Ab1", .45) * .22
    lamps = wall("Bb6 C7 Eb7 G6", 603, 20) * .012; sh = glint("Eb7 G7 C7", 604) * .013; br = spread(1500, 8000, 605) * .010
    return master(body + voice + dr * .8 + bs + lamps + sh + br, body * .6 + voice * 1.2 + dr * 2 + lamps * 1.6 + sh * 1.6, 3.6, 7500)


SOUNDS = dict(cinematic=cinematic, dreamy=dreamy, aurora=aurora, horizon=horizon, afterglow=afterglow, deep_blue=deep_blue)


def save(path, y):
    r = np.random.default_rng(9); d = (r.random(y.shape) - r.random(y.shape)) * np.minimum(1, np.abs(y) * 2000)  # dither, silent at the ends
    with wave.open(path, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(np.clip(np.round(y * 32767 + d), -32768, 32767).T.astype("<i2").tobytes())


if __name__ == "__main__":
    for name in sys.argv[2:] or SOUNDS: save(os.path.join(sys.argv[1], f"splash_{name}.wav"), SOUNDS[name]()); print("wrote", name, flush=True)
