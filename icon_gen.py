"""
Generates clean, high-resolution icons for System Tray, GUI, and the Hero Earbuds graphic using Pillow.
"""

from PIL import Image, ImageDraw, ImageFilter
import os

def create_earbud_icon(color: tuple, bg_circle: bool = True, size: int = 64) -> Image.Image:
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    if bg_circle:
        pad = int(size * 0.08)
        draw.ellipse([pad, pad, size - pad, size - pad], fill=(245, 247, 250, 240), outline=color, width=max(2, int(size * 0.06)))

    # Draw Earbud glyph
    head_left = int(size * 0.32)
    head_top = int(size * 0.26)
    head_right = int(size * 0.68)
    head_bottom = int(size * 0.56)
    draw.ellipse([head_left, head_top, head_right, head_bottom], fill=color)

    stem_left = int(size * 0.44)
    stem_top = int(size * 0.46)
    stem_right = int(size * 0.56)
    stem_bottom = int(size * 0.78)
    draw.rounded_rectangle([stem_left, stem_top, stem_right, stem_bottom], radius=int(size * 0.05), fill=color)

    accent_r = int(size * 0.055)
    accent_x = int(size * 0.60)
    accent_y = int(size * 0.36)
    draw.ellipse([accent_x - accent_r, accent_y - accent_r, accent_x + accent_r, accent_y + accent_r], fill=(255, 255, 255, 235))

    return img


def create_hero_earbuds_graphic(width: int = 240, height: int = 120) -> Image.Image:
    """
    Creates a clean, modern, 4x-supersampled minimalist illustration of a pair of
    Realme Buds Air 7 earbuds with soft shadows (inspired by Bose QC Earbuds UI).
    """
    scale = 4
    w, h = width * scale, height * scale
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))

    # Soft shadow layer
    shadow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    s_draw = ImageDraw.Draw(shadow)
    s_draw.ellipse([int(w * 0.23), int(h * 0.76), int(w * 0.43), int(h * 0.87)], fill=(15, 23, 42, 34))
    s_draw.ellipse([int(w * 0.57), int(h * 0.76), int(w * 0.77), int(h * 0.87)], fill=(15, 23, 42, 34))
    shadow = shadow.filter(ImageFilter.GaussianBlur(radius=6 * scale))
    img = Image.alpha_composite(img, shadow)

    def draw_single_bud(is_right: bool) -> Image.Image:
        bud = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        d = ImageDraw.Draw(bud)

        # Coordinates centered around left or right position
        cx = int(w * (0.64 if is_right else 0.36))
        cy = int(h * 0.36)
        dir_sign = -1 if is_right else 1

        # Silicone ear tip (pointing inward)
        tip_cx = cx + dir_sign * int(w * 0.068)
        tip_cy = cy + int(h * 0.01)
        d.ellipse(
            [tip_cx - 26 * scale, tip_cy - 18 * scale, tip_cx + 26 * scale, tip_cy + 18 * scale],
            fill=(55, 65, 81, 255),
            outline=(31, 41, 55, 255),
            width=2 * scale
        )

        # Stem
        stem_x = cx - dir_sign * int(w * 0.018)
        d.rounded_rectangle(
            [stem_x - 10 * scale, cy + 4 * scale, stem_x + 10 * scale, cy + 56 * scale],
            radius=9 * scale,
            fill=(30, 41, 59, 255),
            outline=(15, 23, 42, 255),
            width=2 * scale
        )
        # Subtle metallic highlight on stem
        d.rounded_rectangle(
            [stem_x - 4 * scale, cy + 12 * scale, stem_x + 1 * scale, cy + 48 * scale],
            radius=3 * scale,
            fill=(100, 116, 139, 150)
        )

        # Main rounded head
        d.ellipse(
            [cx - 28 * scale, cy - 26 * scale, cx + 28 * scale, cy + 26 * scale],
            fill=(38, 48, 66, 255),
            outline=(15, 23, 42, 255),
            width=2 * scale
        )
        # Top-left glossy highlight
        d.ellipse(
            [cx - 18 * scale, cy - 19 * scale, cx + 8 * scale, cy - 2 * scale],
            fill=(148, 163, 184, 90)
        )
        # Acoustic mesh / mic accent
        dot_x = cx - dir_sign * 8 * scale
        d.ellipse(
            [dot_x - 4 * scale, cy - 4 * scale, dot_x + 4 * scale, cy + 4 * scale],
            fill=(14, 165, 233, 210)
        )

        return bud

    img = Image.alpha_composite(img, draw_single_bud(is_right=False))
    img = Image.alpha_composite(img, draw_single_bud(is_right=True))

    return img.resize((width, height), Image.LANCZOS)


def generate_all_icons(output_dir: str):
    os.makedirs(output_dir, exist_ok=True)

    # Colors
    TEAL = (14, 165, 233, 255)      # ANC active (clean cyan/blue)
    GREEN = (16, 185, 129, 255)     # Transparency active (clean emerald)
    SLATE = (71, 85, 105, 255)      # Normal mode
    ORANGE = (245, 158, 11, 255)    # Disconnected

    icons = {
        "icon_anc.png": create_earbud_icon(TEAL),
        "icon_transparency.png": create_earbud_icon(GREEN),
        "icon_normal.png": create_earbud_icon(SLATE),
        "icon_disconnected.png": create_earbud_icon(ORANGE),
        "hero_buds.png": create_hero_earbuds_graphic(240, 118),
    }

    for name, img in icons.items():
        path = os.path.join(output_dir, name)
        img.save(path)

    # Also save .ico
    app_ico_path = os.path.join(output_dir, "app_icon.ico")
    icons["icon_anc.png"].save(app_ico_path, format="ICO", sizes=[(64, 64), (48, 48), (32, 32), (16, 16)])

    return icons

if __name__ == "__main__":
    generate_all_icons(os.path.dirname(__file__))
    print("Generated all icons and hero graphic successfully!")
