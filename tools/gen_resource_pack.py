# -*- coding: utf-8 -*-
"""
UNO resource pack generator (Paper port of the Fabric UNO mod, zbx1425/minopp).

Builds every card texture from scratch with Pillow (no assets are copied from
the original mod, whose artwork is All Rights Reserved).  Outputs:
  resource-pack/            unpacked pack directory
  dist/UNO-ResourcePack.zip
  dist/pack-preview.png     contact sheet of all faces (for the README)
"""
import json
import math
import os
import shutil
import sys
import zipfile

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK_DIR = os.path.join(ROOT, "resource-pack")
DIST_DIR = os.path.join(ROOT, "dist")

W, H = 256, 348
SS = 3  # supersampling factor

FONTS = r"C:\Windows\Fonts"
ARIAL_BLACK = os.path.join(FONTS, "ariblk.ttf")
ARIAL_BOLD = os.path.join(FONTS, "arialbd.ttf")
MS_YH_BOLD = os.path.join(FONTS, "msyhbd.ttc")

SUITS = {
    "red": {"bg": (211, 47, 47), "edge": (120, 16, 16), "ink": (255, 255, 255), "cn": "红"},
    "yellow": {"bg": (222, 158, 0), "edge": (130, 88, 0), "ink": (43, 29, 0), "cn": "黄"},
    "green": {"bg": (46, 143, 59), "edge": (16, 74, 26), "ink": (255, 255, 255), "cn": "绿"},
    "blue": {"bg": (42, 111, 214), "edge": (14, 52, 120), "ink": (255, 255, 255), "cn": "蓝"},
    "wild": {"bg": (30, 26, 25), "edge": (10, 10, 10), "ink": (255, 255, 255), "cn": "转色"},
}
PETAL = [(211, 47, 47), (222, 158, 0), (46, 143, 59), (42, 111, 214)]
WHITE = (255, 255, 255, 248)


def fnt(path, size):
    return ImageFont.truetype(path, size)


def ctext(draw, cx, cy, text, font, fill, shadow=True, shadow_off=4, shadow_fill=(0, 0, 0, 90)):
    if shadow:
        draw.text((cx + shadow_off, cy + shadow_off), text, font=font, fill=shadow_fill, anchor="mm")
    draw.text((cx, cy), text, font=font, fill=fill, anchor="mm")


def rounded_mask(img, radius):
    mask = Image.new("L", img.size, 0)
    d = ImageDraw.Draw(mask)
    d.rounded_rectangle([0, 0, img.size[0] - 1, img.size[1] - 1], radius=radius, fill=255)
    return mask


def gradient_overlay(img, top_alpha=26, bottom_alpha=88, radius=26 * SS):
    w, h = img.size
    grad = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = grad.load()
    for y in range(h):
        t = y / max(1, h - 1)
        a = int(bottom_alpha * t)
        for x in range(w):
            px[x, y] = (0, 0, 0, a)
    # lighten the top slightly
    hl = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    hp = hl.load()
    for y in range(int(h * 0.42)):
        t = 1.0 - y / (h * 0.42)
        a = int(top_alpha * t)
        for x in range(w):
            hp[x, y] = (255, 255, 255, a)
    out = Image.alpha_composite(img, grad)
    out = Image.alpha_composite(out, hl)
    out.putalpha(img.getchannel("A"))
    return out


