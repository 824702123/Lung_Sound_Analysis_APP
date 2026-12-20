"""Create small synthetic WAV files for local pipeline smoke tests. Not medical data."""
from __future__ import annotations

import math
import pathlib
import random
import struct
import wave

ROOT = pathlib.Path(__file__).resolve().parents[1]
OUT = ROOT / "testdata"
OUT.mkdir(exist_ok=True)


def make_wav(path: pathlib.Path, seconds: float, sample_rate: int = 16_000) -> None:
    random.seed(11)
    frames = bytearray()
    n = int(seconds * sample_rate)
    for i in range(n):
        t = i / sample_rate
        envelope = 0.55 + 0.45 * math.sin(2 * math.pi * 0.22 * t)
        value = envelope * (
            0.18 * math.sin(2 * math.pi * 220 * t)
            + 0.09 * math.sin(2 * math.pi * 900 * t)
            + 0.04 * math.sin(2 * math.pi * 1500 * t)
        )
        value += 0.01 * (random.random() * 2 - 1)
        sample = max(-32768, min(32767, int(value * 32767)))
        frames += struct.pack("<h", sample)
    with wave.open(str(path), "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(sample_rate)
        handle.writeframes(frames)
    print(path, path.stat().st_size, "bytes")


if __name__ == "__main__":
    make_wav(OUT / "synthetic_25s_16k.wav", 25.0)
    make_wav(OUT / "synthetic_7s_16k.wav", 7.0)
