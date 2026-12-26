"""Live editing: lets the installed app run its code straight from a project folder.

The packaged app keeps a built-in copy of all code. If a live folder is set, launcher.py
runs the files in that folder instead, and Watcher picks up edits while the app is open:
  - ui/web files  -> the pages reload in place
  - .py files     -> the app restarts itself, unless the edit has a syntax error

This file and launcher.py always run from the packaged copy, so editing them needs a rebuild.
"""

import json
import os
import subprocess
import sys
import threading
import time
from collections.abc import Callable

CODE_QUIET_SECONDS = 3.0  # wait for a burst of saves to finish before restarting
UI_QUIET_SECONDS = 0.6
NOT_APP_CODE = {"launcher.py", "live_code.py", "setup_wizard.py"}

fell_back = False  # live code failed to start, so this is the built-in copy
_baseline: dict | None = None

_settings_path = os.path.join(
    os.environ.get("LOCALAPPDATA", os.path.expanduser(r"~\AppData\Local")),
    "Realme Buds Air 7",
    "live_folder.json",
)


def is_app_folder(folder: str) -> bool:
    return all(
        os.path.isfile(os.path.join(folder, *p))
        for p in (("app.py",), ("gui.py",), ("ui", "web", "index.html"))
    )


def saved_folder() -> str | None:
    try:
        with open(_settings_path, encoding="utf-8") as f:
            folder = json.load(f).get("folder")
        return folder if isinstance(folder, str) and folder else None
    except (OSError, ValueError, AttributeError):
        return None


def save_folder(folder: str | None):
    os.makedirs(os.path.dirname(_settings_path), exist_ok=True)
    with open(_settings_path, "w", encoding="utf-8") as f:
        json.dump({"folder": folder}, f)


def use_folder(folder: str):
    """Makes imports and resources come from the live folder. Call before importing app."""
    global _baseline
    _baseline = snapshot(folder)
    sys.dont_write_bytecode = True
    sys.path.insert(0, folder)


def restart(args: list[str]):
    """Starts a fresh copy of the app. It waits for this one to close."""
    cmd = [sys.executable]
    if not getattr(sys, "frozen", False):
        cmd.append(os.path.join(os.path.dirname(os.path.abspath(__file__)), "app.py"))
    env = dict(os.environ, PYINSTALLER_RESET_ENVIRONMENT="1")
    subprocess.Popen(cmd + ["--restarted"] + args, env=env, close_fds=True)


def snapshot(folder: str) -> dict[str, tuple[int, int]]:
    files = {}

    def add(path):
        try:
            st = os.stat(path)
            files[os.path.relpath(path, folder).replace("\\", "/")] = (st.st_mtime_ns, st.st_size)
        except OSError:
            pass

    for sub in ("", "ui"):
        try:
            names = os.listdir(os.path.join(folder, sub))
        except OSError:
            continue
        for name in names:
            if name in NOT_APP_CODE and not sub:
                continue
            if name.endswith((".py", ".png", ".ico")):
                add(os.path.join(folder, sub, name))
    for root, _, names in os.walk(os.path.join(folder, "ui", "web")):
        for name in names:
            add(os.path.join(root, name))
    return files


def syntax_error(folder: str, files) -> str | None:
    for rel in files:
        if not rel.endswith(".py"):
            continue
        try:
            with open(os.path.join(folder, rel), "rb") as f:
                compile(f.read(), rel, "exec", dont_inherit=True)
        except (SyntaxError, ValueError) as exc:
            line = getattr(exc, "lineno", None)
            return f"{rel}{f', line {line}' if line else ''}: {getattr(exc, 'msg', None) or exc}"
        except OSError as exc:
            return f"{rel}: {exc.strerror}"
    return None


class Watcher:
    def __init__(
        self,
        folder: str,
        on_ui_change: Callable[[], None],
        on_code_change: Callable[[], None],
        on_error: Callable[[str], None],
        clock: Callable[[], float] = time.monotonic,
    ):
        self._folder = folder
        self._on_ui_change = on_ui_change
        self._on_code_change = on_code_change
        self._on_error = on_error
        self._clock = clock
        self._loaded = _baseline or snapshot(folder)  # what the app is running now
        self._last = self._loaded
        self._changed_at = clock()
        self._reported = None
        self._stopped = False

    def start(self):
        threading.Thread(target=self._loop, daemon=True).start()

    def stop(self):
        self._stopped = True

    def _loop(self):
        while not self._stopped:
            time.sleep(0.5)
            try:
                self.check()
            except Exception as exc:
                print(f"[Live] Watch error: {exc}")

    def check(self):
        now = snapshot(self._folder)
        if now != self._last:
            self._last = now
            self._changed_at = self._clock()
            return
        if now == self._loaded or not is_app_folder(self._folder):
            return
        changed = {f for f in now.keys() | self._loaded.keys() if now.get(f) != self._loaded.get(f)}
        code = {f for f in changed if not f.startswith("ui/web/")}
        quiet = self._clock() - self._changed_at
        if quiet < (CODE_QUIET_SECONDS if code else UI_QUIET_SECONDS):
            return
        if not code:
            self._loaded = now
            self._on_ui_change()
            return
        error = syntax_error(self._folder, sorted(f for f in now if f.endswith(".py")))
        if error:
            if now != self._reported:
                self._reported = now
                self._on_error(error)
            return
        self._stopped = True
        self._on_code_change()
