"""Keeps the equalizer on the earbuds, so it sounds the same on every device they connect to.

The app uses one preset on the buds, under its own name. While that one is selected, the buds
do the work and this PC leaves the sound alone. That is the default, until someone decides
otherwise here or on another device.
"""

import math
import threading

import settings
from ui.eq_backend import MAX_GAIN, PRESETS

NAME = "Earshot"
FILE = "buds_eq.json"
OWN_SOUND = 0  # the preset realme calls Pure Raw


def whole(gains: list[float]) -> list[int]:
    """The buds only know whole decibels. The same rounding as wholeGain in eq.js."""
    return [
        int(math.copysign(math.floor(abs(gain) + 0.5), gain))
        for gain in (max(-MAX_GAIN, min(MAX_GAIN, g)) for g in gains)
    ]


def preset_of(gains: list[int]) -> str:
    """The name of the app's preset that gives this curve on the buds."""
    names = (name for name in PRESETS if name != "Custom" and whole(PRESETS[name]) == gains)
    return next(names, "Custom")


def ours(presets: list[dict]) -> dict | None:
    return next((p for p in presets if p["name"] == NAME), None)


class BudsEqualizer:
    def __init__(self, transport, folder: str = settings.FOLDER):
        self._transport = transport
        self._folder = folder
        saved = settings.load(FILE, folder)
        self.active = saved.get("active") is True
        self.waiting = saved.get("waiting") is True  # changed while the buds were away
        self.undecided = saved.get("decided") is not True
        before = saved.get("before")
        self._before = before if isinstance(before, int) else OWN_SOUND  # what they used first
        self._writing = threading.Lock()

    def _save(self):
        data = {
            "active": self.active,
            "waiting": self.waiting,
            "before": self._before,
            "decided": not self.undecided,
        }
        settings.save(FILE, data, self._folder)

    def put(self, gains: list[float]) -> bool:
        """Sends the curve and checks that the buds now use it."""
        curve = whole(gains)
        with self._writing:
            self.active = True
            done = self._transport.is_connected and self._store(curve)
            self.waiting = not done
            if done:
                self.undecided = False
            self._save()
            return done

    def _store(self, curve: list[int]) -> bool:
        presets = self._transport.eq_presets()
        if presets is None:
            return False
        kept = ours(presets)
        if kept and kept["selected"] and kept["gains"] == curve:
            return True
        if not kept or not kept["selected"]:
            before = self._transport.eq_in_use()
            self._before = OWN_SOUND if before is None else before
        if kept is None:
            if not self._transport.save_eq_preset(None, NAME, curve):
                return False
            kept = ours(self._transport.eq_presets() or [])
            if kept is None:
                return False
        if not self._transport.save_eq_preset(kept["id"], NAME, curve):
            return False
        now = ours(self._transport.eq_presets() or [])
        return bool(now) and now["selected"] and now["gains"] == curve

    def give_up(self):
        """The buds didn't take the first curve, so the sound stays on this PC."""
        self.active = self.waiting = False
        self._save()
        self.undecided = False  # until the next start, when there may be room for it

    def take_off(self) -> bool:
        """Gives the buds the preset back that they had before."""
        with self._writing:
            if self.active and not self._transport.select_eq(self._before):
                return False
            self.active = self.waiting = self.undecided = False
            self._save()
            return True

    def on_report(self, presets: list[dict]) -> list[int] | None:
        """News of the presets on the buds. Returns the curve if ours is the one in use."""
        kept = ours(presets)
        active = bool(kept) and kept["selected"]
        if active != self.active or (active and self.undecided):
            self.active = active
            self.undecided = False
            self._save()
        return kept["gains"] if self.active else None