def draw_arrow(layer, cx, cy, length, shaft, head_len, head_half, fill):
    """Horizontal arrow centred at (cx, cy); positive direction = right."""
    d = ImageDraw.Draw(layer)
    if length < 0:
        length = -length
        direction = -1
    else:
        direction = 1
    half = length / 2
    x0, x1 = cx - half, cx + half
    shaft_w = shaft
    # shaft
    if direction > 0:
        d.rounded_rectangle([x0, cy - shaft_w / 2, x1 - head_len + shaft_w * 0.6, cy + shaft_w / 2],
                            radius=max(1, int(shaft_w / 2)), fill=fill)
        head = [(x1, cy), (x1 - head_len, cy - head_half), (x1 - head_len, cy + head_half)]
    else:
        d.rounded_rectangle([x0 + head_len - shaft_w * 0.6, cy - shaft_w / 2, x1, cy + shaft_w / 2],
                            radius=max(1, int(shaft_w / 2)), fill=fill)
        head = [(x0, cy), (x0 + head_len, cy - head_half), (x0 + head_len, cy + head_half)]
    d.polygon(head, fill=fill)


def draw_reverse(layer, cx, cy, ink):
    s = SS
    len_ = 112 * s
    shaft = 15 * s
    head_len = 38 * s
    head_half = 30 * s
    gap = 34 * s
    # top arrow goes right, bottom arrow goes left (mirror image)
    draw_arrow(layer, cx, cy - gap, len_, shaft, head_len, head_half, ink)
    draw_arrow(layer, cx, cy + gap, -len_, shaft, head_len, head_half, ink)


def draw_skip(layer, cx, cy, ink):
    s = SS
    d = ImageDraw.Draw(layer)
    r = 62 * s
    w = 15 * s
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=ink, width=w)
    # diagonal bar with round caps
    k = r * 0.7071
    d.line([cx - k, cy + k, cx + k, cy - k], fill=ink, width=w)
    cap = w / 2
    for (px_, py_) in ((cx - k, cy + k), (cx + k, cy - k)):
        d.ellipse([px_ - cap, py_ - cap, px_ + cap, py_ + cap], fill=ink)


def draw_petals(base, cx, cy, scale, with_center=True):
    s = SS * scale
    d = 1
    center_x, center_y = int(cx), int(cy)
    for i, ang in enumerate((35, 125, 215, 305)):
        a = math.radians(ang)
        petal_w, petal_h = 128 * s, 58 * s
        pet = Image.new("RGBA", (int(petal_w) + 4, int(petal_h) + 4), (0, 0, 0, 0))
        pd = ImageDraw.Draw(pet)
        pd.ellipse([0, 0, pet.size[0] - 1, pet.size[1] - 1], fill=PETAL[i] + (255,))
        rot = pet.rotate(ang, resample=Image.BICUBIC, expand=True)
        dist = 34 * s
        px_ = center_x + math.cos(a) * dist - rot.size[0] / 2
        py_ = center_y - math.sin(a) * dist - rot.size[1] / 2
        base.alpha_composite(rot, (int(px_), int(py_)))
    if with_center:
        dd = ImageDraw.Draw(base)
        r = 17 * s
        dd.ellipse([center_x - r, center_y - r, center_x + r, center_y + r], fill=(30, 26, 25, 255))
        r2 = 9 * s
        dd.ellipse([center_x - r2, center_y - r2, center_x + r2, center_y + r2], fill=(255, 255, 255, 255))


