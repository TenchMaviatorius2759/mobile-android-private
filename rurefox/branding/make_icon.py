#!/usr/bin/env python3
"""Векторизовать герб и собрать ресурсы иконки Rufox."""

import sys
from pathlib import Path

import numpy as np
import potrace
from PIL import Image, ImageDraw

SRC = Path(sys.argv[1])
OUT = Path(sys.argv[2])

RED = "#C8102E"
GOLD = "#F5C518"

alpha = np.array(Image.open(SRC).convert("LA"))[:, :, 1]
mask = alpha > 127
ys, xs = np.nonzero(mask)
x0, x1, y0, y1 = xs.min(), xs.max(), ys.min(), ys.max()
mask = mask[y0 : y1 + 1, x0 : x1 + 1]
h, w = mask.shape

plist = potrace.Bitmap(~mask).trace(turdsize=8, alphamax=1.0, opticurve=True, opttolerance=0.2)


def path_data(box: float, viewport: float) -> str:
    """pathData для VectorDrawable: орёл вписан в квадрат box по центру viewport."""
    scale = box / max(w, h)
    ox = (viewport - w * scale) / 2
    oy = (viewport - h * scale) / 2

    def pt(p) -> str:
        return f"{ox + p.x * scale:.2f},{oy + p.y * scale:.2f}"

    parts = []
    for curve in plist:
        parts.append("M" + pt(curve.start_point))
        for seg in curve.segments:
            if seg.is_corner:
                parts.append("L" + pt(seg.c) + "L" + pt(seg.end_point))
            else:
                parts.append("C" + pt(seg.c1) + " " + pt(seg.c2) + " " + pt(seg.end_point))
        parts.append("Z")
    return "".join(parts)


LICENSE = """<!-- This Source Code Form is subject to the terms of the Mozilla Public
   - License, v. 2.0. If a copy of the MPL was not distributed with this
   - file, You can obtain one at http://mozilla.org/MPL/2.0/. -->
"""


def vector(fill: str, box: float, viewport: float = 108, size: int = 108) -> str:
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n' + LICENSE
        + '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    android:width="{size}dp"\n    android:height="{size}dp"\n'
        f'    android:viewportWidth="{viewport}"\n    android:viewportHeight="{viewport}">\n'
        f'    <path\n        android:fillColor="{fill}"\n        android:fillType="evenOdd"\n'
        f'        android:pathData="{path_data(box, viewport)}" />\n</vector>\n'
    )


def raster(px: int, box_ratio: float, round_shape: bool, fill=GOLD, bg=RED) -> Image.Image:
    """Растровая иконка: красный фон и золотой орёл, сглаживание через 4x."""
    big = px * 4
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    if bg:
        if round_shape:
            draw.ellipse((0, 0, big - 1, big - 1), fill=bg)
        else:
            r = int(big * 0.18)
            draw.rounded_rectangle((0, 0, big - 1, big - 1), radius=r, fill=bg)
    box = int(big * box_ratio)
    eagle = Image.fromarray((mask * 255).astype("uint8"), "L")
    k = box / max(w, h)
    eagle = eagle.resize((max(1, int(w * k)), max(1, int(h * k))), Image.LANCZOS)
    layer = Image.new("RGBA", eagle.size, fill)
    pos = ((big - eagle.size[0]) // 2, (big - eagle.size[1]) // 2)
    img.paste(layer, pos, eagle)
    return img.resize((px, px), Image.LANCZOS)


OUT.mkdir(parents=True, exist_ok=True)
# Безопасная зона адаптивной иконки — круг 66dp; орёл почти квадратный, поэтому 54dp.
(OUT / "ic_launcher_foreground.xml").write_text(vector(GOLD, 54))
(OUT / "ic_launcher_monochrome.xml").write_text(vector("#FFFFFFFF", 54))
(OUT / "ic_rufox_logo.xml").write_text(vector(GOLD, 96, viewport=108, size=108))

densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for name, px in densities.items():
    d = OUT / f"mipmap-{name}"
    d.mkdir(exist_ok=True)
    raster(px, 0.62, False).save(d / "ic_launcher.webp", "WEBP", lossless=True)
    raster(px, 0.58, True).save(d / "ic_launcher_round.webp", "WEBP", lossless=True)

raster(512, 0.62, False).save(OUT / "preview.png")
raster(512, 0.58, True).save(OUT / "preview_round.png")
print("curves:", len(plist), "pathData chars:", len(path_data(54, 108)))
