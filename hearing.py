"""Keeps the result of the hearing test: how much each ear needs at six pitches."""

import settings

FILE = "hearing.json"
PITCHES = 6
MOST = 6.0  # decibels


def _ear(gains) -> list[float] | None:
    if not isinstance(gains, list) or len(gains) != PITCHES:
        return None
    if not all(isinstance(g, (int, float)) and not isinstance(g, bool) for g in gains):
        return None
    return [max(0.0, min(MOST, float(g))) for g in gains]


def clean(profile) -> dict | None:
    if not isinstance(profile, dict):
        return None
    left, right = _ear(profile.get("left")), _ear(profile.get("right"))
    if left is None or right is None:
        return None
    return {"left": left, "right": right, "date": str(profile.get("date", ""))[:10]}


class HearingProfile:
    def __init__(self, folder: str = settings.FOLDER):
        self._folder = folder
        saved = settings.load(FILE, folder)
        self.profile = clean(saved.get("profile"))
        self.on = saved.get("on") is True and self.profile is not None

    def set(self, profile, on: bool) -> bool:
        self.profile = clean(profile)
        self.on = on and self.profile is not None
        return settings.save(FILE, {"profile": self.profile, "on": self.on}, self._folder)

    @property
    def in_use(self) -> dict | None:
        return self.profile if self.on else None
