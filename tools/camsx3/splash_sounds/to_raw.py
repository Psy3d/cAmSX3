"""Resample the splash WAVs to 32 kHz 16-bit stereo and copy them into res/raw with neutral names."""
import sys, os, wave
import numpy as np

src, dst = sys.argv[1], sys.argv[2]
NAMES = {
    "camsx3_splash_claude_inspired.wav": "splash_resolve.wav",
    "camsx3_splash_claude2_thinking.wav": "splash_thinking.wav",
    "camsx3_splash_claude3_constellation.wav": "splash_constellation.wav",
    "camsx3_splash_claude4_conversation.wav": "splash_conversation.wav",
    "camsx3_splash_claude5_noise_to_tone.wav": "splash_bloom.wav",
    "camsx3_splash_claude6_kind_spark.wav": "splash_kind_spark.wav",
    "camsx3_splash_sting_draft.wav": "splash_dreamy.wav",
    "camsx3_splash_dreamcast_inspired.wav": "splash_swirl.wav",
    "camsx3_splash_ps3_inspired.wav": "splash_cinematic.wav",
    "camsx3_splash_arcade_inspired.wav": "splash_arcade.wav",
}
OUT_SR = 32000
total = 0
for a, b in NAMES.items():
    with wave.open(os.path.join(src, a)) as w:
        sr = w.getframerate()
        x = np.frombuffer(w.readframes(w.getnframes()), "<i2").reshape(-1, 2).astype(np.float64)
    m = int(round(len(x) * OUT_SR / sr))
    y = np.stack([np.fft.irfft(np.fft.rfft(x[:, c])[: m // 2 + 1], m) * (m / len(x)) for c in range(2)], 1)
    fade = int(0.02 * OUT_SR)  # kill any ringing at the very end
    y[-fade:] *= np.linspace(1, 0, fade)[:, None]
    p = os.path.join(dst, b)
    with wave.open(p, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(OUT_SR)
        w.writeframes(np.clip(y, -32768, 32767).astype("<i2").tobytes())
    total += os.path.getsize(p)
    print(b, os.path.getsize(p))
print("total", total)
