"""Cinematic, an original splash sting timed to CamBootSplash. Style-inspired only: no existing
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

if __name__ == "__main__":
    ps3_inspired(os.path.join(sys.argv[1], "camsx3_splash_ps3_inspired.wav"))
