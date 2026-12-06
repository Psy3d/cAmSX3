"""Dreamy intro sting timed to CamBootSplash (2.9 s visual, short tail after).

Beats (ms): 0 scene fades in | 350 wordmark rises | 850-1450 red bar sweeps out from centre
| hold | 2550-2900 fade out.
"""
import sys, wave
import numpy as np

SR = 48000
LEN = 3.4  # 2.9 s visual + tail so the reverb doesn't clip abruptly
n = int(SR * LEN)
t = np.arange(n) / SR
rng = np.random.default_rng(7)

def env_adsr(start, attack, hold_end, release):
    e = np.zeros(n)
    a0, a1 = int(start * SR), int((start + attack) * SR)
    h1, r1 = int(hold_end * SR), int((hold_end + release) * SR)
    e[a0:a1] = np.sin(np.linspace(0, np.pi / 2, a1 - a0)) ** 2
    e[a1:h1] = 1.0
    r1 = min(r1, n)
    e[h1:r1] = np.cos(np.linspace(0, np.pi / 2, r1 - h1)) ** 2
    return e

L = np.zeros(n); R = np.zeros(n)

# 1. Pad: Dmaj9 (D3 A3 E4 F#4 C#5), detuned pairs, slow swell from 0, gone by ~3.1 s.
pad_notes = [146.83, 220.00, 329.63, 369.99, 554.37]
pad_env = env_adsr(0.0, 0.9, 2.45, 0.75)
for i, f in enumerate(pad_notes):
    for det, side in ((-0.18, 0), (0.18, 1)):
        ff = f * 2 ** (det / 12 * 0.5)
        vib = 1 + 0.002 * np.sin(2 * np.pi * (0.35 + 0.1 * i) * t)
        ph = 2 * np.cumsum(np.pi * ff * vib / SR)
        tone = np.sin(ph) + 0.25 * np.sin(2 * ph) + 0.08 * np.sin(3 * ph)
        amp = 0.055 / (1 + 0.25 * i)
        (L if side == 0 else R)[:] += amp * tone * pad_env

# 2. Air: band-limited noise breath under the fade-in.
noise = rng.standard_normal(n)
spec = np.fft.rfft(noise)
freqs = np.fft.rfftfreq(n, 1 / SR)
spec *= np.exp(-((freqs - 4000) / 2500) ** 2)
air = np.fft.irfft(spec, n)
air /= np.abs(air).max()
air_env = env_adsr(0.0, 0.6, 1.0, 1.2) * 0.035
L += air * air_env; R += np.roll(air, 900) * air_env

# 3. Wordmark rise at 0.35 s: soft rising shimmer (sine glide D5 -> A5, fifth above).
def glide(start, dur, f0, f1, amp):
    out = np.zeros(n)
    s, e = int(start * SR), int((start + dur + 0.6) * SR)
    tt = np.arange(e - s) / SR
    f = np.where(tt < dur, f0 * (f1 / f0) ** (tt / dur), f1)
    ph = 2 * np.pi * np.cumsum(f) / SR
    en = np.minimum(tt / dur, 1) ** 1.5 * np.exp(-np.maximum(tt - dur, 0) * 4)
    out[s:e] = amp * np.sin(ph) * en
    return out
rise = glide(0.35, 0.7, 587.33, 880.0, 0.05) + glide(0.35, 0.7, 880.0, 1318.51, 0.025)
L += rise; R += rise

# 4. Red bar sweep 0.85-1.45 s: bell arpeggio spreading from centre to both sides.
def bell(f, start, amp):
    out = np.zeros(n)
    s = int(start * SR)
    tt = np.arange(n - s) / SR
    mod = 1.2 * np.exp(-tt * 6) * np.sin(2 * np.pi * f * 3.5 * tt)
    tone = np.sin(2 * np.pi * f * tt + mod)
    tone += 0.3 * np.sin(2 * np.pi * f * 2.0 * tt) * np.exp(-tt * 3)
    en = (1 - np.exp(-tt * 400)) * np.exp(-tt * 1.8)
    out[s:] = amp * tone * en
    return out
arp = [880.00, 1108.73, 1318.51, 1479.98, 1760.00, 2217.46]
for k, f in enumerate(arp):
    st = 0.85 + k * 0.1
    pan = 0.5 + (0.42 * k / (len(arp) - 1)) * (1 if k % 2 else -1)  # centre -> outward
    b = bell(f, st, 0.07 / (1 + 0.15 * k))
    L += b * np.cos(pan * np.pi / 2); R += b * np.sin(pan * np.pi / 2)

# 5. Low bloom when the bar completes (1.45 s): D2 sub warmth.
bloom = np.sin(2 * np.pi * 73.42 * t) * env_adsr(1.40, 0.25, 1.9, 0.9) * 0.06
L += bloom; R += bloom

# Reverb: convolve with a decaying stereo noise impulse (~2.2 s), FFT based.
def reverb(x, seed, decay=2.2, mix=0.38):
    ir_len = int(SR * decay)
    r = np.random.default_rng(seed).standard_normal(ir_len)
    r *= np.exp(-np.arange(ir_len) / SR * 6.9 / decay)
    sp = np.fft.rfft(r); fr = np.fft.rfftfreq(ir_len, 1 / SR)
    r = np.fft.irfft(sp * (1 / (1 + (fr / 6000) ** 2)), ir_len)  # darker tail
    r /= np.sqrt((r ** 2).sum())
    m = len(x) + ir_len
    y = np.fft.irfft(np.fft.rfft(x, m) * np.fft.rfft(r, m), m)[: len(x)]
    return (1 - mix) * x + mix * y * 0.9
L, R = reverb(L, 1), reverb(R, 2)

# Master: follow the visual fade-out (2.55-2.9 s) loosely, then let the tail die by LEN.
master = np.ones(n)
f0, f1 = int(2.55 * SR), n
master[f0:f1] = np.cos(np.linspace(0, np.pi / 2, f1 - f0)) ** 1.5
fade_in = int(0.01 * SR); master[:fade_in] *= np.linspace(0, 1, fade_in)
L *= master; R *= master
peak = max(np.abs(L).max(), np.abs(R).max())
L, R = L / peak * 0.7, R / peak * 0.7  # about -3 dBFS, gentle

out = np.stack([L, R], 1)
pcm = (out * 32767).astype("<i2")
with wave.open(sys.argv[1], "wb") as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
    w.writeframes(pcm.tobytes())
print("wrote", sys.argv[1], f"{LEN:.2f}s")
