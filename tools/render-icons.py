#!/usr/bin/env python3
"""Draws every icon in DrifterIcons.kt, plus the launcher icon, to an SVG contact sheet.

Usage: tools/render-icons.py [out.svg]
The SVG can be opened in any browser. It exists so the hand-written path data can be looked
at without building the app.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ICONS = ROOT / "core/designsystem/src/main/kotlin/com/acegears/drifter/core/designsystem/DrifterIcons.kt"
RES = ROOT / "app/src/main/res"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def kotlin_icons():
    text = ICONS.read_text()
    for match in re.finditer(r'val (\w+): ImageVector by lazy \{ icon\("\w+", (.*)\) \}', text):
        parts = re.findall(r'([sf])\("([^"]+)"(?:, ([0-9.]+)f)?\)', match.group(2))
        yield match.group(1), parts


def vector_drawable(path, colors):
    if not path.exists():
        return None
    root = ET.parse(path).getroot()
    size = float(root.get(ANDROID + "viewportWidth"))
    out = []
    for node in root.iter("path"):
        fill = node.get(ANDROID + "fillColor")
        stroke = node.get(ANDROID + "strokeColor")
        attrs = [f'd="{node.get(ANDROID + "pathData")}"']
        attrs.append(f'fill="{colors.get(fill, fill) if fill else "none"}"')
        if stroke:
            attrs.append(f'stroke="{colors.get(stroke, stroke)}" stroke-width="{node.get(ANDROID + "strokeWidth", "1")}" stroke-linecap="round" stroke-linejoin="round"')
        alpha = node.get(ANDROID + "fillAlpha") or node.get(ANDROID + "strokeAlpha")
        if alpha:
            attrs.append(f'opacity="{alpha}"')
        out.append(f"<path {' '.join(attrs)}/>")
    return size, "".join(out)


def resource_colors():
    colors = {}
    path = RES / "values/colors.xml"
    if path.exists():
        for node in ET.parse(path).getroot().iter("color"):
            colors["@color/" + node.get("name")] = node.text.strip()
    return colors


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "tools/out/icons.svg"
    out.parent.mkdir(parents=True, exist_ok=True)
    icons = list(kotlin_icons())
    cols, cell = 8, 96
    rows = (len(icons) + cols - 1) // cols
    height = rows * cell + 260
    svg = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{cols * cell}" height="{height}" font-family="sans-serif">',
           f'<rect width="100%" height="100%" fill="#121315"/>']
    for index, (name, parts) in enumerate(icons):
        x, y = (index % cols) * cell, (index // cols) * cell
        svg.append(f'<g transform="translate({x + 24},{y + 12}) scale(2)">')
        svg.append('<rect width="24" height="24" fill="#1A1C1F"/>')
        for kind, data, width in parts:
            if kind == "f":
                svg.append(f'<path d="{data}" fill="#ECEEF0"/>')
            else:
                svg.append(f'<path d="{data}" fill="none" stroke="#ECEEF0" stroke-width="{width or 2}" stroke-linecap="round" stroke-linejoin="round"/>')
        svg.append("</g>")
        svg.append(f'<text x="{x + 48}" y="{y + 78}" fill="#A3A8AF" font-size="10" text-anchor="middle">{name}</text>')

    colors = resource_colors()
    top = rows * cell + 20
    background = vector_drawable(RES / "drawable/ic_launcher_background.xml", colors)
    foreground = vector_drawable(RES / "drawable/ic_launcher_foreground.xml", colors)
    mono = vector_drawable(RES / "drawable/ic_launcher_monochrome.xml", colors)
    if background and foreground:
        # Adaptive icons show the centre 72 of 108 units; masks crop further (circle shown).
        for slot, (clip, label) in enumerate([("circle", "circle mask"), ("squircle", "rounded mask"), ("full", "full 108 canvas")]):
            x = 24 + slot * 240
            svg.append(f'<g transform="translate({x},{top}) scale(2)">')
            if clip == "circle":
                svg.append(f'<clipPath id="c{slot}"><circle cx="54" cy="54" r="36"/></clipPath>')
            elif clip == "squircle":
                svg.append(f'<clipPath id="c{slot}"><rect x="18" y="18" width="72" height="72" rx="20"/></clipPath>')
            else:
                svg.append(f'<clipPath id="c{slot}"><rect width="108" height="108"/></clipPath>')
            svg.append(f'<g clip-path="url(#c{slot})">{background[1]}{foreground[1]}</g>')
            if clip == "full":
                svg.append('<circle cx="54" cy="54" r="33" fill="none" stroke="#FF2E88" stroke-width="0.5" stroke-dasharray="2 2"/>')
            svg.append("</g>")
            svg.append(f'<text x="{x + 108}" y="{top + 232}" fill="#A3A8AF" font-size="11" text-anchor="middle">{label}</text>')
    if mono:
        x = 24 + 3 * 240 - 250
    svg.append("</svg>")
    out.write_text("\n".join(svg))
    print(f"{len(icons)} icons -> {out}")


if __name__ == "__main__":
    main()