def make_card(suit, kind, number=None):
    """suit in red/yellow/green/blue/wild; kind in number/skip/reverse/draw2/wild/wild_draw4"""
    s = SS
    info = SUITS[suit]
    bg = info["bg"]
    ink = info["ink"] + (248,) if len(info["ink"]) == 3 else info["ink"]

    img = Image.new("RGBA", (W * s, H * s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, W * s - 1, H * s - 1], radius=26 * s, fill=bg + (255,))
    img = gradient_overlay(img)
    d = ImageDraw.Draw(img)

    # inner frame
    d.rounded_rectangle([11 * s, 11 * s, (W - 11) * s, (H - 11) * s], radius=19 * s,
                        outline=ink, width=int(4.2 * s))
    # faint inner panel
    panel = Image.new("RGBA", img.size, (0, 0, 0, 0))
    pd = ImageDraw.Draw(panel)
    pd.rounded_rectangle([22 * s, 22 * s, (W - 22) * s, (H - 22) * s], radius=12 * s,
                         fill=(255, 255, 255, 26))
    img = Image.alpha_composite(img, panel)
    d = ImageDraw.Draw(img)

    # --- header: suit name (Chinese) top-centre -------------------------------
    head_font = fnt(MS_YH_BOLD, 30 * s)
    head = info["cn"]
    if suit != "wild" and kind in ("skip", "reverse", "draw2"):
        head = info["cn"]
    ctext(d, W * s / 2, 46 * s, head, head_font, ink, shadow=(info["ink"] != (43, 29, 0)),
          shadow_off=2 * s)

    # --- corner indices ----------------------------------------------------------
    if kind == "number":
        corner = str(number)
    elif kind == "skip":
        corner = "跳"
    elif kind == "reverse":
        corner = "反"
    elif kind == "draw2":
        corner = "+2"
    elif kind == "wild_draw4":
        corner = "+4"
    else:
        corner = "转" if suit == "wild" else info["cn"]
    corner_font = fnt(MS_YH_BOLD if not corner.startswith("+") and not corner.isdigit() else ARIAL_BLACK,
                      30 * s if len(corner) <= 1 else 25 * s)
    d.text((27 * s, 76 * s), corner, font=corner_font, fill=ink, anchor="lm")
    # bottom-right rotated 180
    cw, ch = 80 * s, 50 * s
    timg = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    td = ImageDraw.Draw(timg)
    td.text((cw / 2, ch / 2), corner, font=corner_font, fill=ink, anchor="mm")
    timg = timg.rotate(180)
    img.alpha_composite(timg, (int((W - 27) * s - cw / 2), int((H - 78) * s - ch / 2)))
    d = ImageDraw.Draw(img)

    # --- main glyph ---------------------------------------------------------------
    cx, cy = W * s / 2, (H * s) / 2 + 8 * s
    if kind == "number":
        size = 232 * s if number != 1 else 232 * s
        f_big = fnt(ARIAL_BLACK, size)
        # adjust baseline using bounding box so digits sit optically centred
        ctext(d, cx + 6 * s, cy - 2 * s, str(number), f_big, ink,
              shadow=(info["ink"] != (43, 29, 0)), shadow_off=5 * s, shadow_fill=(0, 0, 0, 110))
    elif kind == "skip":
        draw_skip(img, int(cx), int(cy), ink)
        d = ImageDraw.Draw(img)
    elif kind == "reverse":
        draw_reverse(img, int(cx), int(cy + 6 * s), ink)
        d = ImageDraw.Draw(img)
    elif kind == "draw2":
        f_big = fnt(ARIAL_BLACK, 142 * s)
        ctext(d, cx + 2 * s, cy - 14 * s, "+2", f_big, ink,
              shadow=(info["ink"] != (43, 29, 0)), shadow_off=4 * s, shadow_fill=(0, 0, 0, 110))
    elif kind == "wild":
        draw_petals(img, cx, cy - 16 * s, 1.0)
        d = ImageDraw.Draw(img)
    elif kind == "wild_draw4":
        draw_petals(img, cx, cy - 62 * s, 0.74)
        d = ImageDraw.Draw(img)
        f_big = fnt(ARIAL_BLACK, 108 * s)
        ctext(d, cx + 2 * s, cy + 44 * s, "+4", f_big, ink, shadow=True, shadow_off=3 * s)

    # --- footer caption -------------------------------------------------------------
    caption = ""
    if kind == "skip":
        caption = "跳过下一位"
    elif kind == "reverse":
        caption = "反转顺序"
    elif kind == "draw2":
        caption = "下一位抽两张"
    elif kind == "wild":
        caption = "自选颜色"
    elif kind == "wild_draw4":
        caption = "下一位抽四张"
    if caption:
        cap_font = fnt(MS_YH_BOLD, 24 * s)
        cap_fill = ink if info["ink"] == (43, 29, 0) else (255, 255, 255, 235)
        ctext(d, cx, (H - 62) * s, caption, cap_font, cap_fill, shadow=False)

    return img.resize((W, H), Image.LANCZOS)


