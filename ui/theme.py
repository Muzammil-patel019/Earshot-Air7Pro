"""
Windows 11 Fluent Theme, Accent Palette, and DWM Window Styling.
"""

import ctypes
import winreg
from typing import Dict, Tuple
from PIL import Image, ImageDraw
import customtkinter as ctk

FONT_DISPLAY = "Segoe UI Variable Display"
FONT_TEXT = "Segoe UI Variable Text"
FONT_SMALL = "Segoe UI Variable Small"
FONT_ICONS = "Segoe Fluent Icons"


def _hex_to_rgb(hex_color: str) -> Tuple[int, int, int]:
    h = hex_color.lstrip("#")
    return int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)


def _rgb_to_hex(rgb: Tuple[int, int, int]) -> str:
    return f"#{rgb[0]:02X}{rgb[1]:02X}{rgb[2]:02X}"


def blend_hex(fg_hex: str, bg_hex: str, alpha: float) -> str:
    """Blends fg_hex over bg_hex with weight alpha (0.0 .. 1.0)."""
    fr, fg, fb = _hex_to_rgb(fg_hex)
    br, bg, bb = _hex_to_rgb(bg_hex)
    r = int(round(fr * alpha + br * (1.0 - alpha)))
    g = int(round(fg * alpha + bg * (1.0 - alpha)))
    b = int(round(fb * alpha + bb * (1.0 - alpha)))
    return _rgb_to_hex((max(0, min(255, r)), max(0, min(255, g)), max(0, min(255, b))))


def _luminance(hex_color: str) -> float:
    r, g, b = _hex_to_rgb(hex_color)
    return (0.299 * r + 0.587 * g + 0.114 * b) / 255.0


def _hex_to_colorref(hex_color: str) -> int:
    """Converts #RRGGBB to Windows COLORREF 0x00BBGGRR."""
    r, g, b = _hex_to_rgb(hex_color)
    return (b << 16) | (g << 8) | r


def get_windows_theme() -> Dict[str, str]:
    """Reads Windows 11 Light/Dark theme and AccentPalette from the Registry."""
    is_dark = True
    try:
        with winreg.OpenKey(
            winreg.HKEY_CURRENT_USER,
            r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize",
        ) as k:
            apps_light, _ = winreg.QueryValueEx(k, "AppsUseLightTheme")
            is_dark = (apps_light == 0)
    except Exception:
        pass

    accent_light2 = "#60CDFF"
    accent_light1 = "#3AA0F3"
    accent_base = "#0078D4"
    accent_dark1 = "#0067C0"
    accent_dark2 = "#005FB8"

    try:
        with winreg.OpenKey(
            winreg.HKEY_CURRENT_USER,
            r"Software\Microsoft\Windows\CurrentVersion\Explorer\Accent",
        ) as k:
            pal, _ = winreg.QueryValueEx(k, "AccentPalette")
            if len(pal) >= 24:
                shades = [
                    f"#{pal[i]:02X}{pal[i+1]:02X}{pal[i+2]:02X}"
                    for i in range(0, 32, 4)
                ]
                accent_light2 = shades[1]
                accent_light1 = shades[2]
                accent_base = shades[3]
                accent_dark1 = shades[4]
                accent_dark2 = shades[5]
    except Exception:
        try:
            with winreg.OpenKey(
                winreg.HKEY_CURRENT_USER,
                r"Software\Microsoft\Windows\DWM",
            ) as k:
                acc, _ = winreg.QueryValueEx(k, "AccentColor")
                r, g, b = acc & 0xFF, (acc >> 8) & 0xFF, (acc >> 16) & 0xFF
                base = f"#{r:02X}{g:02X}{b:02X}"
                accent_light2 = base
                accent_light1 = base
                accent_base = base
                accent_dark1 = base
                accent_dark2 = base
        except Exception:
            pass

    if is_dark:
        bg = "#1C1C1C"
        accent = accent_light2
        accent_hover = accent_light1
        accent_text = "#141414" if _luminance(accent) > 0.55 else "#FFFFFF"
        sidebar_top = blend_hex(accent_base, "#1E1E1E", 0.16)
        sidebar_top = bg
        sidebar_bg = bg
        sidebar_bot = bg
        return {
            "mode": "Dark",
            "bg": bg,
            "sidebar_bg": sidebar_bg,
            "sidebar_top": sidebar_top,
            "sidebar_bot": sidebar_bot,
            "nav_hover": blend_hex("#FFFFFF", sidebar_bg, 0.06),
            "nav_active": blend_hex("#FFFFFF", sidebar_bg, 0.11),
            "pill_bg": blend_hex("#FFFFFF", sidebar_bg, 0.06),
            "pill_hover": blend_hex("#FFFFFF", sidebar_bg, 0.10),
            "card": "#262626",
            "sub_card": "#202020",
            "tile": "#2F2F2F",
            "tile_hover": "#3A3A3A",
            "border": "#343434",
            "tile_border": "#404040",
            "text": "#FFFFFF",
            "text_sec": "#A6A6A6",
            "switch_off": "#484848",
            "accent": accent,
            "accent_hover": accent_hover,
            "accent_text": accent_text,
            "status_ok": "#6CCB5F",
        }
    else:
        bg = "#FFFFFF"
        accent = accent_dark1
        accent_hover = accent_dark2
        accent_text = "#141414" if _luminance(accent) > 0.55 else "#FFFFFF"
        sidebar_top = bg
        sidebar_bg = bg
        sidebar_bot = bg
        return {
            "mode": "Light",
            "bg": bg,
            "sidebar_bg": sidebar_bg,
            "sidebar_top": sidebar_top,
            "sidebar_bot": sidebar_bot,
            "nav_hover": "#F3F3F3",
            "nav_active": "#EAEAEA",
            "pill_bg": "#F3F3F3",
            "pill_hover": "#E6E6E6",
            "card": "#F9F9F9",
            "sub_card": "#F3F3F3",
            "tile": "#F3F3F3",
            "tile_hover": "#E6E6E6",
            "border": "#E5E5E5",
            "tile_border": "#D1D1D1",
            "text": "#1A1A1A",
            "text_sec": "#5C5C5C",
            "switch_off": "#8A8A8A",
            "accent": accent,
            "accent_hover": accent_hover,
            "accent_text": accent_text,
            "status_ok": "#0F7B0F",
        }


