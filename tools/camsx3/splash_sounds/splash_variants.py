"""Four original splash stings timed to CamBootSplash. Style-inspired only: no existing
startup sound or melody is reproduced.

Beats (s): 0 fade-in | 0.35 wordmark rises | 0.85-1.45 red bar sweeps out | hold | 2.55-2.9 fade.
usage: python splash_variants.py <outdir>
"""
import sys, os, wave
import numpy as np

SR = 48000
LEN = 3.4
n = int(SR * LEN)
t = np.arange(n) / SR

def S(sec): return int(sec * SR)

def env(start, attack, hold_end, release, curve=2):
    e = np.zeros(n)
    a0, a1 = S(start), S(start + attack)
    h1, r1 = S(hold_end), min(S(hold_end + release), n)
    if a1 > a0: e[a0:a1] = np.sin(np.linspace(0, np.pi / 2, a1 - a0)) ** curve
    e[a1:h1] = 1.0
    if r1 > h1: e[h1:r1] = np.cos(np.linspace(0, np.pi / 2, r1 - h1)) ** curve
    return e

def fft_filter(x, lo=None, hi=None):
    sp = np.fft.rfft(x); fr = np.fft.rfftfreq(len(x), 1 / SR)
    g = np.ones_like(fr)
    if hi: g *= 1 / np.sqrt(1 + (fr / hi) ** 4)
    if lo: g *= 1 / np.sqrt(1 + (lo / np.maximum(fr, 1)) ** 4)
    return np.fft.irfft(sp * g, len(x))

def saw(f, phase_mod=None, harmonics=24):
    out = np.zeros(n)
    ph = 2 * np.pi * f * t if phase_mod is None else phase_mod
    for k in range(1, harmonics + 1):
        if f * k > SR / 2.2: break
        out += np.sin(k * ph) / k
    return out * 0.55

def square(f, duty=0.5):
    ph = (f * t) % 1.0
    return np.where(ph < duty, 1.0, -1.0)

def pluck(f, start, amp, decay=3.0, bright=1.0, n_end=None):
    out = np.zeros(n)
    s = S(start)
    tt = np.arange(n - s) / SR
    tone = np.sin(2 * np.pi * f * tt) + 0.35 * bright * np.sin(2 * np.pi * 2 * f * tt) * np.exp(-tt * 8)
    tone += 0.12 * bright * np.sin(2 * np.pi * 3 * f * tt) * np.exp(-tt * 14)
    out[s:] = amp * tone * (1 - np.exp(-tt * 300)) * np.exp(-tt * decay)
    return out

def bell(f, start, amp, ratio=3.5, index=1.2, decay=1.8):
    out = np.zeros(n)
    s = S(start)
    tt = np.arange(n - s) / SR
    mod = index * np.exp(-tt * 6) * np.sin(2 * np.pi * f * ratio * tt)
    tone = np.sin(2 * np.pi * f * tt + mod) + 0.3 * np.sin(2 * np.pi * 2 * f * tt) * np.exp(-tt * 3)
    out[s:] = amp * tone * (1 - np.exp(-tt * 400)) * np.exp(-tt * decay)
    return out

def pan(x, p):  # p in [0,1], may be an array
    return x * np.cos(p * np.pi / 2), x * np.sin(p * np.pi / 2)

def reverb(x, seed, decay=2.2, mix=0.35, dark=6000):
    ir_len = S(decay)
    r = np.random.default_rng(seed).standard_normal(ir_len)
    r *= np.exp(-np.arange(ir_len) / SR * 6.9 / decay)
    fr = np.fft.rfftfreq(ir_len, 1 / SR)
    r = np.fft.irfft(np.fft.rfft(r) / (1 + (fr / dark) ** 2), ir_len)
    r /= np.sqrt((r ** 2).sum())
    m = len(x) + ir_len
    y = np.fft.irfft(np.fft.rfft(x, m) * np.fft.rfft(r, m), m)[: len(x)]
    return (1 - mix) * x + mix * y * 0.9

