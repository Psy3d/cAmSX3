"""cAmSX3 boot sounds: Aurora, Horizon, Afterglow and Deep Blue, all original (numpy only).

    python -I boot_sounds.py <out_dir> [name ...]

Made to sit with Dreamy (splash_sound.py) and Cinematic (splash_variants.py), the two the user liked best: a slow swell
out of silence, wide major ninth chords held to the end, a warm low note as the red bar completes, hardly any drums.
Splash: 0.35 s wordmark rises | 0.85-1.45 red bar | 2.55-2.9 fade. Writes 32 kHz stereo 16-bit WAVs, 3.4 s, for res/raw.
"""
import os, sys, wave
import numpy as np

SR, LEN, OUT_SR = 44100, 3.4, 32000
N = int(SR * LEN); T = np.arange(N) / SR; TAU = 2 * np.pi
LAND = 1.45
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
    """Smooth line through (time, level) points."""
    ts, vs = zip(*pts); i = np.clip(np.searchsorted(ts, T, 'right') - 1, 0, len(ts) - 2)
    ts, vs = np.array(ts), np.array(vs); u = np.clip((T - ts[i]) / (ts[i + 1] - ts[i]), 0, 1)
    return vs[i] + (vs[i + 1] - vs[i]) * u * u * (3 - 2 * u)


def ensemble(names, tone, voices=5, detune=6.0, vib=0.0, seed=1, width=0.9):
    """Many players per note, each a little out of tune in its own way. tone(freq, k) is a harmonic's level."""
    r = np.random.default_rng(seed); out = np.zeros((2, N))
    for j, nm in enumerate(names.split()):
        for v in range(voices):
            cents = (v - (voices - 1) / 2) * detune * 2 / max(1, voices - 1) + np.interp(T, np.linspace(0, LEN, 6), r.normal(0, detune * 0.35, 6))
            cents = cents + vib * np.sin(TAU * r.uniform(4.4, 5.4) * T + r.random() * 6)
            f = hz(nm); z = np.exp(1j * (TAU * np.cumsum(f * 2 ** (cents / 1200)) / SR + r.random() * 6)); w = np.ones(N, complex); x = np.zeros(N)
            for k in range(1, 40):
                if f * k > 9000: break
                w = w * z; g = tone(f * k, k)
                if g > 1e-4: x += g * w.imag
            p = (width * (2 * v / max(1, voices - 1) - 1) * (-1) ** j + 1) * np.pi / 4
            out[0] += x * np.cos(p); out[1] += x * np.sin(p)
    return out / voices


def vowel(*formants):
    """A sung vowel: (centre, width, level) peaks over a soft voice."""
    return lambda f, k: k ** -0.9 * (0.03 + sum(g * np.exp(-((f - c) / w) ** 2) for c, w, g in formants))


def strike(nm, at, decay=1.0, harm=6, soft=1.9, pan=0.0, attack=0.008):
    """A soft hammer on a string."""
    t = np.maximum(T - at, 0); f = hz(nm); x = np.zeros(N)
    for k in range(1, harm + 1):
        if f * k < 8000: x += np.sin(TAU * f * k * (1 + 0.0003 * k * k) * t) * np.exp(-t * decay * (0.7 + 0.45 * k)) / k ** soft
    x *= (T >= at) * np.minimum(t / attack, 1); a = (pan + 1) * np.pi / 4
    return np.stack([x * np.cos(a), x * np.sin(a)])


def air(lo, hi, seed):
    x = np.random.default_rng(seed).standard_normal((2, N)); x = filt(x, lo, hi)
    return x / np.sqrt((x ** 2).mean())


def sub(nm, env, over=0.18):
    x = np.sin(TAU * hz(nm) * T) + over * np.sin(TAU * 2 * hz(nm) * T)
    return np.stack([x, x]) * env


def hall(x, secs, dark, seed=60, lo=160):
    n = int(secs * SR); out = []; size = 1 << int(np.ceil(np.log2(N + n)))
    for c in (0, 1):
        ir = np.random.default_rng(seed + c).standard_normal(n) * np.exp(-np.arange(n) / SR * 6.9 / secs) * np.minimum(1, np.arange(n) / (0.02 * SR))
        ir = filt(ir, lo, dark); ir /= np.sqrt((ir ** 2).sum())
        out.append(np.fft.irfft(np.fft.rfft(x[c], size) * np.fft.rfft(ir, size), size)[:N])
    return np.stack(out)