def make_back():
    s = SS
    img = Image.new("RGBA", (W * s, H * s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, W * s - 1, H * s - 1], radius=26 * s, fill=(30, 26, 25, 255))
    img = gradient_overlay(img)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([11 * s, 11 * s, (W - 11) * s, (H - 11) * s], radius=19 * s,
                        outline=(255, 255, 255, 240), width=int(4.2 * s))
    # red oval emblem
    d.rounded_rectangle([40 * s, 116 * s, 216 * s, 232 * s], radius=58 * s, fill=(211, 47, 47, 255))
    d.rounded_rectangle([46 * s, 122 * s, 210 * s, 226 * s], radius=52 * s,
                        outline=(255, 255, 255, 240), width=int(3.5 * s))
    f = fnt(ARIAL_BLACK, 62 * s)
    # UNO badge
    ctext(d, W * s / 2, 174 * s, "UNO", f, (255, 255, 255, 250), shadow=True, shadow_off=4 * s)
    # four suit dots
    for i, col in enumerate(PETAL):
        x = (W / 2 + (i - 1.5) * 38) * s
        y = 84 * s
        r = 12 * s
        d.ellipse([x - r, y - r, x + r, y + r], fill=col + (255,))
        d.ellipse([x - r, y - r, x + r, y + r], outline=(255, 255, 255, 230), width=int(2.5 * s))
    ctext(d, W * s / 2, 274 * s, "UNO", fnt(ARIAL_BOLD, 30 * s), (255, 255, 255, 220), shadow=False)
    return img.resize((W, H), Image.LANCZOS)


def make_hand_icon():
    s = 4
    canvas = Image.new("RGBA", (128 * s, 128 * s), (0, 0, 0, 0))
    cw, ch = 50, 70
    cols = [(46, 143, 59), (211, 47, 47), (42, 111, 214)]
    angles = [16, 0, -16]
    offsets = [(-26, 6), (0, -4), (26, 6)]
    cards = []
    for i in range(3):
        c = Image.new("RGBA", (cw * s, ch * s), (0, 0, 0, 0))
        cd = ImageDraw.Draw(c)
        cd.rounded_rectangle([0, 0, cw * s - 1, ch * s - 1], radius=8 * s, fill=cols[i] + (255,))
        cd.rounded_rectangle([4 * s, 4 * s, (cw - 4) * s - 1, (ch - 4) * s - 1], radius=5 * s,
                             outline=(255, 255, 255, 240), width=int(2.2 * s))
        c = c.rotate(angles[i], resample=Image.BICUBIC, expand=True)
        cards.append(c)
    # back to front: left, right, centre
    order = [0, 2, 1]
    for i in order:
        c = cards[i]
        # offsets were tuned for the unrotated 50x70 box, rescale for the expanded image
        px_ = int(64 * s + offsets[i][0] * s - c.size[0] / 2)
        py_ = int(64 * s + offsets[i][1] * s - c.size[1] / 2)
        canvas.alpha_composite(c, (px_, py_))
    # centre card glyph
    d = ImageDraw.Draw(canvas)
    f = fnt(ARIAL_BLACK, 30 * s)
    ctext(d, 64 * s, 62 * s, "7", f, (255, 255, 255, 250), shadow=True, shadow_off=2 * s)
    return canvas.resize((128, 128), Image.LANCZOS)


CARD_DISPLAY = {
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
    # The hand item is a real paper stack in the player's hotbar. Hide it in third person so that
    # other players never see the currently selected card face in the owner's hand.
    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0, 0, 0]},
    "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0, 0, 0]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.52, 0.52, 0.52]},
    "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [0.52, 0.52, 0.52]},
    # Item frames (fixed) are not a legitimate use for the hand item either; hide it there as well.
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0, 0, 0]},
    "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}
}

