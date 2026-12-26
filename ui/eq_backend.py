"""Saves the equalizer and applies it to Windows audio through Equalizer APO."""

import os

import settings

BANDS_HZ = (60, 230, 910, 3600, 7500, 14000)
PRESETS = ("Balanced", "Bass Boost", "Serenade", "Clear Vocals", "Custom")
FLAT = [0.0] * len(BANDS_HZ)
MAX_GAIN = 6.0
FILE = "eq_settings.json"

APO_DIR = r"C:\Program Files\EqualizerAPO\config"
APO_CONFIG = os.path.join(APO_DIR, "config.txt")
APO_FILE = "realme_buds_eq.txt"
APO_INCLUDE = f"Include: {APO_FILE}"


def _clean_gains(gains) -> list[float] | None:
    if not isinstance(gains, list) or len(gains) != len(BANDS_HZ):
        return None
    try:
        return [max(-MAX_GAIN, min(MAX_GAIN, float(gain))) for gain in gains]
    except (TypeError, ValueError):
        return None


class EqualizerBackend:
    def load_settings(self) -> dict:
        saved = settings.load(FILE)
        preset, gains = saved.get("preset"), _clean_gains(saved.get("gains"))
        custom = _clean_gains(saved.get("custom_gains"))
        if preset not in PRESETS or gains is None:
            return {"preset": "Balanced", "gains": list(FLAT), "custom_gains": custom}
        if custom is None and preset == "Custom":
            custom = list(gains)  # saved before custom_gains existed
        return {"preset": preset, "gains": gains, "custom_gains": custom}

    def save_settings(self, preset: str, gains: list[float], custom_gains: list[float] | None):
        settings.save(FILE, {"preset": preset, "gains": gains, "custom_gains": custom_gains})

    def apply_gains(self, gains: list[float]) -> str:
        """Hands the curve to Equalizer APO. Returns the result as shown in the app."""
        if not os.path.exists(APO_CONFIG):
            return "Equalizer APO not detected"
        points = "; ".join(f"{hz} {gain:.1f}" for hz, gain in zip(BANDS_HZ, gains, strict=True))
        try:
            with open(os.path.join(APO_DIR, APO_FILE), "w", encoding="utf-8") as f:
                f.write(f"# Written by Earshot\nGraphicEQ: {points}\n")
            with open(APO_CONFIG, encoding="utf-8", errors="ignore") as f:
                config = f.read()
            if APO_INCLUDE not in config:
                gap = "\n" if config and not config.endswith("\n") else ""
                with open(APO_CONFIG, "a", encoding="utf-8") as f:
                    f.write(f"{gap}{APO_INCLUDE}\n")
        except PermissionError:
            return "Windows didn't allow writing to Equalizer APO's config folder"
        except OSError as exc:
            return f"Equalizer APO error: {exc}"
        return "Active via Equalizer APO"
