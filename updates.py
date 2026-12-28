"""Finds a newer release on GitHub, downloads its installer and starts it."""

import hashlib
import json
import os
import re
import subprocess
import tempfile
import threading
import time
import urllib.request
from collections.abc import Callable

import settings
from version import VERSION

LATEST = "https://api.github.com/repos/samiifound/Earshot/releases/latest"
FILE = "updates.json"
CHECK_EVERY = 6 * 3600
FIRST_CHECK = 15  # seconds after the start, when everything else is done
TIMEOUT = 15
PIECE = 1 << 17


def numbers(version: str) -> tuple[int, ...]:
    """The version in a tag like v2.10.0, ready to compare."""
    found = re.search(r"\d+(\.\d+)*", version)
    parts = [int(part) for part in found.group().split(".")] if found else []
    return tuple([*parts, 0, 0, 0][:3])


def newer(release: dict, version: str = VERSION) -> dict | None:
    """What to install from a release, or None if there is nothing newer in it."""
    tag = str(release.get("tag_name", ""))
    if numbers(tag) <= numbers(version):
        return None
    for asset in release.get("assets") or []:
        name = str(asset.get("name", "")).lower()
        url = str(asset.get("browser_download_url", ""))
        if name.endswith(".exe") and "setup" in name and url.startswith("https://github.com/"):
            return {
                "version": ".".join(map(str, numbers(tag))),
                "url": url,
                "size": int(asset.get("size") or 0),
                "digest": str(asset.get("digest") or ""),
            }
    return None


def _open(url: str):
    request = urllib.request.Request(url, headers={"User-Agent": "Earshot"})
    return urllib.request.urlopen(request, timeout=TIMEOUT)


class Updates:
    def __init__(
        self,
        on_change: Callable[[], None],
        on_ready: Callable[[], None],
        folder: str = settings.FOLDER,
        open_url: Callable = _open,
        run: Callable[[list[str]], object] = subprocess.Popen,
    ):
        """on_ready() is called when the installer has started, to close the app."""
        self.notify: Callable[[str, str], None] = lambda title, text: None
        self._on_change = on_change
        self._on_ready = on_ready
        self._folder = folder
        self._open = open_url
        self._run = run
        self._found: dict | None = None
        self._progress: int | None = None  # percent, while it downloads
        self._failed = False
        self._busy = threading.Lock()

    def state(self) -> dict:
        found = self._found or {}
        return {
            "version": found.get("version"),
            "size": found.get("size"),
            "progress": self._progress,
            "failed": self._failed,
        }

    def start(self):
        threading.Thread(target=self._keep_looking, daemon=True).start()

    def _keep_looking(self):
        time.sleep(FIRST_CHECK)
        while True:
            self.check()
            if self._found:
                self._tell()
            time.sleep(CHECK_EVERY)

    def _tell(self):
        """Says it once for each version. After that it only shows in the app."""
        version = self._found["version"]
        if settings.load(FILE, self._folder).get("told") == version:
            return
        settings.save(FILE, {"told": version}, self._folder)
        self.notify(f"Earshot {version} is ready", "Open Earshot to update.")

    def check(self) -> bool:
        """Asks GitHub. False if there was no answer."""
        try:
            with self._open(LATEST) as answer:
                self._found = newer(json.load(answer))
        except urllib.request.HTTPError as exc:
            if exc.code != 404:  # 404 means that nothing has been released yet
                print(f"[Updates] {exc}")
                return False
            self._found = None
        except (OSError, ValueError) as exc:
            print(f"[Updates] {exc}")
            return False
        self._on_change()
        return True

    def install(self):
        """Downloads the installer and opens it. Returns at once."""
        if self._found and self._busy.acquire(blocking=False):
            threading.Thread(target=self._install, args=(self._found,), daemon=True).start()

    def _install(self, found: dict):
        self._failed = False
        try:
            path = self._download(found)
            self._run([path])
            self._on_ready()
        except (OSError, ValueError) as exc:
            print(f"[Updates] {exc}")
            self._failed = True
        finally:
            self._progress = None
            self._busy.release()
            self._on_change()

    def _download(self, found: dict) -> str:
        path = os.path.join(tempfile.mkdtemp(prefix="Earshot "), "Earshot Setup.exe")
        self._show(0)
        done, check = 0, hashlib.sha256()
        with self._open(found["url"]) as source, open(path, "wb") as target:
            while piece := source.read(PIECE):
                target.write(piece)
                check.update(piece)
                done += len(piece)
                if found["size"]:
                    self._show(min(99, done * 100 // found["size"]))
        if found["size"] and done != found["size"]:
            raise ValueError("The download is incomplete")
        if found["digest"].startswith("sha256:") and found["digest"][7:] != check.hexdigest():
            raise ValueError("The download is damaged")
        return path

    def _show(self, percent: int):
        if percent != self._progress:
            self._progress = percent
            self._on_change()
