"""The icon in the system tray."""

import ctypes
import os
from collections.abc import Callable
from ctypes import wintypes

import pystray
from PIL import Image

from buds_protocol import ANCMode
from windows import APP_DIR

WM_LBUTTONUP, WM_RBUTTONUP = 0x0202, 0x0205


class _TrayIcon(pystray.Icon):
    """Opens the app on a left click and our own flyout, instead of a menu, on a right click."""

    def __init__(self, *args, on_right_click: Callable[[int, int], None], **kwargs):
        self._on_right_click = on_right_click
        super().__init__(*args, **kwargs)

    def _on_notify(self, wparam, lparam):
        if lparam == WM_LBUTTONUP:
            self()
        elif lparam == WM_RBUTTONUP:
            ctypes.windll.user32.SetForegroundWindow(self._hwnd)
            point = wintypes.POINT()
            ctypes.windll.user32.GetCursorPos(ctypes.byref(point))
            self._on_right_click(point.x, point.y)
        else:
            super()._on_notify(wparam, lparam)


class BudsTray:
    def __init__(self, on_open: Callable[[], None], on_menu: Callable[[int, int], None]):
        self._images = {
            name: Image.open(os.path.join(APP_DIR, f"icon_{name}.png"))
            for name in ("anc", "transparency", "normal", "disconnected")
        }
        self._icon = _TrayIcon(
            name="RealmeBudsControl",
            icon=self._images["disconnected"],
            title="Earshot",
            menu=pystray.Menu(pystray.MenuItem("Open Earshot", on_open, default=True)),
            on_right_click=on_menu,
        )

    def update_state(self, connected: bool, mode: ANCMode):
        if not connected:
            name = "disconnected"
        elif mode.is_anc:
            name = "anc"
        else:
            name = "transparency" if mode == ANCMode.TRANSPARENCY else "normal"
        self._icon.icon = self._images[name]
        self._icon.title = f"Earshot ({mode.label if connected else 'Disconnected'})"

    def notify(self, title: str, message: str):
        try:
            self._icon.notify(title=title, message=message)
        except Exception as exc:
            print(f"[Tray] Couldn't show a notification: {exc}")

    def run(self):
        self._icon.run_detached()

    def stop(self):
        self._icon.stop()
