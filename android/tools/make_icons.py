#!/usr/bin/env python3
"""Generate launcher icons and the in-app header logo from logo.jpeg."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "tools" / "logo.jpeg"
RES = ROOT / "app" / "src" / "main" / "res"

src = Image.open(SRC).convert("RGB")
w, h = src.size

def rounded(im, radius_ratio=0.22, size=None, pad_ratio=0.0, bg=None):
    """Return RGBA image with the logo drawn as a rounded square."""
    if size is None:
        size = im.size[0]
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    inset = int(size * pad_ratio)
    inner = size - 2 * inset
    logo = im.resize((inner, inner), Image.LANCZOS).convert("RGBA")
    mask = Image.new("L", (inner, inner), 0)
    d = ImageDraw.Draw(mask)
    d.rounded_rectangle((0, 0, inner - 1, inner - 1), radius=int(inner * radius_ratio), fill=255)
    # subtle gold rim
    canvas.paste(logo, (inset, inset), mask)
    if inner >= 48:
        rim = ImageDraw.Draw(canvas)
        rim.rounded_rectangle((inset, inset, inset + inner - 1, inset + inner - 1),
                              radius=int(inner * radius_ratio), outline=(201, 154, 75, 190),
                              width=max(1, inner // 110))
    return canvas

def circle_icon(im, size):
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    logo = im.resize((size, size), Image.LANCZOS).convert("RGBA")
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, size - 1, size - 1), fill=255)
    canvas.paste(logo, (0, 0), mask)
    rim = ImageDraw.Draw(canvas)
    rim.ellipse((0, 0, size - 1, size - 1), outline=(201, 154, 75, 210), width=max(1, size // 90))
    return canvas

# Legacy square / round icons
for density, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
    d = RES / ("mipmap-" + density)
    d.mkdir(parents=True, exist_ok=True)
    rounded(src, 0.22, px).save(d / "ic_launcher.png")
    circle_icon(src, px).save(d / "ic_launcher_round.png")
    # Adaptive foreground: 108dp canvas, logo at 70% in the centre
    fg = rounded(src, 0.20, int(px * 108 / 48), pad_ratio=0.15)
    fg.save(d / "ic_launcher_foreground.png")

# In-app header logo (round, high resolution)
(RES / "drawable-nodpi").mkdir(parents=True, exist_ok=True)
circle_icon(src, 512).save(RES / "drawable-nodpi" / "logo_header.png")

# Background colour for adaptive icon
edge = src.crop((0, 0, 24, 24)).resize((1, 1)).getpixel((0, 0))
print("edge colour:", "#%02X%02X%02X" % edge)
print("icons written to", RES)
