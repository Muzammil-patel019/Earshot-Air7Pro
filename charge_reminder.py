"""Says in the evening when the earbuds or the case won't last through tomorrow."""

import datetime
from collections.abc import Callable

import settings

FILE = "charge_reminder.json"
HOURS = (20, 21, 22)
LATE = 3  # hours after which it is too late to be useful
RATED_LIFE = 450  # minutes with noise cancelling, from realme's figures
CASE_CHARGES = 3  # full charges for both buds in a full case, from the same figures
LOW_CASE = 15
ENOUGH_DAYS = 3  # with listening, out of the last LOOK_BACK
LOOK_BACK = 14
MARGIN = 1.5  # tomorrow may be a longer day than usual
FRESH = datetime.timedelta(hours=24)
FRESH_CASE = datetime.timedelta(hours=48)  # it only reports while it is open


def usual_minutes(days: dict[str, list[float]], today: datetime.date) -> float | None:
    """How long someone listens on a day they listen at all."""
    recent = [
        sum(days.get((today - datetime.timedelta(back)).isoformat(), ())[:3])
        for back in range(LOOK_BACK)
    ]
    heard = [minutes for minutes in recent if minutes >= 5]
    return sum(heard) / len(heard) if len(heard) >= ENOUGH_DAYS else None


def life_minutes(battery: dict[str, dict]) -> float:
    """The measured life of a full charge, or the rated one."""
    for month in sorted(battery, reverse=True):
        if life := battery[month].get("noise") or battery[month].get("off"):
            return life
    return RATED_LIFE


def in_words(minutes: float) -> str:
    rounded = max(10, round(minutes / 10) * 10)
    hours, rest = divmod(rounded, 60)
    return " ".join(filter(None, (hours and f"{hours}h", rest and f"{rest}m")))


def advice(
    level: int, case: int | None, life: float, usual: float | None
) -> tuple[str, str] | None:
    """A title and a text, or None if there is enough for tomorrow."""
    left = level / 100 * life
    if case is None:
        if usual is None or left >= usual:
            return None
        title, levels = "Put your buds in the case tonight", f"They are at {level}%."
    else:
        left += case / 100 * CASE_CHARGES * life
        if case > LOW_CASE and (usual is None or left >= usual * MARGIN):
            return None
        title, levels = "Charge your case tonight", f"Case at {case}%, buds at {level}%."
    text = f"{levels} That's about {in_words(left)} of sound."
    if usual is not None:
        text += f" You usually listen for {in_words(usual)} a day."
    return title, text


class ChargeReminder:
    def __init__(
        self,
        stats: Callable[[], dict],
        notify: Callable[[str, str], None] = lambda title, text: None,
        folder: str = settings.FOLDER,
        now: Callable[[], datetime.datetime] = datetime.datetime.now,
    ):
        self._stats = stats
        self.notify = notify
        self._folder = folder
        self._now = now
        saved = settings.load(FILE, folder)
        self.enabled = saved.get("enabled") is not False
        self.hour = saved.get("hour") if saved.get("hour") in HOURS else 21
        self._done = saved.get("done")  # the last day it had its say
        self._seen = {
            part: saved[part]
            for part in ("buds", "case")
            if isinstance(saved.get(part), list) and len(saved[part]) == 2
        }

    def _save(self) -> bool:
        data = {"enabled": self.enabled, "hour": self.hour, "done": self._done, **self._seen}
        return settings.save(FILE, data, self._folder)

    def set_enabled(self, enabled: bool) -> bool:
        self.enabled = enabled
        return self._save()

    def set_hour(self, hour: int) -> bool:
        if hour not in HOURS:
            return False
        self.hour = hour
        return self._save()

    def on_battery(self, battery: dict):
        """Remembers the levels, because in the evening the buds are often put away."""
        now = self._now().isoformat(timespec="minutes")
        levels = [battery[side] for side in ("left", "right") if battery.get(side) is not None]
        case = battery.get("case")
        if case is not None:
            self._seen["case"] = [100 if battery.get("charging_case") else case, now]
        if levels:
            self._seen["buds"] = [min(levels), now]
        self._save()

    def _level(self, part: str, fresh: datetime.timedelta) -> int | None:
        try:
            level, when = self._seen[part]
            age = self._now() - datetime.datetime.fromisoformat(when)
            return int(level) if age <= fresh else None
        except (KeyError, TypeError, ValueError):
            return None

    def look(self):
        """Call every minute or so."""
        now = self._now()
        today = now.date()
        if not self.enabled or self._done == today.isoformat():
            return
        if not self.hour <= now.hour < self.hour + LATE:
            return
        level = self._level("buds", FRESH)
        if level is None:
            return
        self._done = today.isoformat()
        self._save()
        stats = self._stats()
        said = advice(
            level,
            self._level("case", FRESH_CASE),
            life_minutes(stats["battery"]),
            usual_minutes(stats["days"], today),
        )
        if said:
            self.notify(*said)