def finish(L, R, path, rv=(2.2, 0.35, 6000), fade_from=2.55):
    L, R = reverb(L, 1, *rv), reverb(R, 2, *rv)
    m = np.ones(n)
    m[S(fade_from):] = np.cos(np.linspace(0, np.pi / 2, n - S(fade_from))) ** 1.5
    m[:S(0.008)] *= np.linspace(0, 1, S(0.008))
    L, R = L * m, R * m
    peak = max(np.abs(L).max(), np.abs(R).max())
    out = np.stack([L, R], 1) / peak * 0.7
    with wave.open(path, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((out * 32767).astype("<i2").tobytes())
    print("wrote", path)

def hz(semitones_from_a4): return 440.0 * 2 ** (semitones_from_a4 / 12)

# ---------------------------------------------------------------------------------------
def dreamcast_inspired(path):
    """Late-90s optimism: bright glassy FM, a spiral swirl that circles the stereo field,
    then a sparkling upward major-add9 burst. Key of E."""
    rng = np.random.default_rng(11)
    L = np.zeros(n); R = np.zeros(n)
    # Swirl: airy noise + glass tone circling L/R faster and faster, rising in pitch.
    swirl_env = env(0.0, 0.5, 1.0, 0.6)
    rate = 1.5 + 5 * np.clip(t / 1.2, 0, 1)
    circ = 0.5 + 0.45 * np.sin(2 * np.pi * np.cumsum(rate) / SR)
    air = fft_filter(rng.standard_normal(n), lo=2500, hi=9000)
    air /= np.abs(air).max()
    glass_f = 659.25 * 2 ** (np.clip(t / 1.0, 0, 1))  # E5 gliding up an octave
    glass = np.sin(2 * np.pi * np.cumsum(glass_f) / SR + 0.8 * np.sin(2 * np.pi * np.cumsum(glass_f * 2) / SR))
    a, b = pan((0.05 * air + 0.06 * glass) * swirl_env, circ)
    L += a; R += b
    # Bright pad: E major add9 with chorus, from 0.3 s.
    pad_env = env(0.3, 0.6, 2.45, 0.8)
    for i, f in enumerate([164.81, 246.94, 329.63, 369.99, 415.30, 493.88]):
        for d, side in ((-6, 0), (6, 1)):
            x = fft_filter(saw(f * 2 ** (d / 1200)), hi=2800) * pad_env * 0.05 / (1 + 0.15 * i)
            (L if side == 0 else R)[:] += x
    # Sweep: bright FM sparkle burst, quick upward run 0.85-1.45 (E major pentatonic).
    run = [659.25, 739.99, 830.61, 987.77, 1108.73, 1318.51, 1479.98, 1661.22, 1975.53]
    for k, f in enumerate(run):
        st = 0.85 + k * 0.6 / len(run)
        x = bell(f, st, 0.06, ratio=2.0, index=1.8, decay=2.4)
        a, b = pan(x, 0.15 + 0.7 * ((k * 0.37) % 1))
        L += a; R += b
    # Landing chime at 1.45: stacked E6+B6 bells.
    for f, p in ((1318.51, 0.35), (1975.53, 0.65), (2637.02, 0.5)):
        a, b = pan(bell(f, 1.45, 0.07, ratio=3.0, index=1.0, decay=1.4), p)
        L += a; R += b
    finish(L, R, path, rv=(2.6, 0.4, 8000))

# ---------------------------------------------------------------------------------------
def ps3_inspired(path):
    """Cinematic and calm: a deep sub swell, a wide string-like ensemble that slowly opens,
    a filtered 'wave' whoosh, and a single soft high glint. Key of B-flat."""
    rng = np.random.default_rng(23)
    L = np.zeros(n); R = np.zeros(n)
    # Sub swell from silence.
    sub = np.sin(2 * np.pi * 58.27 * t) * env(0.0, 1.2, 2.3, 1.0) * 0.12
    L += sub; R += sub
    # Ensemble: Bb major 9 voicing, many detuned saws, opened by crossfading filters.
    chord = [116.54, 174.61, 233.08, 293.66, 349.23, 523.25]
    dark = np.zeros(n); bright = np.zeros(n); darkR = np.zeros(n); brightR = np.zeros(n)
    for i, f in enumerate(chord):
        for j, d in enumerate((-9, -3, 4, 10)):
            vib = 2 * np.pi * np.cumsum(f * 2 ** (d / 1200) * (1 + 0.0015 * np.sin(2 * np.pi * (4.7 + j * 0.3) * t))) / SR
            x = saw(f, phase_mod=vib, harmonics=16) * 0.035 / (1 + 0.1 * i)
            if j % 2 == 0: dark += x
            else: darkR += x
    bright, brightR = fft_filter(dark, hi=3500), fft_filter(darkR, hi=3500)
    dark, darkR = fft_filter(dark, hi=500), fft_filter(darkR, hi=500)
    open_ = np.clip((t - 0.35) / 1.1, 0, 1) ** 1.5  # opens as the wordmark rises, full at bar end
    ens_env = env(0.1, 0.9, 2.4, 1.0)
    L += (dark * (1 - open_) + bright * open_) * ens_env
    R += (darkR * (1 - open_) + brightR * open_) * ens_env
    # Wave whoosh: noise through a band that rises then falls, swept left to right with the bar.
    noise = rng.standard_normal(n)
    bands = [fft_filter(noise, lo=c * 0.6, hi=c * 1.6) for c in (300, 800, 2000, 4500)]
    centers = [0.55, 0.95, 1.25, 1.55]
    w = np.zeros(n)
    for bnd, c in zip(bands, centers):
        w += bnd / np.abs(bnd).max() * np.exp(-((t - c) / 0.28) ** 2)
    a, b = pan(w * 0.05, np.clip(0.2 + (t - 0.6) * 0.6, 0.1, 0.9))
    L += a; R += b
    # Single glint as the bar completes.
    for f, p in ((1864.66, 0.45), (2793.83, 0.6)):
        a, b = pan(bell(f, 1.45, 0.035, ratio=4.0, index=0.6, decay=1.3), p)
        L += a; R += b
    finish(L, R, path, rv=(3.0, 0.45, 5000))

# ---------------------------------------------------------------------------------------
def arcade_inspired(path):
    """Cabinet power-on: a coin-style blip, square-wave arpeggios racing up with the bar,
    and a chunky vibrato chord stab. 8-bit crunch, short room. Key of D."""
    L = np.zeros(n); R = np.zeros(n)
    def note(f, start, dur, amp, duty=0.5, vib=0.0, p=0.5):
        s, e = S(start), min(S(start + dur), n)
        tt = np.arange(e - s) / SR
        ff = f * (1 + vib * np.sin(2 * np.pi * 6 * tt) * np.clip(tt / 0.15, 0, 1))
        ph = np.cumsum(ff) / SR % 1.0
        x = np.where(ph < duty, 1.0, -1.0) * amp
        x *= np.clip(tt / 0.003, 0, 1) * np.clip((tt[-1] - tt) / 0.01 + 0.0, 0, 1) if len(tt) else 1
        a, b = pan(x, p)
        L[s:e] += a; R[s:e] += b
    # Power hum + low drone fade-in (cabinet CRT warming up).
    hum = (np.sin(2 * np.pi * 60 * t) + 0.3 * np.sin(2 * np.pi * 120 * t)) * env(0.0, 0.3, 0.6, 0.4) * 0.05
    L += hum; R += hum
    # Coin-style blip at the wordmark (0.35): two quick rising tones, own interval.
    note(1174.66, 0.35, 0.06, 0.10, duty=0.25)
    note(1567.98, 0.41, 0.22, 0.10, duty=0.25, vib=0.01)
    # Bass pulses under it.
    for k, f in enumerate([73.42, 73.42, 110.0, 146.83]):
        note(f, 0.55 + k * 0.15, 0.12, 0.10, duty=0.5)
    # Arpeggio racing up during the bar sweep, alternating left/right.
    arp = [293.66, 369.99, 440.0, 587.33, 739.99, 880.0, 1174.66, 1479.98, 1760.0, 2349.32]
    for k, f in enumerate(arp):
        note(f, 0.85 + k * 0.06, 0.07, 0.07, duty=0.125 if k % 2 else 0.25, p=0.3 if k % 2 else 0.7)
    # Chord stab at bar completion, with vibrato, held through the hold.
    for f, p, d in ((293.66, 0.5, 0.5), (369.99, 0.3, 0.25), (440.0, 0.7, 0.25), (587.33, 0.5, 0.125), (146.83, 0.5, 0.5)):
        note(f, 1.47, 1.15, 0.055, duty=d, vib=0.006, p=p)
    # Decay the stab, then bitcrush-ish quantize the whole thing for 8-bit grit.
    stab_env = np.ones(n); s = S(1.47)
    stab_env[s:] = np.exp(-(t[s:] - 1.47) * 1.1)
    L *= stab_env; R *= stab_env
    q = 2 ** 6
    L = np.round(L / np.abs(L).max() * q) / q; R = np.round(R / np.abs(R).max() * q) / q
    L, R = fft_filter(L, hi=9000), fft_filter(R, hi=9000)
    finish(L, R, path, rv=(0.8, 0.18, 7000))

# ---------------------------------------------------------------------------------------
def claude_inspired(path):
    """Order out of noise: scattered, quiet pentatonic plucks (thoughts) drift at random,
    slowly fall into rhythm and pitch with each other, and resolve into one warm, open
    chord as the bar completes. Gentle, curious, warm, never showy. Key of F."""
    rng = np.random.default_rng(42)
    L = np.zeros(n); R = np.zeros(n)
    scale = [349.23, 392.0, 440.0, 523.25, 587.33, 698.46, 783.99, 880.0, 1046.5]
    # Thoughts: random times/pitches early, converging onto a steady 1/12 s grid of chord tones.
    target = [349.23, 440.0, 523.25, 698.46, 880.0, 1046.5]
    count = 26
    for k in range(count):
        u = k / (count - 1)              # 0 = scattered, 1 = aligned
        jitter = (1 - u) ** 1.5
        st = 0.05 + u * 1.35 + jitter * rng.uniform(-0.12, 0.12)
        f = rng.choice(scale) if rng.random() < jitter else target[k % len(target)]
        amp = 0.02 + 0.035 * u
        x = pluck(f, max(st, 0.02), amp, decay=4.0 - 1.5 * u, bright=0.5 + 0.5 * u)
        a, b = pan(x, 0.5 + (rng.uniform(-0.45, 0.45) * jitter))
        L += a; R += b
    # A warm bed that is barely there at first and grows with the alignment.
    bed_env = env(0.2, 1.2, 2.45, 0.9)
    for i, f in enumerate([87.31, 130.81, 174.61, 220.0, 261.63, 329.63]):
        for d, side in ((-4, 0), (4, 1)):
            x = np.sin(2 * np.pi * f * 2 ** (d / 1200) * t)
            x += 0.2 * np.sin(4 * np.pi * f * t) + 0.06 * np.sin(6 * np.pi * f * t)
            (L if side == 0 else R)[:] += x * bed_env * 0.035 / (1 + 0.2 * i)
    # Wordmark: a single soft rising fifth (C5 -> G5... as two notes, a question).
    for f, st in ((523.25, 0.38), (783.99, 0.58)):
        a, b = pan(bell(f, st, 0.04, ratio=2.0, index=0.5, decay=2.0), 0.5)
        L += a; R += b
    # Resolution at 1.45: the answer. Open Fmaj9 bloom, a warm low F, and one high glint.
    for f, p in ((174.61, 0.5), (261.63, 0.35), (329.63, 0.65), (392.0, 0.4), (523.25, 0.6)):
        a, b = pan(pluck(f, 1.45, 0.06, decay=1.1, bright=0.6), p)
        L += a; R += b
    low = np.sin(2 * np.pi * 87.31 * t) * env(1.42, 0.2, 1.9, 0.9) * 0.08
    L += low; R += low
    a, b = pan(bell(2093.0, 1.47, 0.025, ratio=3.0, index=0.4, decay=1.6), 0.55)
    L += a; R += b
    finish(L, R, path, rv=(2.4, 0.38, 5500))

if __name__ == "__main__":
    out = sys.argv[1]
    dreamcast_inspired(os.path.join(out, "camsx3_splash_dreamcast_inspired.wav"))
    ps3_inspired(os.path.join(out, "camsx3_splash_ps3_inspired.wav"))
    arcade_inspired(os.path.join(out, "camsx3_splash_arcade_inspired.wav"))
    claude_inspired(os.path.join(out, "camsx3_splash_claude_inspired.wav"))
