"""
Responsive Breakpoint Manager, Monitor Validation, and Window State Persistence.
"""

import os
import json
import ctypes
from ctypes import wintypes
from typing import Callable, Dict, List, Optional, Tuple


DEFAULT_WIDTH = 960
DEFAULT_HEIGHT = 620
MIN_WIDTH = 520
MIN_HEIGHT = 480

BP_WIDE = 900
BP_MEDIUM = 640


def get_breakpoint(logical_width: int) -> str:
    if logical_width >= BP_WIDE:
        return "wide"
    if logical_width >= BP_MEDIUM:
        return "medium"
    return "narrow"


def truncate_text(text: str, max_chars: int) -> str:
    if max_chars < 4:
        return text[:max_chars]
    if len(text) <= max_chars:
        return text
    return text[: max_chars - 1].rstrip() + "…"


def get_monitor_work_rects() -> List[Tuple[int, int, int, int]]:
    """Returns list of (left, top, right, bottom) work areas for all connected monitors."""
    rects: List[Tuple[int, int, int, int]] = []

    class MONITORINFO(ctypes.Structure):
        _fields_ = [
            ("cbSize", wintypes.DWORD),
            ("rcMonitor", wintypes.RECT),
            ("rcWork", wintypes.RECT),
            ("dwFlags", wintypes.DWORD),
        ]

    MonitorEnumProc = ctypes.WINFUNCTYPE(
        wintypes.BOOL,
        wintypes.HMONITOR,
        wintypes.HDC,
        ctypes.POINTER(wintypes.RECT),
        wintypes.LPARAM,
    )

    def _cb(hMonitor, hdcMonitor, lprcMonitor, dwData):
        mi = MONITORINFO()
        mi.cbSize = ctypes.sizeof(MONITORINFO)
        if ctypes.windll.user32.GetMonitorInfoW(hMonitor, ctypes.byref(mi)):
            r = mi.rcWork
            rects.append((r.left, r.top, r.right, r.bottom))
        return True

    try:
        ctypes.windll.user32.EnumDisplayMonitors(0, 0, MonitorEnumProc(_cb), 0)
    except Exception:
        pass
    return rects


def is_rect_visible_on_any_monitor(x: int, y: int, w: int, h: int) -> bool:
    """Checks that at least a 120x80 region of the window title/body is visible on some monitor."""
    rects = get_monitor_work_rects()
    if not rects:
        return True
    for left, top, right, bottom in rects:
        inter_w = min(x + w, right) - max(x, left)
        inter_h = min(y + h, bottom) - max(y, top)
        if inter_w >= 120 and inter_h >= 80 and y >= top - 20:
            return True
    return False


class WindowStateStore:
    def __init__(self, app_folder: str = "Realme Buds Air 7"):
        base = os.environ.get("LOCALAPPDATA", os.path.expanduser(r"~\AppData\Local"))
        self.dir_path = os.path.join(base, app_folder)
        self.file_path = os.path.join(self.dir_path, "window_state.json")

    def load(self) -> Optional[Dict]:
        try:
            if not os.path.exists(self.file_path):
                return None
            with open(self.file_path, "r", encoding="utf-8") as f:
                data = json.load(f)
            w = max(MIN_WIDTH, int(data.get("width", DEFAULT_WIDTH)))
            h = max(MIN_HEIGHT, int(data.get("height", DEFAULT_HEIGHT)))
            x = int(data.get("x", 0))
            y = int(data.get("y", 0))
            maximized = bool(data.get("maximized", False))
            if not is_rect_visible_on_any_monitor(x, y, w, h):
                return {"width": w, "height": h, "x": None, "y": None, "maximized": maximized}
            return {"width": w, "height": h, "x": x, "y": y, "maximized": maximized}
        except Exception:
            return None

    def save(self, width: int, height: int, x: int, y: int, maximized: bool):
        try:
            os.makedirs(self.dir_path, exist_ok=True)
            data = {
                "width": max(MIN_WIDTH, int(width)),
                "height": max(MIN_HEIGHT, int(height)),
                "x": int(x),
                "y": int(y),
                "maximized": bool(maximized),
            }
            with open(self.file_path, "w", encoding="utf-8") as f:
                json.dump(data, f, indent=2)
        except Exception as e:
            print(f"[Layout] Failed to save window state: {e}")


class LayoutManager:
    """Tracks current breakpoint ('wide' | 'medium' | 'narrow') and notifies listeners."""

    def __init__(self):
        self.mode: str = "wide"
        self.window_width: int = DEFAULT_WIDTH
        self.content_width: int = DEFAULT_WIDTH - 240
        self._listeners: List[Callable[[str, int], None]] = []

    def subscribe(self, fn: Callable[[str, int], None]):
        if fn not in self._listeners:
            self._listeners.append(fn)

    def update(self, logical_win_width: int, logical_content_width: int, force: bool = False):
        new_mode = get_breakpoint(logical_win_width)
        mode_changed = (new_mode != self.mode)
        width_changed = abs(logical_content_width - self.content_width) >= 6

        self.window_width = logical_win_width
        self.mode = new_mode
        self.content_width = max(240, logical_content_width)

        if force or mode_changed or width_changed:
            for fn in self._listeners:
                fn(self.mode, self.content_width)
