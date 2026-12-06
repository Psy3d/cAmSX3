"""Five more takes on the Claude-inspired sting: order out of noise, warm, curious.
Same beats: 0.35 wordmark | 0.85-1.45 bar sweep | 1.45 resolve | 2.55 fade.
usage: python splash_claude_more.py <outdir>
"""
import sys, os
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from splash_variants import n, t, S, SR, env, fft_filter, pluck, bell, pan, finish

def warm_bed(L, R, freqs, start=0.2, attack=1.2, amp=0.035):
    e = env(start, attack, 2.45, 0.9)
    for i, f in enumerate(freqs):
        for d, side in ((-4, 0), (4, 1)):
            x = np.sin(2 * np.pi * f * 2 ** (d / 1200) * t) + 0.2 * np.sin(4 * np.pi * f * t)
            (L if side == 0 else R)[:] += x * e * amp / (1 + 0.2 * i)

def marimba(f, start, amp, decay=5.0):
    out = np.zeros(n); s = S(start); tt = np.arange(n - s) / SR
    x = np.sin(2 * np.pi * f * tt) + 0.25 * np.sin(2 * np.pi * 4 * f * tt) * np.exp(-tt * 30)
    out[s:] = amp * x * (1 - np.exp(-tt * 500)) * np.exp(-tt * decay)
    return out

def music_box(f, start, amp):
    out = np.zeros(n); s = S(start); tt = np.arange(n - s) / SR
    x = np.sin(2 * np.pi * f * tt) + 0.4 * np.sin(2 * np.pi * 2.76 * f * tt) * np.exp(-tt * 6)
    x += 0.15 * np.sin(2 * np.pi * 5.4 * f * tt) * np.exp(-tt * 12)
    out[s:] = amp * x * (1 - np.exp(-tt * 800)) * np.exp(-tt * 2.2)
    return out

# 1 -------------------------------------------------------------------------------------
def thinking(path):
    """Slower, deeper, more space. Soft marimba thoughts in D, fewer of them, longer gaps,
    settling into a calm Dmaj9."""
    rng = np.random.default_rng(5)
    L = np.zeros(n); R = np.zeros(n)
    scale = [293.66, 329.63, 369.99, 440.0, 493.88, 587.33, 659.25, 739.99]
    target = [293.66, 369.99, 440.0, 587.33, 659.25]
    count = 16
    for k in range(count):
        u = k / (count - 1); jit = (1 - u) ** 1.3
        st = 0.08 + u * 1.3 + jit * rng.uniform(-0.15, 0.15)
        f = rng.choice(scale) if rng.random() < jit else target[k % len(target)]
        a, b = pan(marimba(f, max(st, 0.03), 0.03 + 0.03 * u, decay=3.5 - u), 0.5 + rng.uniform(-0.4, 0.4) * jit)
        L += a; R += b
    warm_bed(L, R, [73.42, 146.83, 220.0, 277.18, 329.63], attack=1.4)
    for f, st in ((440.0, 0.38), (659.25, 0.62)):
        a, b = pan(bell(f, st, 0.035, ratio=2.0, index=0.4, decay=1.8), 0.5); L += a; R += b
    for f, p in ((146.83, 0.5), (220.0, 0.35), (277.18, 0.65), (329.63, 0.45), (440.0, 0.55)):
        a, b = pan(marimba(f, 1.45, 0.06, decay=1.0), p); L += a; R += b
    low = np.sin(2 * np.pi * 73.42 * t) * env(1.42, 0.25, 1.9, 0.9) * 0.09
    L += low; R += low
    finish(L, R, path, rv=(2.8, 0.42, 4500))

