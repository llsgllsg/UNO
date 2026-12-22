# -*- coding: utf-8 -*-
"""128x128 icon for MineBBS (recommended >= 100x100), same art as the Spigot icon."""
from PIL import Image, ImageDraw

S = 128
back = Image.open(r"F:\uno\resource-pack\assets\llsgllsg\textures\item\card\back.png").convert("RGBA")
canvas = Image.new("RGBA", (S, S), (24, 28, 36, 255))
bg = Image.new("RGBA", (S, S), (0, 0, 0, 0))
ImageDraw.Draw(bg).rounded_rectangle((0, 0, S - 1, S - 1), radius=24, fill=(24, 28, 36, 255))
canvas.alpha_composite(bg)
h = 114
w = round(back.width * h / back.height)
card = back.resize((w, h), Image.LANCZOS)
mask = Image.new("L", (w, h), 0)
ImageDraw.Draw(mask).rounded_rectangle((8, 8, w - 8, h - 8), radius=8, fill=255)
canvas.paste(card, ((S - w) // 2, 7), mask)
canvas.save(r"F:\uno\dist\minebbs-icon-128.png")
print("saved", canvas.size)