def master(dry, wet, secs, dark):
    y = filt(dry + hall(wet, secs, dark), 32); y = y + 1.2 * filt(y, 2200)  # air
    w = int(0.4 * SR); p = np.convolve((y ** 2).mean(0), np.ones(w) / w, 'valid')
    y *= 0.195 / np.sqrt(p.max())
    y = np.tanh(y * 1.3) / 1.3; y *= min(1, 0.72 / np.abs(y).max())
    return y * curve((0, 0), (0.03, 1), (2.5, 1), (3.38, 0))


def aurora():
    """A far-off choir opens from 'oo' to 'ah' while light shimmers above it. G major 9."""
    ch = "G3 D4 F#4 A4 B4"
    oo = ensemble(ch, vowel((330, 130, 1), (780, 160, .35)), 6, 9, 9, 3); ah = ensemble(ch, vowel((680, 190, 1), (1120, 220, .7), (2700, 450, .22)), 6, 9, 11, 4)
    op = curve((0.4, 0), (1.55, 1), (3.4, .7)); e = curve((0.05, 0), (1.45, 1), (2.6, .9), (3.4, .5))
    body = (oo * (1 - op) * 1.2 + ah * op) * e * 0.5
    top = ensemble("B5 D6 F#6", lambda f, k: (1, .12)[k - 1] if k < 3 else 0, 5, 12, 5, 6) * curve((0.7, 0), (1.6, 1), (3.4, .4)) * 0.06
    top = top * (0.65 + 0.35 * np.sin(TAU * np.array([[3.1], [3.7]]) * T))
    low = sub("G1", curve((0.95, 0), (1.5, 1), (2.4, .8), (3.3, .2))) * 0.26 + sub("G2", curve((0.1, 0), (1.2, 1), (3.3, .5))) * 0.10
    br = air(3000, 9000, 8) * curve((0.2, 0), (1.4, 1), (2.4, .2), (3.3, 0)) * 0.022
    return master(body + low + br + top, body * 0.7 + top * 1.4 + br, 3.2, 6000)


def horizon():
    """The sun comes over the edge: low strings, then warm horns that crest with the bar. D flat major 9."""
    dark = lambda f, k: k ** -1.2 / (1 + (f / 650) ** 3); warm = lambda f, k: k ** -1.0 / (1 + (f / 2300) ** 4)
    ch = "Db3 Ab3 C4 Eb4 F4 Ab4"
    e = curve((0, 0), (0.9, .55), (1.5, 1), (2.6, .9), (3.4, .45)); op = curve((0.35, 0), (1.5, 1), (2.4, .75), (3.4, .35))
    st = (ensemble(ch, dark, 5, 9, 5, 11) * (1 - op) + ensemble(ch, warm, 5, 9, 6, 12) * op) * e * 0.34
    horn = lambda f, k: k ** -0.7 / (1 + (f / 900) ** 4)
    h = ensemble("Ab3", horn, 3, 4, 4, 13, .3) * curve((0.35, 0), (0.6, 1), (0.95, .8), (1.3, 0)) + ensemble("Eb4", horn, 3, 4, 4, 14, .3) * curve((0.85, 0), (1.1, .9), (1.45, .8), (1.8, 0)) \
        + ensemble("F4 Ab4", horn, 3, 4, 5, 15, .4) * curve((1.3, 0), (1.6, 1), (2.5, .8), (3.3, .2))
    h *= 0.24
    low = sub("Db2", curve((0.0, 0), (1.1, .6), (1.5, 1), (2.6, .8), (3.3, .2)), .3) * 0.30 + sub("Db1", curve((1.2, 0), (1.5, 1), (2.6, .4), (3.2, 0)), .5) * 0.12
    sw = air(500, 4000, 16) * curve((0.4, 0), (1.45, 1), (2.2, .15), (3.2, 0)) * 0.026
    return master(st + h + low + sw, st * .55 + h * .9 + sw, 2.9, 5000)