CARD_BASE = {
    "textures": {"particle": "llsgllsg:item/card/back"},
    # Same idea as the vanilla item/generated first-person transform, only slightly smaller,
    # so the card sits in the hand like a normal item instead of filling the whole view.
    # ItemDisplay entities use ItemDisplayTransform.NONE, which ignores these transforms.
    "display": CARD_DISPLAY,
    "elements": [
        {
            "from": [1, 0, 8],
            "to": [15, 19, 9],
            "faces": {
                "north": {"uv": [0, 0, 16, 16], "texture": "#tex"},
                "south": {"uv": [0, 0, 16, 16], "texture": "#tex"},
                "east": {"uv": [0, 0, 1, 16], "texture": "#edge"},
                "west": {"uv": [0, 0, 1, 16], "texture": "#edge"},
                "up": {"uv": [0, 0, 16, 1], "texture": "#edge"},
                "down": {"uv": [0, 0, 16, 1], "texture": "#edge"}
            }
        }
    ]
}


def write_json(path, data, ensure_ascii=False):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        json.dump(data, fh, ensure_ascii=ensure_ascii, indent=2)
        fh.write("\n")


# ------------------------------------------------------------ action bar icons

ACTION_ICONS = [("action_draw", "draw"), ("action_shout", "shout"), ("action_leave", "leave")]


def make_action_icon(kind):
    """128x128 button icon used by the one-click action items (draw / shout UNO / leave)."""
    s = 4
    n = 128 * s
    top, bottom = {
        "draw": ((52, 158, 240), (20, 84, 172)),
        "shout": ((252, 146, 44), (188, 68, 18)),
        "leave": ((130, 138, 158), (62, 68, 90)),
    }[kind]
    grad = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    gd = ImageDraw.Draw(grad)
    for y in range(n):
        t = y / (n - 1)
        gd.line([(0, y), (n, y)], fill=tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)) + (255,))
    mask = Image.new("L", (n, n), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, n - 1, n - 1], radius=26 * s, fill=255)
    grad.putalpha(mask)
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    img.alpha_composite(grad)
    d = ImageDraw.Draw(img)
    ink = (255, 255, 255, 255)
    if kind == "draw":
        d.rounded_rectangle([36 * s, 16 * s, 92 * s, 74 * s], radius=12 * s, outline=ink, width=6 * s)
        d.rounded_rectangle([42 * s, 22 * s, 86 * s, 68 * s], radius=8 * s,
                            outline=(255, 255, 255, 110), width=2 * s)
        d.line([64 * s, 30 * s, 64 * s, 60 * s], fill=ink, width=7 * s)
        d.line([49 * s, 45 * s, 79 * s, 45 * s], fill=ink, width=7 * s)
    elif kind == "shout":
        d.rounded_rectangle([22 * s, 13 * s, 106 * s, 67 * s], radius=16 * s, outline=ink, width=6 * s)
        d.polygon([(42 * s, 64 * s), (64 * s, 64 * s), (44 * s, 83 * s)], fill=ink)
        ctext(d, 64 * s, 39 * s, "!", fnt(ARIAL_BLACK, 40 * s), ink, shadow=False)
    else:
        d.rounded_rectangle([22 * s, 14 * s, 106 * s, 74 * s], radius=16 * s, outline=ink, width=6 * s)
        d.line([42 * s, 28 * s, 86 * s, 60 * s], fill=ink, width=8 * s)
        d.line([86 * s, 28 * s, 42 * s, 60 * s], fill=ink, width=8 * s)
    label = {"draw": "摸牌", "shout": "喊 UNO", "leave": "退出"}[kind]
    ctext(d, 64 * s, 101 * s, label, fnt(MS_YH_BOLD, 23 * s), ink, shadow=False)
    return img.resize((128, 128), Image.LANCZOS)


# --------------------------------------------------------------- HUD card font

