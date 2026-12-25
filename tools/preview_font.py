# -*- coding: utf-8 -*-
"""Simulate the multi-row action-bar HUD from the generated font atlases."""
from PIL import Image

ROOT = r"F:\uno\resource-pack\assets\llsgllsg\textures\font"
atlas = {}
for b, name in enumerate(["cards.png", "cards_r1.png", "cards_r2.png", "cards_r3.png"]):
    atlas[b] = Image.open(ROOT + "\\" + name)

CW, CH, ADV, PITCH, ROWCAP = 75, 32, 25, 36, 13


def layout(n):
    """Return the row counts the same way Hud.handRow splits cards."""
    row_count = min(4, (n + ROWCAP - 1) // ROWCAP)
    base = n // row_count
    extra = n % row_count
    return [base + (1 if r < extra else 0) for r in range(row_count)]


def draw_hand(n, start_index=0, canvas_w=960):
    counts = layout(n)
    widest = max(counts)
    row_count = len(counts)
    h = 20 + PITCH * row_count + 30
    img = Image.new("RGBA", (canvas_w, h), (24, 26, 30, 255))
    x0 = canvas_w // 2 - widest * ADV // 2
    ybase = h - 20
    pos = start_index
    for r, count in enumerate(counts):
        band = row_count - 1 - r
        x = x0 + (widest - count) * ADV // 2
        for j in range(count):
            idx = pos % 54
            a = atlas[band]
            cell_h = CH + PITCH * band
            tile = a.crop((idx * CW, cell_h - CH, idx * CW + 24, cell_h))
            top = ybase - CH - PITCH * band
            img.alpha_composite(tile, (int(x), top))
            x += ADV
            pos += 1
    return img


sheet = Image.new("RGBA", (960, 3 * 220), (10, 10, 12, 255))
for k, n in enumerate([9, 25, 53]):
    canvas = draw_hand(n, n * 2)
    sheet.alpha_composite(canvas, (0, k * 220))
sheet.save(r"F:\uno\target\hud-preview.png")

# zoomed close-up of a few cards so sharpness can be judged
z = draw_hand(9, 20, 480).crop((0, 0, 480, 90))
z.resize((960, 180), Image.NEAREST).save(r"F:\uno\target\font-zoom.png")
print("ok")
