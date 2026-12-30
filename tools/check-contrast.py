#!/usr/bin/env python3
"""Fails if any theme in ThemeCatalog.kt has text below WCAG AA contrast."""
import re
import sys
from pathlib import Path

CATALOG = Path(__file__).resolve().parent.parent / "core/designsystem/src/main/kotlin/com/acegears/drifter/core/designsystem/ThemeCatalog.kt"

# (foreground role, background role, minimum ratio)
RULES = [
    ("textPrimary", "background", 7.0),
    ("textPrimary", "surfaceRaised", 7.0),
    ("textSecondary", "surface", 4.5),
    ("textSecondary", "surfaceRaised", 4.5),
    ("onAccent", "accent", 4.5),
    ("accent", "background", 3.0),
    ("accent", "surfaceRaised", 3.0),
    ("danger", "surface", 4.5),
]

AMBIENCE = Path(__file__).resolve().parent.parent / "core/common/src/main/kotlin/com/acegears/drifter/core/common/AmbienceMotion.kt"

# A theme with an ambience has marks drawn behind its screens in these colours, never
# covering the background by more than AmbienceMotion.MAX_OPACITY. What is read directly
# on the background must still be readable where a mark is at its strongest.
AMBIENCE_COLOURS = ["accent", "accentSecondary", "textPrimary"]
AMBIENCE_RULES = [("textPrimary", 7.0), ("textSecondary", 4.5), ("accent", 3.0)]


def mix(under, over, share):
    """[over] laid on [under] at [share], channel by channel, as the screen composes it."""
    out = 0
    for shift in (16, 8, 0):
        a, b = (under >> shift) & 255, (over >> shift) & 255
        out |= round(a + (b - a) * share) << shift
    return out


def luminance(rgb):
    def channel(v):
        v /= 255
        return v / 12.92 if v <= 0.03928 else ((v + 0.055) / 1.055) ** 2.4
    r, g, b = (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255
    return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)


def ratio(a, b):
    hi, lo = sorted((luminance(a), luminance(b)), reverse=True)
    return (hi + 0.05) / (lo + 0.05)


def main():
    text = CATALOG.read_text()
    blocks = re.split(r"ThemeSpec\(\s*id = ThemeId\.", text)[1:]
    failures = 0
    most = float(re.search(r"const val MAX_OPACITY = ([0-9.]+)f", AMBIENCE.read_text()).group(1))
    with_ambience = 0
    for block in blocks:
        name = re.match(r"(\w+)", block).group(1)
        roles = {k: int(v, 16) & 0xFFFFFF for k, v in re.findall(r"(\w+) = Color\(0x([0-9A-Fa-f]{8})\)", block)}
        worst = None
        for fg, bg, minimum in RULES:
            value = ratio(roles[fg], roles[bg])
            if value < minimum:
                failures += 1
                print(f"FAIL {name}: {fg} on {bg} = {value:.2f} (needs {minimum})")
            if worst is None or value / minimum < worst[0]:
                worst = (value / minimum, fg, bg, value)
        print(f"{name:18} tightest: {worst[1]} on {worst[2]} = {worst[3]:.2f}")
        kind = re.search(r"ambience = Ambience\.(\w+)", block).group(1)
        if kind != "NONE":
            tightest = None
            for colour in AMBIENCE_COLOURS:
                behind = mix(roles["background"], roles[colour], most)
                for fg, minimum in AMBIENCE_RULES:
                    value = ratio(roles[fg], behind)
                    if value < minimum:
                        failures += 1
                        print(f"FAIL {name}: {fg} over its ambience in {colour} = {value:.2f} (needs {minimum})")
                    if tightest is None or value / minimum < tightest[0]:
                        tightest = (value / minimum, fg, colour, value)
            with_ambience += 1
            print(f"{'':18} over {kind.lower()} at {most:.2f}: {tightest[1]} over {tightest[2]} = {tightest[3]:.2f}")
    print(f"{len(blocks)} themes checked, {with_ambience} of them also over their ambience, {failures} failures")
    sys.exit(1 if failures or len(blocks) != 12 else 0)


if __name__ == "__main__":
    main()