# The action bar's hand HUD can span several lines. Vanilla text cannot insert line
# breaks in an action bar, but a bitmap-font glyph may be taller than one 9px text line:
# the client draws it with its top at (baseline - ascent). Each "band" therefore holds the
# same 54 cards drawn at the TOP of a taller cell (the cell grows upward from the
# baseline); the art of band b therefore starts 36*b GUI px higher than band 0, so
# consecutive bands used by consecutive HUD rows are spaced exactly 36 px apart.
# 2026-12-26 (1.1.2): the client samples a bitmap-font glyph at 1 texel = 1 GUI pixel
# (FontTexture uses NEAREST filtering at 256x256 per stitched sheet), so a 24x32 atlas
# is blown up 3x on the user's GUI scale 3 and looks chunky/blurry. Glyphs are therefore
# supersampled: the atlas stores 3x denser pixels (72x96) while the JSON "height" stays
# in GUI pixels (32), which makes the client draw 72x96 texels into a 24x32 GUI-pixel
# box -> 1 texel per screen pixel at GUI scale 3. The mod's Hud also turns the action
# bar's drop shadow off (shadowColor none), which was doubling every glyph edge.
FONT_OVERSAMPLE = 3      # atlas texels per GUI pixel
FONT_CELL_W = 72          # == 24*3; 72 * 54 = 3888 <= 4096 (bitmap font atlas width limit)
FONT_CARD_W, FONT_CARD_H = 24, 32
FONT_HEIGHT = 32          # rendered glyph height in GUI pixels of band 0 (ascent = height)
FONT_ROW_PITCH = 36       # vertical distance between two HUD rows
FONT_BANDS = 4            # maximum number of HUD rows
FONT_NORMAL_BASE = 0xE000
FONT_SELECTED_BASE = 0xE100
FONT_BAND_STRIDE = 0x200
FONT_ADVANCE = 25         # bitmap advance = int(0.5 + lastNonTransparentColumn) + 1
# "space" provider glyphs used to jump back to the left edge in the middle of a line.
SPACE_RESET_BASE = 0xF100  # U+F100 + count  -> advance = -12.5 * count
SPACE_LEAD_BASE = 0xF200   # U+F200 + d      -> advance = +12.5 * d (half a card width)


def _small_face(img, selected):
    """Supersampled HUD copy of a card face; the selected one gets a golden border."""
    tw, th = FONT_CARD_W * FONT_OVERSAMPLE, FONT_CARD_H * FONT_OVERSAMPLE
    small = img.resize((tw, th), Image.LANCZOS)
    small = small.filter(ImageFilter.UnsharpMask(radius=1.2, percent=55, threshold=2))
    if selected:
        d = ImageDraw.Draw(small)
        d.rounded_rectangle([0, 0, tw - 1, th - 1], radius=3 * FONT_OVERSAMPLE,
                            outline=(255, 196, 36, 255), width=2 * FONT_OVERSAMPLE)
    return small


