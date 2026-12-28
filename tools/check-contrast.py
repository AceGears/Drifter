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
    print(f"{len(blocks)} themes checked, {failures} failures")
    sys.exit(1 if failures or len(blocks) != 12 else 0)


if __name__ == "__main__":
    main()