def afterglow():
    """A few piano notes in a very big, warm room; one of them, played backwards, pulls into the chord. E major 9."""
    p = strike("B4", .35, 1.0, pan=-.3) * .5 + strike("F#5", .62, 1.1, pan=.3) * .38 + strike("G#5", .9, 1.1, pan=-.1) * .42
    for i, (nm, g) in enumerate((("E3", .55), ("B3", .42), ("D#4", .34), ("G#4", .34), ("B4", .32), ("F#5", .28))): p += strike(nm, LAND + i * .035, .75, pan=(i / 2.5 - 1) * .5) * g
    p += strike("D#6", 2.05, .9, 3, pan=.45) * .12
    back = sum(strike(nm, N / SR - LAND, 1.7, 5, pan=q)[:, ::-1] for nm, q in (("E4", -.5), ("B4", .5), ("F#5", 0))) * (T < LAND) * .30
    bed = ensemble("E3 B3 D#4 F#4 G#4", lambda f, k: k ** -1.7 / (1 + (f / 1500) ** 2), 5, 8, 3, 21) * curve((0.1, 0), (1.5, 1), (2.6, .95), (3.4, .5)) * .34
    low = sub("E2", curve((0.7, 0), (1.5, 1), (2.6, .7), (3.3, .2)), .25) * .20 + sub("E1", curve((1.3, 0), (1.55, 1), (2.8, .2), (3.2, 0)), .5) * .13
    return master(p * .8 + back * .6 + bed + low, p * 1.1 + back + bed * .6, 3.8, 5200)


def deep_blue():
    """Under water, looking up: a dark chord clears as you rise, a long sliding voice, slow drops of light. A flat major 9."""
    ch = "Ab2 Eb3 G3 C4 Eb4 Bb4"
    murk = ensemble(ch, lambda f, k: k ** -1 / (1 + (f / 330) ** 3), 5, 11, 6, 31); clear = ensemble(ch, lambda f, k: k ** -1.25 / (1 + (f / 2000) ** 3), 5, 11, 6, 32)
    op = curve((0.3, 0), (1.6, 1), (3.4, .8)); wob = 1 + .10 * np.sin(TAU * np.array([[.9], [1.1]]) * T)
    body = (murk * (1 - op) * 1.2 + clear * op) * wob * curve((0, 0), (0.7, .6), (1.5, 1), (2.6, .95), (3.4, .5)) * .42
    g = curve((0.35, 0), (1.45, 1)); f = hz("Eb4") * (hz("C5") / hz("Eb4")) ** g * (1 + .006 * np.sin(TAU * 4.6 * T) * curve((1.3, 0), (2, 1)))
    ph = TAU * np.cumsum(f) / SR; v = (np.sin(ph) + .22 * np.sin(2 * ph) + .06 * np.sin(3 * ph)) * curve((0.3, 0), (0.9, .7), (1.6, 1), (2.4, .5), (3.2, 0)) * .15
    v = np.stack([v * .8, v]); dr = np.zeros((2, N))
    for nm, at, p in (("G5", .85, -.6), ("Bb5", 1.12, .5), ("C6", LAND, -.2), ("Eb6", 1.80, .6), ("G6", 2.2, -.5)): dr += strike(nm, at, 1.6, 2, 2.2, p, .012) * .11
    low = sub("Ab1", curve((0.1, 0), (1.0, .5), (1.5, 1), (2.6, .8), (3.3, .2)), .25) * .30
    return master(body + v + dr * .7 + low, body * .6 + v * 1.1 + dr * 2, 3.4, 5500)


SOUNDS = dict(aurora=aurora, horizon=horizon, afterglow=afterglow, deep_blue=deep_blue)


def save(path, y):
    m = int(N * OUT_SR / SR) // 2 * 2
    z = np.stack([np.fft.irfft(np.fft.rfft(c)[:m // 2 + 1], m) * (m / N) for c in y]); z[:, -640:] *= np.linspace(1, 0, 640)
    with wave.open(path, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(OUT_SR)
        w.writeframes((np.clip(z.T, -1, 1) * 32767).astype("<i2").tobytes())


if __name__ == "__main__":
    for name in sys.argv[2:] or SOUNDS: save(os.path.join(sys.argv[1], f"splash_{name}.wav"), SOUNDS[name]())