# 2 -------------------------------------------------------------------------------------
def constellation(path):
    """Spatial: glassy points of light flicker at the far left and right edges, then drift
    inward until they all meet in the centre on the resolve. Key of A."""
    rng = np.random.default_rng(9)
    L = np.zeros(n); R = np.zeros(n)
    scale = [880.0, 987.77, 1108.73, 1318.51, 1479.98, 1760.0, 1975.53, 2217.46]
    target = [880.0, 1108.73, 1318.51, 1760.0]
    count = 30
    for k in range(count):
        u = k / (count - 1); jit = (1 - u) ** 1.4
        st = 0.04 + u * 1.38 + jit * rng.uniform(-0.1, 0.1)
        f = rng.choice(scale) if rng.random() < jit else target[k % len(target)]
        side = 1 if k % 2 else -1
        p = 0.5 + side * 0.48 * (1 - u) ** 0.8          # edges -> centre
        x = bell(f, max(st, 0.02), 0.02 + 0.02 * u, ratio=3.01, index=0.7, decay=3.0)
        a, b = pan(x, p); L += a; R += b
    warm_bed(L, R, [110.0, 164.81, 220.0, 277.18, 329.63], amp=0.03)
    # Resolve: all in the centre, one clear chord of glass + a warm low A.
    for f in (440.0, 554.37, 659.25, 880.0, 1318.51):
        a, b = pan(bell(f, 1.45, 0.045, ratio=2.0, index=0.5, decay=1.3), 0.5); L += a; R += b
    low = np.sin(2 * np.pi * 55.0 * t) * env(1.42, 0.2, 1.9, 0.9) * 0.08
    L += low; R += low
    finish(L, R, path, rv=(3.0, 0.45, 7000))

# 3 -------------------------------------------------------------------------------------
def conversation(path):
    """Two voices: one on the left asks in short phrases, one on the right answers. They drift
    closer in time and pitch until they sing the same chord together in the middle. Key of G."""
    L = np.zeros(n); R = np.zeros(n)
    # (time, freq) phrases, left = question (rises), right = answer (falls then lifts)
    left = [(0.10, 392.0), (0.22, 440.0), (0.34, 587.33),
            (0.70, 493.88), (0.80, 587.33),
            (1.10, 587.33), (1.20, 659.25)]
    right = [(0.48, 587.33), (0.58, 493.88), (0.68, 440.0),
             (0.95, 493.88), (1.03, 392.0),
             (1.27, 587.33), (1.34, 659.25)]
    for st, f in left:
        u = st / 1.45
        a, b = pan(pluck(f, st, 0.05, decay=3.5, bright=0.8), 0.15 + 0.3 * u); L += a; R += b
    for st, f in right:
        u = st / 1.45
        a, b = pan(marimba(f, st, 0.05, decay=3.5), 0.85 - 0.3 * u); L += a; R += b
    warm_bed(L, R, [98.0, 146.83, 196.0, 246.94, 293.66], amp=0.03, attack=1.3)
    # Together: both timbres on the same Gmaj9 in the centre.
    for f in (196.0, 246.94, 293.66, 369.99, 440.0):
        a, b = pan(pluck(f, 1.45, 0.04, decay=1.1, bright=0.6), 0.45); L += a; R += b
        a, b = pan(marimba(f, 1.46, 0.04, decay=1.1), 0.55); L += a; R += b
    low = np.sin(2 * np.pi * 98.0 * t) * env(1.42, 0.2, 1.9, 0.9) * 0.07
    L += low; R += low
    finish(L, R, path, rv=(2.4, 0.38, 5500))

