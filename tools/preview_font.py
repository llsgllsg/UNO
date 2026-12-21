# -*- coding: utf-8 -*-
"""Simulate the multi-row action-bar HUD from the generated font atlases."""
from PIL import Image

ROOT = r"F:\uno\resource-pack\assets\llsgllsg\textures\font"
atlas = {}
for b, name in enumerate(["cards.png", "cards_r1.png", "cards_r2.png", "cards_r3.png"]):
    atlas[b] = Image.open(ROOT + "\\" + name)


def layout(n_rows, widths):
    """Return (rowCount, rows) the same way Hud.handRow splits cards."""
    row_count = min(4, (n_rows + 12) // 13)
    base = n_rows // row_count
    extra = n_rows % row_count
    counts = [base + (1 if r < extra else 0) for r in range(row_count)]
    return row_count, counts


def draw_hand(n, start_index=0, canvas_w=960):
    row_count, counts = layout(n, None)
    widest = max(counts)
    h = 20 + 34 * row_count + 30
    img = Image.new("RGBA", (canvas_w, h), (24, 26, 30, 255))
    x0 = canvas_w // 2 - widest * 23 // 2
    ybase = h - 20
    pos = start_index
    for r, count in enumerate(counts):
        band = row_count - 1 - r
        lead = (widest - count) * 11.5
        x = x0 + lead
        for j in range(count):
            idx = pos % 54
            a = atlas[band]
            tile = a.crop((idx * 56, 0, idx * 56 + 22, 30))
            top = ybase - (30 + 34 * band)
            img.alpha_composite(tile, (int(x), top))
            x += 23
            pos += 1
    return img


sheet = Image.new("RGBA", (960, 3 * 220), (10, 10, 12, 255))
for k, n in enumerate([9, 25, 53]):
    canvas = draw_hand(n, n * 2)
    sheet.alpha_composite(canvas, (0, k * 220))
sheet.save(r"F:\uno\target\hud-preview.png")
atlas[3].crop((0, 0, 600, 264)).save(r"F:\uno\target\font-band3-crop.png")
print("ok")
