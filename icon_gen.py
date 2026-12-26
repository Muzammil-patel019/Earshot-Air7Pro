"""Draws the Earshot mark and every icon made from it, using Pillow.

The mark is one line that is both a lowercase e and an ear, with an earbud sitting in it.
Run this file to redraw all the icons after changing the shape or colours below.
"""

import math
import os
from itertools import pairwise

from PIL import Image, ImageDraw

INK = (242, 241, 238, 255)
TILE = (22, 22, 22, 255)
TILE_EDGE = (58, 58, 57, 255)
SIGNAL = (255, 106, 61, 255)  # the earbud, and noise cancelling in the tray
LIVE = (61, 220, 132, 255)  # transparency
MUTED = (150, 150, 147, 255)  # noise control off, or not connected

# The shape, on a 256 x 256 tile: a big circle for the ear, a small one for the lobe.
EAR, EAR_R = (128, 104), 56
LOBE, LOBE_R = (125, 181), 27
BAR_DROP = 9  # the bar sits this far below the middle of the ear
BUD_X = 114
LINE = 24
BUD_R = 17.8
BEND = 15  # degrees; how much the neck curves in


def outline(steps: int = 64) -> list:
    """Points along the line, from the bud to the tip of the lobe."""
    (ex, ey), (lx, ly) = EAR, LOBE
    away = math.atan2(ly - ey, lx - ex) + math.acos((EAR_R - LOBE_R) / math.dist(EAR, LOBE))
    leave, join = away - math.radians(BEND) * 0.9, away + math.radians(BEND) * 0.9
    start = math.asin(BAR_DROP / EAR_R)

    def on(centre, radius, angle):
        return centre[0] + radius * math.cos(angle), centre[1] + radius * math.sin(angle)

    points = [(BUD_X, ey + BAR_DROP)]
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


def draw_icon(size: int, ink=INK, bud=SIGNAL, tile=True) -> Image.Image:
    # Small sizes get a bigger, bolder mark so it stays readable.
    small = max(0.0, min(1.0, (48 - size) / 32))
    zoom = 1 + 0.2 * small
    over = max(4, 1024 // size)
    k = size * over / 256
    img = Image.new("RGBA", (size * over, size * over), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    if tile:
        box = (0, 0, size * over - 1, size * over - 1)
        draw.rounded_rectangle(
            box, radius=58 * k, fill=TILE, outline=TILE_EDGE, width=round(max(2.5 * k, over * 0.6))
        )

    def dot(x, y, r, colour):
        x, y, r = (128 + (x - 128) * zoom) * k, (128 + (y - 128) * zoom) * k, r * zoom * k
        draw.ellipse((x - r, y - r, x + r, y + r), fill=colour)

    points = outline()
    width = LINE * (1 + 0.12 * small)
    for (x0, y0), (x1, y1) in pairwise(points):
        n = max(1, math.ceil(math.dist((x0, y0), (x1, y1)) * k))
        for i in range(n + 1):
            dot(x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n, width / 2, ink)
    dot(*points[0], BUD_R * (1 + 0.2 * small), bud)
    return img.resize((size, size), Image.LANCZOS)


def generate_all_icons(output_dir: str):
    os.makedirs(output_dir, exist_ok=True)
    for name, ink, bud in (
        ("icon_anc.png", INK, SIGNAL),
        ("icon_transparency.png", INK, LIVE),
        ("icon_normal.png", INK, MUTED),
        ("icon_disconnected.png", MUTED, TILE_EDGE),
    ):
        draw_icon(32, ink, bud).save(os.path.join(output_dir, name))
    draw_icon(256).save(os.path.join(output_dir, "app_logo.png"))
    sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256]
    icons = [draw_icon(s) for s in sizes]
    icons[-1].save(
        os.path.join(output_dir, "app_icon.ico"),
        format="ICO",
        sizes=[(s, s) for s in sizes],
        append_images=icons[:-1],
    )


if __name__ == "__main__":
    generate_all_icons(os.path.dirname(os.path.abspath(__file__)))