def create_sidebar_gradient_image(width: int, height: int, top_hex: str, bot_hex: str) -> ctk.CTkImage:
    """Creates a subtle top-to-bottom accent-tinted gradient image for the sidebar."""
    tr, tg, tb = _hex_to_rgb(top_hex)
    br, bg, bb = _hex_to_rgb(bot_hex)
    img = Image.new("RGB", (max(1, width), max(1, height)))
    draw = ImageDraw.Draw(img)
    h = max(1, height - 1)
    for y in range(height):
        t = y / h
        r = int(tr + (br - tr) * t)
        g = int(tg + (bg - tg) * t)
        b = int(tb + (bb - tb) * t)
        draw.line([(0, y), (width, y)], fill=(r, g, b))
    return ctk.CTkImage(light_image=img, dark_image=img, size=(width, height))


def apply_windows_dwm_style(window, theme: Dict[str, str]):
    """Applies Windows 11 native titlebar theme, rounded corners, and caption color."""
    try:
        window.update_idletasks()
        hwnd = ctypes.windll.user32.GetParent(window.winfo_id()) or window.winfo_id()
        dwmapi = ctypes.windll.dwmapi

        dark_mode = ctypes.c_int(1 if theme["mode"] == "Dark" else 0)
        dwmapi.DwmSetWindowAttribute(hwnd, 20, ctypes.byref(dark_mode), ctypes.sizeof(dark_mode))

        corner_pref = ctypes.c_int(2)
        dwmapi.DwmSetWindowAttribute(hwnd, 33, ctypes.byref(corner_pref), ctypes.sizeof(corner_pref))

        caption_color = ctypes.c_int(_hex_to_colorref(theme["bg"]))
        dwmapi.DwmSetWindowAttribute(hwnd, 35, ctypes.byref(caption_color), ctypes.sizeof(caption_color))
    except Exception as e:
        print(f"[Theme] DWM styling skipped: {e}")


def set_dwm_backdrop(window, enabled: bool):
    """Temporarily disables or restores Windows 11 DWM backdrop during resize drags."""
    try:
        hwnd = ctypes.windll.user32.GetParent(window.winfo_id()) or window.winfo_id()
        # 1 = DWMSBT_NONE (Solid), 3 = DWMSBT_TRANSIENTWINDOW (Acrylic) / 2 = Mica
        val = ctypes.c_int(2 if enabled else 1)
        ctypes.windll.dwmapi.DwmSetWindowAttribute(hwnd, 38, ctypes.byref(val), ctypes.sizeof(val))
    except Exception:
        pass
