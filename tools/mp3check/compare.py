#!/usr/bin/env python3
"""For tools/check-mp3.sh. make: writes test sounds as raw 16-bit. compare: sets what a decoder made of an
MP3 file against the sound it was made from: where the sound begins, its level and how far above the error it is."""
import sys
import numpy as np


def sound(kind, rate, channels, seconds=4):
    n = rate * seconds
    t = np.arange(n) / rate
    if kind == "tone":
        left = 12000 * np.sin(2 * np.pi * 440 * t)
    elif kind == "chord":
        left = 5000 * np.sin(2 * np.pi * 220 * t) + 4000 * np.sin(2 * np.pi * 1870 * t) + 2500 * np.sin(2 * np.pi * 7300 * t) + 1500 * np.sin(2 * np.pi * 12100 * t)
    elif kind == "sweep":
        left = 10000 * np.sin(2 * np.pi * (50 * t + (min(rate / 2, 16000) - 50) / (2 * seconds) * t * t))
    elif kind == "noise":
        rng = np.random.default_rng(7)
        left = np.convolve(rng.normal(0, 6000, n), np.ones(8) / 8, mode="same")
    elif kind == "clicks":
        left = 3000 * np.sin(2 * np.pi * 330 * t)
        left[:: rate // 4] += 20000
    else:
        raise SystemExit("unknown sound " + kind)
    if channels == 1:
        return np.clip(left, -32768, 32767).astype("<i2")
    right = np.roll(left, rate // 100) * 0.6
    return np.clip(np.stack([left, right], axis=1), -32768, 32767).astype("<i2").reshape(-1)


if sys.argv[1] == "make":
    kind, rate, channels, path = sys.argv[2], int(sys.argv[3]), int(sys.argv[4]), sys.argv[5]
    sound(kind, rate, channels).tofile(path)
else:
    original = np.fromfile(sys.argv[2], dtype="<i2").astype(np.float64)
    decoded = np.fromfile(sys.argv[3], dtype="<i2").astype(np.float64)
    channels = int(sys.argv[4])
    original = original.reshape(-1, channels)
    decoded = decoded.reshape(-1, channels)
    # Where the sound begins in what was decoded: the shift at which the first channel agrees best.
    probe = original[:20000, 0]
    best, lag = -1.0, 0
    for shift in range(0, 2400):
        piece = decoded[shift:shift + len(probe), 0]
        if len(piece) < len(probe):
            break
        score = float(np.dot(probe, piece))
        if score > best:
            best, lag = score, shift
    # A steady tone agrees with itself a whole number of waves later as well: there the place is given.
    if len(sys.argv) > 7:
        lag = int(sys.argv[7])
    n = min(len(original), len(decoded) - lag)
    a = original[:n]
    b = decoded[lag:lag + n]
    gain = float((a * b).sum() / (a * a).sum())
    error = b - a
    snr = 10 * np.log10((a * a).sum() / (error * error).sum())
    print("late by %d samples; decoded %d samples for %d; level %.4f; %.1f dB above its error" % (lag, len(decoded), len(original), gain, snr))
    wanted = float(sys.argv[5])
    slack = float(sys.argv[6]) if len(sys.argv) > 6 else 0.02
    ok = n == len(original) and abs(gain - 1) < slack and snr >= wanted
    sys.exit(0 if ok else 1)
