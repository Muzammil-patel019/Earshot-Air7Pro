"""Automatic modes: sets noise control, equalizer and game mode by what is playing.

A rule starts when its app plays sound. A little after the sound stops, everything goes back
to how it was, except what was changed by hand meanwhile.
"""

import ntpath
import threading
import time
from collections.abc import Callable

import settings
from buds_protocol import ANCMode
from ui.eq_backend import PRESETS

FILE = "auto_modes.json"
HOLD = 12.0  # seconds of silence before a rule ends, so the gap between songs doesn't end it
SETTINGS = ("mode", "eq", "game")


def program(path: str) -> str:
    """Programs are told apart by file name, because updates often move them."""
    return ntpath.basename(path).lower()


def clean_rule(rule) -> dict | None:
    if not isinstance(rule, dict) or not isinstance(rule.get("path"), str):
        return None
    if not program(rule["path"]):
        return None
    mode, eq, game = (rule.get(key) for key in SETTINGS)
    return {
        "path": rule["path"],
        "name": str(rule.get("name") or ntpath.splitext(ntpath.basename(rule["path"]))[0])[:60],
        "mode": mode if isinstance(mode, str) and mode in ANCMode.__members__ else None,
        "eq": eq if isinstance(eq, str) and eq in PRESETS else None,
        "game": game if isinstance(game, bool) else None,
    }


class AutoModes:
    def __init__(
        self,
        current: Callable[[], dict],
        apply: Callable[[str, object], bool],
        on_change: Callable[[], None] = lambda: None,
        folder: str = settings.FOLDER,
        clock: Callable[[], float] = time.monotonic,
    ):
        """current() returns the value of each of SETTINGS; apply(name, value) changes one."""
        self._current = current
        self._apply = apply
        self._on_change = on_change
        self._folder = folder
        self._clock = clock
        self._guard = threading.RLock()
        saved = settings.load(FILE, folder)
        self.enabled = saved.get("enabled") is True
        rules = saved.get("rules")
        self.rules = [r for r in map(clean_rule, rules if isinstance(rules, list) else []) if r]
        # What a rule changed, as name: [before, set to]. Kept on disk in case the app is closed.
        changed = saved.get("changed")
        self._changed = changed if isinstance(changed, dict) else {}
        self._heard_at = 0.0
        self.active: str | None = None

    def _save(self) -> bool:
        data = {"enabled": self.enabled, "rules": self.rules, "changed": self._changed}
        return settings.save(FILE, data, self._folder)

    def set_enabled(self, enabled: bool) -> bool:
        with self._guard:
            self.enabled = enabled
            if not enabled:
                self._switch(None)
            return self._save()

    def set_rules(self, rules: list) -> bool:
        with self._guard:
            self.rules = [r for r in map(clean_rule, rules) if r]
            active = self._find(self.active)
            self._switch(active)  # an edit to the running rule shows at once
            return self._save()

    def _find(self, name: str | None) -> dict | None:
        return next((r for r in self.rules if program(r["path"]) == name), None)

    def update(self, connected: bool, playing: set[str]):
        """Call every few seconds with the paths of the programs that play sound."""
        with self._guard:
            if not connected or not self.enabled:
                if self.active:
                    self._switch(None)
                return
            names = {program(path) for path in playing}
            rule = next((r for r in self.rules if program(r["path"]) in names), None)
            now = self._clock()
            if rule:
                self._heard_at = now
                if program(rule["path"]) != self.active:
                    self._switch(rule)
            elif (self.active or self._changed) and now - self._heard_at >= HOLD:
                self._switch(None)

    def release(self):
        """Puts everything back. Call before the app closes."""
        with self._guard:
            self._switch(None)

    def _switch(self, rule: dict | None):
        was, had = self.active, dict(self._changed)
        now = self._current()
        for name in SETTINGS:
            wanted = rule[name] if rule else None
            before, set_to = self._changed.get(name, (now[name], None))
            touched = name in self._changed and now[name] != set_to
            if touched:  # changed by hand since, so that is the value to keep
                del self._changed[name]
                before = now[name]
                if rule and program(rule["path"]) == was and wanted == set_to:
                    continue
            if wanted is not None:
                if now[name] == wanted or self._apply(name, wanted):
                    self._changed[name] = [before, wanted]
            elif name in self._changed:
                if self._apply(name, before):
                    del self._changed[name]
                elif rule is None:
                    del self._changed[name]  # the buds are gone; don't surprise anyone later
        self.active = program(rule["path"]) if rule else None
        if self._changed != had:
            self._save()
        if self.active != was:
            self._on_change()