# 4 -------------------------------------------------------------------------------------
def noise_to_tone(path):
    """Neural bloom: starts as soft static grains, each grain slowly narrows into a pitch, the
    pitches find a chord, and the chord blooms. Key of E-flat."""
    rng = np.random.default_rng(31)
    L = np.zeros(n); R = np.zeros(n)
    chord = [155.56, 233.08, 311.13, 392.0, 466.16, 587.33, 698.46]
    count = 40
    for k in range(count):
        u = k / (count - 1)
        st = 0.03 + u * 1.4 + (1 - u) * rng.uniform(-0.05, 0.05)
        s = S(max(st, 0.0)); dur = 0.25 + 0.4 * u; e = min(s + S(dur), n)
        tt = np.arange(e - s) / SR
        f = chord[k % len(chord)] * (2 if rng.random() < 0.4 else 1)
        # noise burst band-passed around f; bandwidth shrinks as u grows -> grain becomes tone
        burst = rng.standard_normal(e - s)
        bw = f * (1.2 * (1 - u) + 0.02)
        sp = np.fft.rfft(burst); fr = np.fft.rfftfreq(len(burst), 1 / SR)
        g = np.exp(-((fr - f) / bw) ** 2)
        x = np.fft.irfft(sp * g, len(burst))
        x = x / (np.abs(x).max() + 1e-9)
        tone = np.sin(2 * np.pi * f * tt)
        x = (1 - u) * x + u * tone
        en = np.clip(tt / 0.01, 0, 1) * np.exp(-tt * (6 - 3 * u))
        a, b = pan(x * en * (0.02 + 0.03 * u), 0.5 + rng.uniform(-0.4, 0.4) * (1 - u))
        L[s:e] += a; R[s:e] += b
    warm_bed(L, R, [77.78, 155.56, 233.08, 311.13, 392.0], attack=1.3, amp=0.032)
    for f, p in ((155.56, 0.5), (233.08, 0.35), (311.13, 0.65), (392.0, 0.4), (587.33, 0.6)):
        a, b = pan(pluck(f, 1.45, 0.06, decay=1.0, bright=0.5), p); L += a; R += b
    a, b = pan(bell(1864.66, 1.47, 0.025, ratio=3.0, index=0.4, decay=1.5), 0.5); L += a; R += b
    low = np.sin(2 * np.pi * 77.78 * t) * env(1.42, 0.2, 1.9, 0.9) * 0.08
    L += low; R += low
    finish(L, R, path, rv=(2.6, 0.4, 5000))

# 5 -------------------------------------------------------------------------------------
def kind_spark(path):
    """Brighter and a little playful: music-box tones, the rising 'question' on the wordmark,
    a quick scatter that tidies itself into a run during the bar, and an upward 'answer' that
    lands on a bright, open chord. Key of C."""
    rng = np.random.default_rng(77)
    L = np.zeros(n); R = np.zeros(n)
    # light scatter 0-0.8
    scale = [523.25, 587.33, 659.25, 783.99, 880.0, 1046.5, 1174.66]
    for k in range(10):
        st = 0.05 + k * 0.075 + rng.uniform(-0.03, 0.03)
        a, b = pan(music_box(rng.choice(scale), st, 0.025), rng.uniform(0.1, 0.9)); L += a; R += b
    # question on wordmark
    for f, st in ((659.25, 0.36), (987.77, 0.52)):
        a, b = pan(music_box(f, st, 0.05), 0.5); L += a; R += b
    # tidy run during the sweep, spreading out like the bar
    run = [523.25, 659.25, 783.99, 1046.5, 1318.51, 1567.98]
    for k, f in enumerate(run):
        side = 1 if k % 2 else -1
        a, b = pan(music_box(f, 0.85 + k * 0.1, 0.04), 0.5 + side * 0.07 * k); L += a; R += b
    # answer: upward to the bright resolve
    for f, p in ((261.63, 0.5), (392.0, 0.35), (523.25, 0.65), (659.25, 0.45), (987.77, 0.55), (1174.66, 0.5)):
        a, b = pan(music_box(f, 1.45, 0.05), p); L += a; R += b
    warm_bed(L, R, [130.81, 196.0, 261.63, 329.63, 493.88], amp=0.028, attack=1.0)
    low = np.sin(2 * np.pi * 65.41 * t) * env(1.42, 0.2, 1.9, 0.9) * 0.07
    L += low; R += low
    finish(L, R, path, rv=(2.2, 0.36, 7500))

if __name__ == "__main__":
    out = sys.argv[1]
    thinking(os.path.join(out, "camsx3_splash_claude2_thinking.wav"))
    constellation(os.path.join(out, "camsx3_splash_claude3_constellation.wav"))
    conversation(os.path.join(out, "camsx3_splash_claude4_conversation.wav"))
    noise_to_tone(os.path.join(out, "camsx3_splash_claude5_noise_to_tone.wav"))
    kind_spark(os.path.join(out, "camsx3_splash_claude6_kind_spark.wav"))
