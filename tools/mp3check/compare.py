#!/usr/bin/env python3
"""For tools/check-mp3.sh. make: writes test sounds as raw 16-bit. compare: sets what a decoder made of an
MP3 file against the sound it was made from: where the sound begins, its level and how far above the error it is."""
import sys
import numpy as np


def attack_places(rate, seconds=4):
    """Where the bursts of the "attacks" sound begin, in samples."""
    return [int(rate * (0.3 + 0.37 * k)) + 131 * k for k in range(int((seconds - 0.4) / 0.37))]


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
    elif kind == "attacks":
        # Sharp starts out of near silence, as castanets or a snare make them: a quiet tone, and at
        # places that do not line up with the format's frames a burst of noise that dies away.
        rng = np.random.default_rng(23)
        left = 100 * np.sin(2 * np.pi * 1000 * t)
        for at in attack_places(rate, seconds):
            # Mostly below a quarter of the sample rate, as struck things are; white noise would lose
            # a sixth of itself to what a bit rate leaves out at the top, and that would be all one read.
            burst = np.convolve(rng.normal(0, 16000, rate // 20), np.ones(4) / 4, mode="same") * np.exp(-np.arange(rate // 20) / (rate / 400))
            left[at:at + len(burst)] += burst[:n - at]
    elif kind in ("music", "middle"):
        # Something shaped like music: chords of notes with many overtones that fall away upwards and
        # die away in time, a beat of short noise bursts, and a hiss that falls away upwards too.
        rng = np.random.default_rng(11)
        left = np.zeros(n)
        notes = [110.0, 138.6, 164.8, 220.0, 277.2, 329.6, 440.0]
        for beat in range(seconds * 2):
            start = beat * rate // 2
            length = min(rate // 2 + rate // 8, n - start)
            tt = np.arange(length) / rate
            for f0 in rng.choice(notes, 3, replace=False):
                for k in range(1, 41):
                    if f0 * k > 15000:
                        break
                    left[start:start + length] += 2500 / k ** 1.2 * np.sin(2 * np.pi * f0 * k * tt + rng.uniform(0, 6.28)) * np.exp(-3 * tt)
            burst = rng.normal(0, 4000, rate // 40) * np.exp(-np.arange(rate // 40) / (rate / 200))
            left[start:start + len(burst)] += burst[:n - start]
        hiss = np.cumsum(rng.normal(0, 1, n))
        hiss -= np.convolve(hiss, np.ones(2000) / 2000, mode="same")
        left += 300 * hiss / np.abs(hiss).max()
    else:
        raise SystemExit("unknown sound " + kind)
    if channels == 1:
        return np.clip(left, -32768, 32767).astype("<i2")
    if kind == "middle":
        # As most music is mixed: nearly the same on both sides, with a little of its own on the right.
        right = 0.9 * left + np.random.default_rng(5).normal(0, 60, n)
    else:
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
    if len(sys.argv) > 7 and int(sys.argv[7]) >= 0:
        lag = int(sys.argv[7])
    n = min(len(original), len(decoded) - lag)
    a = original[:n]
    b = decoded[lag:lag + n]
    gain = float((a * b).sum() / (a * a).sum())
    error = b - a
    snr = 10 * np.log10((a * a).sum() / (error * error).sum())
    # Band by band, as the ear divides pitch (about a Bark each): how far the sound is above its error
    # in each band that has sound in it, and the average and the worst of those. One figure for the
    # whole sound is ruled by its loudest part; this says how its quieter parts fare.
    rate = int(sys.argv[8]) if len(sys.argv) > 8 else 44100
    edges = [0, 100, 200, 300, 400, 510, 630, 770, 920, 1080, 1270, 1480, 1720, 2000, 2320, 2700, 3150, 3700, 4400, 5300, 6400, 7700, 9500, 12000, 15500]
    size = 2048
    window = np.hanning(size)
    sig = np.zeros(len(edges) - 1)
    err = np.zeros(len(edges) - 1)
    freqs = np.fft.rfftfreq(size, 1.0 / rate)
    for start in range(0, n - size, size // 2):
        sa = np.abs(np.fft.rfft(a[start:start + size, 0] * window)) ** 2
        se = np.abs(np.fft.rfft(error[start:start + size, 0] * window)) ** 2
        for k in range(len(edges) - 1):
            pick = (freqs >= edges[k]) & (freqs < edges[k + 1])
            sig[k] += sa[pick].sum()
            err[k] += se[pick].sum()
    loud = sig > sig.max() * 1e-7
    by_band = 10 * np.log10(sig[loud] / np.maximum(err[loud], 1e-30))
    line = "late by %d samples; decoded %d samples for %d; level %.4f; %.1f dB above its error; by band %.1f dB on average, %.1f at worst" % (lag, len(decoded), len(original), gain, snr, by_band.mean(), by_band.min())
    if len(sys.argv) > 9 and sys.argv[9] == "attacks":
        # What is heard before a sharp start that was not there (pre-echo): the error in the 15 ms
        # before each burst, set against the burst's own first 15 ms; and of that stretch the part more
        # than 9 ms before the burst, which is further than a short window reaches back.
        span = int(rate * 0.015)
        near = int(rate * 0.009)
        before = []
        far = []
        for at in attack_places(rate):
            if at - span < 0 or at + span > n:
                continue
            ahead = error[at - span:at - rate // 1000, 0]
            well_ahead = error[at - span:at - near, 0]
            burst = a[at:at + span, 0]
            before.append(10 * np.log10(max((ahead * ahead).mean(), 1e-30) / (burst * burst).mean()))
            far.append(10 * np.log10(max((well_ahead * well_ahead).mean(), 1e-30) / (burst * burst).mean()))
        line += "; before a sharp start the error is %.1f dB under the start on average, %.1f at worst; more than 9 ms before it %.1f, %.1f at worst" % (-np.mean(before), -np.max(before), -np.mean(far), -np.max(far))
        # With long windows only this is about 40 dB; short windows keep the error near the start.
        far_enough = -np.max(far) >= 60
        if not far_enough:
            line += " (WANTED 60 dB)"
    else:
        far_enough = True
    print(line)
    wanted = float(sys.argv[5])
    slack = float(sys.argv[6]) if len(sys.argv) > 6 else 0.02
    ok = n == len(original) and abs(gain - 1) < slack and snr >= wanted and far_enough
    sys.exit(0 if ok else 1)