def write_card_font(faces, pack_dir):
    """Bitmap font atlas with 4 bands (rows) of 54 normal + 54 selected glyphs, plus spacers."""
    tex_dir = os.path.join(pack_dir, "assets", "llsgllsg", "textures", "font")
    os.makedirs(tex_dir, exist_ok=True)
    font_dir = os.path.join(pack_dir, "assets", "llsgllsg", "font")
    os.makedirs(font_dir, exist_ok=True)
    providers = []
    names = ["cards.png", "cards_r1.png", "cards_r2.png", "cards_r3.png"]
    for band in range(FONT_BANDS):
        h = FONT_HEIGHT + FONT_ROW_PITCH * band
        th = h * FONT_OVERSAMPLE
        atlas = Image.new("RGBA", (FONT_CELL_W * len(faces), th * 2), (0, 0, 0, 0))
        for i, (_, img) in enumerate(faces):
            atlas.alpha_composite(_small_face(img, False), (i * FONT_CELL_W, 0))
            atlas.alpha_composite(_small_face(img, True), (i * FONT_CELL_W, th))
        atlas.save(os.path.join(tex_dir, names[band]), optimize=True)
        normal = FONT_NORMAL_BASE + band * FONT_BAND_STRIDE
        selected = FONT_SELECTED_BASE + band * FONT_BAND_STRIDE
        rows = [
            "".join(chr(normal + i) for i in range(len(faces))),
            "".join(chr(selected + i) for i in range(len(faces))),
        ]
        providers.append({
            "type": "bitmap",
            "file": "llsgllsg:font/" + names[band],
            "height": h,
            "ascent": h,
            "chars": rows,
        })
    advances = {}
    for c in range(1, 31):
        advances[chr(SPACE_RESET_BASE + c)] = -FONT_ADVANCE * 0.5 * c
    for d in range(0, 13):
        advances[chr(SPACE_LEAD_BASE + d)] = FONT_ADVANCE * 0.5 * d
    providers.append({"type": "space", "advances": advances})
    write_json(os.path.join(font_dir, "cards.json"), {"providers": providers}, ensure_ascii=True)
    return providers


