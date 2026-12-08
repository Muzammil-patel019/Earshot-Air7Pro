"""
System Tray Application using pystray.
Maintains persistent taskbar tray presence with 1-click mode switching.
"""

import os
import sys
import ctypes
from ctypes import wintypes
import pystray
from pystray import MenuItem as item, Menu
from PIL import Image
from typing import Callable, Optional

from buds_protocol import ANCMode


class _CustomTrayIcon(pystray.Icon):
    """Custom pystray Icon that routes right-click to a themed tkinter flyout."""

    def __init__(self, *args, on_right_click: Optional[Callable[[int, int], None]] = None, **kwargs):
        self._on_right_click = on_right_click
        super().__init__(*args, **kwargs)

    def _on_notify(self, wparam, lparam):
        if lparam == 0x0202:  # WM_LBUTTONUP
            self()
        elif lparam == 0x0205 and self._on_right_click:  # WM_RBUTTONUP
            if getattr(self, "_hwnd", None):
                ctypes.windll.user32.SetForegroundWindow(self._hwnd)
            pt = wintypes.POINT()
            ctypes.windll.user32.GetCursorPos(ctypes.byref(pt))
            self._on_right_click(pt.x, pt.y)
        else:
            super()._on_notify(wparam, lparam)


class BudsTray:
    def __init__(self, 
                 on_mode_select: Callable[[ANCMode], None],
                 on_show_gui: Callable[[], None],
                 on_reconnect: Callable[[], None],
                 on_exit: Callable[[], None],
                 on_show_menu: Optional[Callable[[int, int], None]] = None):
        
        self.on_mode_select = on_mode_select
        self.on_show_gui = on_show_gui
        self.on_reconnect = on_reconnect
        self.on_exit = on_exit
        self.on_show_menu = on_show_menu

        self._current_mode = ANCMode.OFF
        self._is_connected = False
        self._device_name = "realme Buds Air7"

        self._base_dir = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
        self._icons = {
            "anc": Image.open(os.path.join(self._base_dir, "icon_anc.png")),
            ANCMode.TRANSPARENCY: Image.open(os.path.join(self._base_dir, "icon_transparency.png")),
            ANCMode.OFF: Image.open(os.path.join(self._base_dir, "icon_normal.png")),
            "disconnected": Image.open(os.path.join(self._base_dir, "icon_disconnected.png"))
        }

        self._icon: Optional[pystray.Icon] = None
        self._init_tray()

    def _get_current_image(self) -> Image.Image:
        if not self._is_connected:
            return self._icons["disconnected"]
        if self._current_mode.is_anc:
            return self._icons["anc"]
        return self._icons.get(self._current_mode, self._icons[ANCMode.OFF])

    def _build_menu(self) -> Menu:
        status_text = "Connected" if self._is_connected else "Disconnected (Searching...)"
        
        return Menu(
            item(f"{self._device_name}", None, enabled=False),
            item(f"Status: {status_text}", None, enabled=False),
            Menu.SEPARATOR,
            item(
                "ANC • Smart",
                lambda: self.on_mode_select(ANCMode.ANC_SMART),
                checked=lambda item: self._is_connected and self._current_mode == ANCMode.ANC_SMART,
                radio=True
            ),
            item(
                "ANC • Max",
                lambda: self.on_mode_select(ANCMode.ANC_MAX),
                checked=lambda item: self._is_connected and self._current_mode == ANCMode.ANC_MAX,
                radio=True
            ),
            item(
                "ANC • Moderate",
                lambda: self.on_mode_select(ANCMode.ANC_MODERATE),
                checked=lambda item: self._is_connected and self._current_mode == ANCMode.ANC_MODERATE,
                radio=True
            ),
            item(
                "ANC • Mild",
                lambda: self.on_mode_select(ANCMode.ANC_MILD),
                checked=lambda item: self._is_connected and self._current_mode == ANCMode.ANC_MILD,
                radio=True
            ),
            item(
                "Transparency Mode",
                lambda: self.on_mode_select(ANCMode.TRANSPARENCY),
                checked=lambda item: self._is_connected and self._current_mode == ANCMode.TRANSPARENCY,
                radio=True
            ),
            item(
                "Normal Mode (Off)",
                lambda: self.on_mode_select(ANCMode.OFF),
                checked=lambda item: self._is_connected and self._current_mode == ANCMode.OFF,
                radio=True
            ),
            Menu.SEPARATOR,
            item("Open Dashboard", self.on_show_gui, default=True),
            item("Reconnect Earbuds", self.on_reconnect),
            Menu.SEPARATOR,
            item("Exit", self.on_exit)
        )

    def _init_tray(self):
        self._icon = _CustomTrayIcon(
            name="RealmeBudsControl",
            icon=self._get_current_image(),
            title=f"{self._device_name} - Buds Controller",
            menu=Menu(item("Open Dashboard", self.on_show_gui, default=True)),
            on_right_click=self.on_show_menu,
        )

    def update_state(self, connected: bool, mode: ANCMode):
        self._is_connected = connected
        self._current_mode = mode
        if self._icon:
            self._icon.icon = self._get_current_image()
            mode_lbl = mode.label if connected else "Disconnected"
            self._icon.title = f"{self._device_name} ({mode_lbl})"

    def notify(self, title: str, message: str):
        if self._icon:
            try:
                self._icon.notify(title=title, message=message)
            except Exception:
                pass

    def run(self):
        if self._icon:
            self._icon.run_detached()

    def stop(self):
        if self._icon:
            self._icon.stop()
