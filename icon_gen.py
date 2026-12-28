"""Draws the Earshot mark and every icon made from it, using Pillow.

The mark is one line that is both a lowercase e and an ear. The glowing tile behind it is
"logo/Earshot background 1024.png". Run this file to redraw all the icons after changing either.
"""

import math
import os
from itertools import pairwise

from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
INK_HIGH, INK_LOW = (255, 255, 255), (255, 226, 206)  # the mark, from top to bottom
MUTED = (150, 150, 147)

# The shape, on a 256 x 256 tile: a big circle for the ear, a small one for the lobe.
EAR, EAR_R = (128, 104), 56
LOBE, LOBE_R = (125, 181), 27
BAR_DROP = 9  # the bar sits this far below the middle of the ear
START_X = 114
LINE = 30.5
MIDDLE = (131, 130)  # of the finished shape
ZOOM = 0.87
BEND = 15  # degrees; how much the neck curves in


def outline(steps: int = 64) -> list:
    """Points along the line, from the end of the bar to the tip of the lobe."""
    (ex, ey), (lx, ly) = EAR, LOBE
    away = math.atan2(ly - ey, lx - ex) + math.acos((EAR_R - LOBE_R) / math.dist(EAR, LOBE))
    leave, join = away - math.radians(BEND) * 0.9, away + math.radians(BEND) * 0.9
    start = math.asin(BAR_DROP / EAR_R)

    def on(centre, radius, angle):
        return centre[0] + radius * math.cos(angle), centre[1] + radius * math.sin(angle)

    points = [(START_X, ey + BAR_DROP)]
    sweep = start + 2 * math.pi - leave
    points += [on(EAR, EAR_R, start - sweep * i / steps) for i in range(steps + 1)]
    a, b = points[-1], on(LOBE, LOBE_R, join)
    reach = math.dist(a, b) * 0.4
    a2 = (a[0] + reach * math.sin(leave), a[1] - reach * math.cos(leave))
    b2 = (b[0] - reach * math.sin(join), b[1] + reach * math.cos(join))
    for i in range(1, steps + 1):
        t = i / steps
        w = ((1 - t) ** 3, 3 * t * (1 - t) ** 2, 3 * t * t * (1 - t), t**3)
        points.append(
            tuple(sum(k * p[n] for k, p in zip(w, (a, a2, b2, b), strict=True)) for n in (0, 1))
        )
    end = math.radians(-2)
    points += [on(LOBE, LOBE_R, join + (end - join) * i / steps) for i in range(1, steps + 1)]
    return points


def recolour(tile: Image.Image, name: str) -> Image.Image:
    """The tray shows the noise mode as the light behind the mark."""
    if name == "anc":
        return tile
    red, green, blue, alpha = tile.split()
    if name == "transparency":
        return Image.merge("RGBA", (blue, red, green, alpha))
    grey = tile.convert("L").point(lambda n: n * (0.5 if name == "normal" else 0.2) + 14)
    return Image.merge("RGBA", (grey, grey, grey, alpha))


def draw_icon(size: int, name: str = "anc") -> Image.Image:
    # Small sizes get a bigger, bolder mark so it stays readable.
    small = max(0.0, min(1.0, (64 - size) / 48))
    zoom = ZOOM * (1 + 0.14 * small)
    width = LINE * (1 + 0.1 * small)
    over = max(1, 1024 // size)
    side = size * over
    k = side / 256
    mask = Image.new("L", (side, side), 0)
    draw = ImageDraw.Draw(mask)
    for (x0, y0), (x1, y1) in pairwise(outline()):
        n = max(1, math.ceil(math.dist((x0, y0), (x1, y1)) * k))
        for i in range(n + 1):
            x = (128 + (x0 + (x1 - x0) * i / n - MIDDLE[0]) * zoom) * k
            y = (128 + (y0 + (y1 - y0) * i / n - MIDDLE[1]) * zoom) * k
            r = width / 2 * zoom * k
            draw.ellipse((x - r, y - r, x + r, y + r), fill=255)

    tile = Image.open(os.path.join(HERE, "logo", "Earshot background 1024.png")).convert("RGBA")
    tile = recolour(tile, name).resize((side, side), Image.LANCZOS)
    outside = tile.getchannel("A")
    shadow = Image.new("L", mask.size, 0)
    shadow.paste(mask.filter(ImageFilter.GaussianBlur(6.5 * k)), (0, round(3.5 * k)))
    black = Image.new("RGBA", mask.size, (0, 0, 0, 255))
    tile = Image.composite(black, tile, shadow.point(lambda n: n * 0.42))
    ink = Image.linear_gradient("L").resize(mask.size)
    low = MUTED if name == "disconnected" else INK_LOW
    high = MUTED if name == "disconnected" else INK_HIGH
    tones = [
        ink.point(lambda n, a=a, b=b: a + (b - a) * n / 255) for a, b in zip(high, low, strict=True)
    ]
    tile = Image.composite(Image.merge("RGB", tones).convert("RGBA"), tile, mask)
    tile.putalpha(outside)
    return tile.resize((size, size), Image.LANCZOS)


def generate_all_icons(output_dir: str):
    os.makedirs(os.path.join(output_dir, "logo"), exist_ok=True)
    for name in ("anc", "transparency", "normal", "disconnected"):
        draw_icon(32, name).save(os.path.join(output_dir, f"icon_{name}.png"))
    draw_icon(256).save(os.path.join(output_dir, "app_logo.png"))
    draw_icon(1024).save(os.path.join(output_dir, "logo", "Earshot icon 1024.png"))
    page = os.path.join(output_dir, "ui", "web", "icon.webp")
    if os.path.isdir(os.path.dirname(page)):
        draw_icon(288).save(page, quality=90)
    sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256]
    icons = [draw_icon(s) for s in sizes]
    icons[-1].save(
        os.path.join(output_dir, "app_icon.ico"),
        format="ICO",
        sizes=[(s, s) for s in sizes],
        append_images=icons[:-1],
    )


if __name__ == "__main__":
    generate_all_icons(HERE)