def build():
    if os.path.isdir(PACK_DIR):
        shutil.rmtree(PACK_DIR)
    os.makedirs(DIST_DIR, exist_ok=True)

    faces = []  # (name, image)
    for suit in ("red", "yellow", "green", "blue"):
        for n in range(10):
            faces.append((f"{suit}_{n}", make_card(suit, "number", n)))
        faces.append((f"{suit}_skip", make_card(suit, "skip")))
        faces.append((f"{suit}_reverse", make_card(suit, "reverse")))
        faces.append((f"{suit}_draw2", make_card(suit, "draw2")))
    faces.append(("wild", make_card("wild", "wild")))
    faces.append(("wild_draw4", make_card("wild", "wild_draw4")))
    assert len(faces) == 54

    tex_dir = os.path.join(PACK_DIR, "assets", "llsgllsg", "textures", "item", "card")
    mod_dir = os.path.join(PACK_DIR, "assets", "llsgllsg", "models", "item", "card")
    os.makedirs(tex_dir, exist_ok=True)
    os.makedirs(mod_dir, exist_ok=True)

    for name, img in faces:
        img.save(os.path.join(tex_dir, name + ".png"), optimize=True)

    back = make_back()
    back.save(os.path.join(tex_dir, "back.png"), optimize=True)

    # edge texture: a tiny light vertical gradient strip used for the 1px card edges
    edge = Image.new("RGBA", (16, 16), (228, 220, 210, 255))
    ed = ImageDraw.Draw(edge)
    for y in range(16):
        v = 238 - y * 2
        ed.line([0, y, 15, y], fill=(v, v - 6, v - 14, 255))
    hand_tex_dir = os.path.join(PACK_DIR, "assets", "llsgllsg", "textures", "item")
    os.makedirs(hand_tex_dir, exist_ok=True)
    edge.save(os.path.join(hand_tex_dir, "card_edge.png"), optimize=True)
    make_hand_icon().save(os.path.join(hand_tex_dir, "hand_icon.png"), optimize=True)
    for icon_name, kind in ACTION_ICONS:
        make_action_icon(kind).save(os.path.join(hand_tex_dir, icon_name + ".png"), optimize=True)
    write_card_font(faces, PACK_DIR)

    # shared card model + per-face child models
    base = dict(CARD_BASE)
    base["textures"] = {"particle": "llsgllsg:item/card/back", "edge": "llsgllsg:item/card_edge"}
    for el in base["elements"]:
        # the edge UVs used "#edge" already
        pass
    write_json(os.path.join(PACK_DIR, "assets", "llsgllsg", "models", "item", "card_base.json"), base)

    model_order = []
    for name, _ in faces:
        write_json(os.path.join(mod_dir, name + ".json"), {
            "parent": "llsgllsg:item/card_base",
            "textures": {"tex": "llsgllsg:item/card/" + name}
        })
        model_order.append(("llsgllsg:item/card/" + name, name))
    write_json(os.path.join(mod_dir, "back.json"), {
        "parent": "llsgllsg:item/card_base",
        "textures": {"tex": "llsgllsg:item/card/back"}
    })
    model_order.append(("llsgllsg:item/card/back", "back"))

    write_json(os.path.join(PACK_DIR, "assets", "llsgllsg", "models", "item", "hand_icon.json"), {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": "llsgllsg:item/hand_icon"}
    })
    model_order.append(("llsgllsg:item/hand_icon", "hand_icon"))
    for icon_name, _ in ACTION_ICONS:
        write_json(os.path.join(PACK_DIR, "assets", "llsgllsg", "models", "item", icon_name + ".json"), {
            "parent": "minecraft:item/generated",
            "textures": {"layer0": "llsgllsg:item/" + icon_name}
        })
        model_order.append(("llsgllsg:item/" + icon_name, icon_name))

    # paper.json range dispatch: thresholds 1..(54 faces + back + hand icon + 3 action icons = 59)
    entries = []
    for i, (model, _) in enumerate(model_order, start=1):
        entries.append({"threshold": i, "model": {"type": "model", "model": model}})
    assert len(entries) == 59
    write_json(os.path.join(PACK_DIR, "assets", "minecraft", "items", "paper.json"), {
        "model": {
            "type": "range_dispatch",
            "property": "custom_model_data",
            "fallback": {"type": "model", "model": "minecraft:item/paper"},
            "entries": entries
        }
    })

    # 1.21.9+ uses a [major, minor] format range instead of the legacy pack_format.
    # The item-model / custom_model_data layout used here is identical on 26.2 ([88, 0])
    # and 26.3 ([97, 1]), so declare the whole supported span.
    mc = next((a for a in sys.argv[1:] if not a.startswith("--")), "auto").lower()
    if mc.startswith("26.2"):
        lo, hi = [88, 0], [88, 0]
    elif mc.startswith("26.3"):
        lo, hi = [97, 1], [97, 1]
    else:
        lo, hi = [88, 0], [97, 1]
    write_json(os.path.join(PACK_DIR, "pack.mcmeta"), {
        "pack": {
            "min_format": lo,
            "max_format": hi,
            "description": "UNO card models & textures (custom resource pack)"
        }
    })

    # ------------------------------------------------------------------ zip
    zpath = os.path.join(DIST_DIR, "UNO-ResourcePack.zip")
    if os.path.exists(zpath):
        os.remove(zpath)
    with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as zf:
        for base_dir, _, files in os.walk(PACK_DIR):
            for fn in sorted(files):
                full = os.path.join(base_dir, fn)
                rel = os.path.relpath(full, PACK_DIR).replace(os.sep, "/")
                zf.write(full, rel)

    # ------------------------------------------------------------- preview
    cols = 11
    rows = (len(faces) + 2 + cols - 1) // cols
    cell_w, cell_h = 134, 190
    pad = 14
    sheet = Image.new("RGBA", (cols * cell_w + pad, rows * cell_h + pad), (36, 40, 48, 255))
    for i, (name, img) in enumerate(faces + [("back", back)]):
        r_, c_ = divmod(i, cols)
        th = img.resize((110, 150), Image.LANCZOS)
        sheet.alpha_composite(th, (pad + c_ * cell_w + (cell_w - 110) // 2,
                                    pad + r_ * cell_h + (cell_h - 150) // 2))
    sheet.convert("RGB").save(os.path.join(DIST_DIR, "pack-preview.png"), optimize=True)

    print("faces:", len(faces), "models:", len(model_order))
    print("pack:", PACK_DIR)
    print("zip :", zpath, os.path.getsize(zpath), "bytes")


if __name__ == "__main__":
    build()
