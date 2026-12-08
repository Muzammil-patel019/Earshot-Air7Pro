"""
Windows 11 Light/Dark theme and AccentPalette detection from the Registry.
"""

import winreg
from typing import Dict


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

    accent_light2 = "#3B7BF6"
    accent_dark1 = "#3B7BF6"

    try:
        with winreg.OpenKey(
            winreg.HKEY_CURRENT_USER,
            r"Software\Microsoft\Windows\Explorer\Accent",
        ) as k:
            pal, _ = winreg.QueryValueEx(k, "AccentPalette")
            if len(pal) >= 24:
                shades = [
                    f"#{pal[i]:02X}{pal[i+1]:02X}{pal[i+2]:02X}"
                    for i in range(0, 32, 4)
                ]
                accent_light2 = shades[1]
                accent_dark1 = shades[4]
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
                accent_dark1 = base
        except Exception:
            pass

    if is_dark:
        return {"mode": "Dark", "bg": "#0B0C10", "accent": accent_light2}
    return {"mode": "Light", "bg": "#ECECEC", "accent": accent_dark1}
