#!/usr/bin/env python3
"""Логотип и надпись Rufox взамен растровых ресурсов Firefox (тех же размеров)."""

import subprocess
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

GERB = Path(sys.argv[1])
RES = Path(sys.argv[2])  # .../src/release/res
RED = (200, 16, 46, 255)
GOLD = (245, 197, 24, 255)
FONT = subprocess.run(["fc-match", "-f", "%{file}", "Inter Display:bold"],
                      capture_output=True, text=True, check=True).stdout
TEXT = "Rufox"

alpha = np.array(Image.open(GERB).convert("LA"))[:, :, 1]
ys, xs = np.nonzero(alpha > 127)
eagle_mask = Image.fromarray(alpha[ys.min():ys.max() + 1, xs.min():xs.max() + 1], "L")


def logo(size: int) -> Image.Image:
    big = size * 4
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    ImageDraw.Draw(img).ellipse((0, 0, big - 1, big - 1), fill=RED)
    box = int(big * 0.64)
    k = box / max(eagle_mask.size)
    m = eagle_mask.resize((int(eagle_mask.size[0] * k), int(eagle_mask.size[1] * k)), Image.LANCZOS)
    img.paste(Image.new("RGBA", m.size, GOLD), ((big - m.size[0]) // 2, (big - m.size[1]) // 2), m)
    return img.resize((size, size), Image.LANCZOS)


def text(height: int, color) -> Image.Image:
    """Надпись высотой height: заглавная R занимает почти всю высоту, как F у Firefox."""
    size = height
    for _ in range(40):
        font = ImageFont.truetype(FONT, size)
        l, t, r, b = font.getbbox(TEXT)
        if b - t <= height * 0.98:
            break
        size -= 1
    w = r - l
    img = Image.new("RGBA", (w + 2, height), (0, 0, 0, 0))
    ImageDraw.Draw(img).text((-l + 1, (height - (b - t)) // 2 - t), TEXT, font=font, fill=color)
    return img


def save(img: Image.Image, path: Path) -> None:
    img.save(path, "WEBP", lossless=True)
    print(path.relative_to(RES), img.size)


def place(canvas_size, img):
    canvas = Image.new("RGBA", canvas_size, (0, 0, 0, 0))
    x = 0
    y = (canvas_size[1] - img.size[1]) // 2
    canvas.paste(img, (x, y), img)
    return canvas


nodpi = RES / "drawable-nodpi"
w, h = Image.open(nodpi / "ic_wordmark_logo.webp").size
save(place((w, h), logo(min(w, h))), nodpi / "ic_wordmark_logo.webp")
for variant, color in (("normal", (0, 0, 0, 255)), ("private", (255, 255, 255, 255))):
    path = nodpi / f"ic_wordmark_text_{variant}.webp"
    w, h = Image.open(path).size
    t = text(int(h * 0.92), color)
    save(place((w, h), t), path)

for dens in ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"):
    d = RES / f"drawable-{dens}"
    for variant, color in (("normal", (0, 0, 0, 255)), ("private", (255, 255, 255, 255))):
        path = d / f"ic_logo_wordmark_{variant}.webp"
        w, h = Image.open(path).size
        lg = logo(h)
        t = text(int(h * 0.52), color)
        gap = int(h * 0.25)
        row = Image.new("RGBA", (lg.size[0] + gap + t.size[0], h), (0, 0, 0, 0))
        row.paste(lg, (0, 0), lg)
        row.paste(t, (lg.size[0] + gap, (h - t.size[1]) // 2), t)
        save(place((w, h), row) if row.size[0] <= w else row.resize((w, int(h * w / row.size[0]))), path)

    path = d / "fenix_search_widget.webp"
    if path.exists():
        img = Image.open(path).convert("RGBA")
        arr = np.array(img)
        # Логотип Firefox — единственные насыщенные пиксели в левой части превью.
        r, g, b = arr[:, :, 0].astype(int), arr[:, :, 1].astype(int), arr[:, :, 2].astype(int)
        sat = (np.max(arr[:, :, :3], axis=2).astype(int) - np.min(arr[:, :, :3], axis=2)) > 60
        sat &= arr[:, :, 3] > 200
        sat[:, img.size[0] // 4:] = False
        ys2, xs2 = np.nonzero(sat)
        x0, x1, y0, y1 = xs2.min(), xs2.max(), ys2.min(), ys2.max()
        bg = tuple(int(v) for v in arr[(y0 + y1) // 2, x1 + 6])
        draw = ImageDraw.Draw(img)
        draw.rectangle((x0 - 1, y0 - 1, x1 + 1, y1 + 1), fill=bg)
        side = max(x1 - x0, y1 - y0) + 1
        lg = logo(side)
        img.paste(lg, (x0 + (x1 - x0 + 1 - side) // 2, y0 + (y1 - y0 + 1 - side) // 2), lg)
        save(img, path)
