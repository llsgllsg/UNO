# -*- coding: utf-8 -*-
"""Build a 96x96 store icon (Spigot resource icon) from our own original card back art."""
from PIL import Image, ImageDraw

back = Image.open(r"F:\uno\resource-pack\assets\llsgllsg\textures\item\card\back.png").convert("RGBA")
canvas = Image.new("RGBA", (96, 96), (24, 28, 36, 255))
# soft rounded dark background
bg = Image.new("RGBA", (96, 96), (0, 0, 0, 0))
d = ImageDraw.Draw(bg)
d.rounded_rectangle((0, 0, 95, 95), radius=18, fill=(24, 28, 36, 255))
canvas.alpha_composite(bg)

h = 84
w = round(back.width * h / back.height)
card = back.resize((w, h), Image.LANCZOS)
mask = Image.new("L", (w, h), 0)
ImageDraw.Draw(mask).rounded_rectangle((6, 6, w - 6, h - 6), radius=6, fill=255)
canvas.paste(card, ((96 - w) // 2, 6), mask)
canvas.save(r"F:\uno\dist\spigot-icon-96.png")
print("saved", canvas.size)
