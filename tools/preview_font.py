# -*- coding: utf-8 -*-
"""Simulate the multi-row action-bar HUD from the generated font atlases.

The atlases are supersampled (3 texels per GUI pixel) and the client draws them
1 texel : 1 screen pixel at GUI scale 3, so the preview is rendered at GUI scale 3.
"""
from PIL import Image

ROOT = r"F:\uno\resource-pack\assets\llsgllsg\textures\font"
atlas = {}
for b, name in enumerate(["cards.png", "cards_r1.png", "cards_r2.png", "cards_r3.png"]):
    atlas[b] = Image.open(ROOT + "\\" + name)

GUI = 3                 # GUI scale
ADV, PITCH, ROWCAP = 25, 36, 13
CARD_W, CARD_H = 24, 32
TEX_W, TEX_H = CARD_W * GUI, CARD_H * GUI


def layout(n):
    """Return the row counts the same way Hud.handRow splits cards."""
    row_count = min(4, (n + ROWCAP - 1) // ROWCAP)
    base = n // row_count
    extra = n % row_count
    return [base + (1 if r < extra else 0) for r in range(row_count)]


def draw_hand(n, start_index=0, canvas_w_gui=400):
    counts = layout(n)
    widest = max(counts)
    row_count = len(counts)
    h_gui = 20 + PITCH * row_count + 30
    img = Image.new("RGBA", (canvas_w_gui * GUI, h_gui * GUI), (24, 26, 30, 255))
    x0_gui = canvas_w_gui // 2 - widest * ADV // 2
    ybase_gui = h_gui - 20
    pos = start_index
    for r, count in enumerate(counts):
        band = row_count - 1 - r
        x_gui = x0_gui + (widest - count) * ADV // 2
        for j in range(count):
            idx = pos % 54
            a = atlas[band]
            # each atlas row holds one glyph cell; row 0 = normal, row 1 = selected.
            # The generator pastes the card art at the TOP of the (taller) cell, so a
            # higher band lifts the art further above the action-bar baseline.
            tile = a.crop((idx * TEX_W, 0, idx * TEX_W + TEX_W, TEX_H))
            top_gui = ybase_gui - CARD_H - PITCH * band
            img.alpha_composite(tile, (int(x_gui * GUI), int(top_gui * GUI)))
            x_gui += ADV
            pos += 1
    return img


blocks = [draw_hand(n, n * 2) for n in (9, 25, 53)]
sheet = Image.new("RGBA", (blocks[0].width, sum(b.height for b in blocks)), (10, 10, 12, 255))
y = 0
for canvas in blocks:
    sheet.alpha_composite(canvas, (0, y))
    y += canvas.height
sheet.save(r"F:\uno\target\hud-preview.png")

# 1:1 screen-pixel close-up of the first 4 cards of a 9 card hand
z = blocks[0].crop((264, 90, 614, 230))
z.save(r"F:\uno\target\font-zoom.png")
print("ok")
