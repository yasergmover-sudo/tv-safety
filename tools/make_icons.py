#!/usr/bin/env python3
"""Regenerate every launcher and splash icon from one brand image.

    python3 tools/make_icons.py docs/brand/icon.png

Writes the adaptive foreground and monochrome layer (res/drawable-nodpi), the legacy
square and round icons (res/mipmap-*), and leaves res/drawable/ic_splash.xml pointing at
the foreground. The shield sits inside the 66dp safe zone of the 108dp adaptive canvas,
so no mask shape crops it.

Needs Pillow. No other dependency, nothing is downloaded.
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageOps
import numpy as np

CANVAS = 432      # 108dp at xxxhdpi
SCALE = 1.12      # artwork -> ~64% of the canvas, inside the safe zone
RES = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'app/src/main/res')
DPIS = [('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)]


def background_colour(src):
    px = src.load()
    w, h = src.size
    return min((px[0, 0], px[w - 1, 0], px[0, h - 1], px[w - 1, h - 1]), key=lambda c: sum(c))


def rounded(img, frac):
    w = img.size[0]
    m = Image.new('L', (w, w), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, w - 1], radius=int(w * frac), fill=255)
    out = Image.new('RGBA', (w, w), (0, 0, 0, 0))
    out.paste(img, (0, 0), m)
    return out


def circular(img):
    w = img.size[0]
    m = Image.new('L', (w, w), 0)
    ImageDraw.Draw(m).ellipse([0, 0, w - 1, w - 1], fill=255)
    out = Image.new('RGBA', (w, w), (0, 0, 0, 0))
    out.paste(img, (0, 0), m)
    return out


def silhouette(src):
    """A filled single-colour shape for themed icons: strokes closed, holes filled."""
    lum = np.asarray(src.convert('L')).astype(np.uint8)
    mask = Image.fromarray(((lum > 70) * 255).astype(np.uint8)).filter(ImageFilter.MaxFilter(11))
    inv = ImageOps.invert(mask)
    ImageDraw.floodfill(inv, (0, 0), 128)
    filled = np.asarray(mask).copy()
    filled[np.asarray(inv) == 255] = 255
    return Image.fromarray(filled)


def main(path):
    src = Image.open(path).convert('RGB')
    bg = background_colour(src)
    side = int(round(CANVAS * SCALE))
    off = (CANVAS - side) // 2

    fg = Image.new('RGBA', (CANVAS, CANVAS), bg + (255,))
    fg.paste(src.resize((side, side), Image.LANCZOS), (off, off))
    fg.save(os.path.join(RES, 'drawable-nodpi/ic_launcher_foreground.png'))

    mono = Image.new('RGBA', (CANVAS, CANVAS), (0, 0, 0, 0))
    mono.paste(Image.new('RGBA', (side, side), (255, 255, 255, 255)), (off, off),
               silhouette(src).resize((side, side), Image.LANCZOS))
    mono.save(os.path.join(RES, 'drawable-nodpi/ic_launcher_monochrome.png'))

    base = fg.convert('RGB')
    for dpi, px in DPIS:
        d = os.path.join(RES, 'mipmap-' + dpi)
        os.makedirs(d, exist_ok=True)
        big = base.resize((px * 4, px * 4), Image.LANCZOS)
        rounded(big, 0.22).resize((px, px), Image.LANCZOS).save(os.path.join(d, 'ic_launcher.png'))
        circular(big).resize((px, px), Image.LANCZOS).save(os.path.join(d, 'ic_launcher_round.png'))

    print('background #%02X%02X%02X' % bg)
    print('wrote adaptive foreground, monochrome layer and %d legacy sizes' % len(DPIS))


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    main(sys.argv[1])
