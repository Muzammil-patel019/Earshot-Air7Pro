"""Touch lock: sets every gesture on both earbuds to nothing, and puts them back afterwards."""

from collections.abc import Callable

import settings

FILE = "touch_lock.json"
NONE = 0x00


class TouchLock:
    """Gestures are kept as "side:gesture": action, the way the pages use them."""

    def __init__(
        self,
        set_gesture: Callable[[str, str, int], bool],
        folder: str = settings.FOLDER,
    ):
        self._set_gesture = set_gesture
        self._folder = folder
        saved = settings.load(FILE, folder).get("gestures")
        self.gestures: dict | None = saved if isinstance(saved, dict) and saved else None
        self._busy = False

    def _keep(self, gestures: dict | None):
        self.gestures = gestures
        settings.save(FILE, {"gestures": gestures}, self._folder)

    def _write(self, key: str, action: int) -> bool:
        return self._set_gesture(*key.split(":"), action)

    def lock(self, gestures: dict) -> bool:
        if self.gestures or not gestures:
            return bool(self.gestures)
        self._busy = True
        try:
            self._keep(dict(gestures))  # first, so they can't be lost halfway
            done = []
            for key, action in gestures.items():
                if action == NONE:
                    continue
                if not self._write(key, NONE):
                    if all([self._write(k, gestures[k]) for k in done]):
                        self._keep(None)
                    return False
                done.append(key)
            if not done:  # there was nothing to lock
                self._keep(None)
            return bool(done)
        finally:
            self._busy = False

    def unlock(self) -> bool:
        self._busy = True
        try:
            for key, action in dict(self.gestures or {}).items():
                if action != NONE and not self._write(key, action):
                    return False
            self._keep(None)
            return True
        finally:
            self._busy = False

    def on_gestures(self, gestures: dict) -> bool:
        """Notices when another device set a gesture meanwhile. True if that ended the lock."""
        if self._busy or not self.gestures or not any(gestures.values()):
            return False
        self._keep(None)
        return True
