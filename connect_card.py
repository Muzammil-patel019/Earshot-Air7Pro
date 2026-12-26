"""The small card that slides in at the corner of the screen when the buds connect.

It never takes focus, stays away while something is full screen, and can be switched off.
"""

import ctypes
import threading
import time
from collections.abc import Callable
from ctypes import wintypes

import settings

FILE = "connect_card.json"

WIDTH = 372
HEIGHT = 320
MARGIN = 12
WAIT_FOR_BATTERY = 2.5  # the levels arrive just after the connection
RECONNECT_GRACE = 20.0  # a short dropout is not a new connection
SLIDE_SECONDS = 0.42


class ConnectCard:
    """Decides when the card shows. The window itself is moved by the functions below."""

    def __init__(
        self,
        show: Callable[[], None],
        hide: Callable[[], None],
        allowed: Callable[[], bool],
        settings_dir: str = settings.FOLDER,
        just_restarted: bool = False,
        clock: Callable[[], float] = time.monotonic,
        timer: Callable[[float, Callable], threading.Timer] = threading.Timer,
    ):
        self._settings_dir = settings_dir
        self._show = show
        self._hide = hide
        self._allowed = allowed
        self._clock = clock
        self._timer = timer
        self._lost_at: float | None = clock() if just_restarted else None
        self._waiting = 0  # bumping this cancels a card that is about to show
        self._pending = False
        self._guard = threading.Lock()
        self.enabled = settings.load(FILE, settings_dir).get("enabled") is not False

    def set_enabled(self, enabled: bool) -> bool:
        self.enabled = enabled
        if not enabled:
            self._cancel()
        return settings.save(FILE, {"enabled": enabled}, self._settings_dir)

    def _cancel(self):
        with self._guard:
            self._waiting += 1
            self._pending = False

    def on_connected(self):
        if not self.enabled:
            return
        if self._lost_at is not None and self._clock() - self._lost_at < RECONNECT_GRACE:
            return
        with self._guard:
            self._waiting += 1
            self._pending = True
            ticket = self._waiting
        late = self._timer(WAIT_FOR_BATTERY, lambda: self._show_now(ticket))
        late.daemon = True
        late.start()

    def on_battery(self, battery: dict):
        if self._pending and (battery.get("left") is not None or battery.get("right") is not None):
            self._show_now(self._waiting)

    def on_disconnected(self):
        self._lost_at = self._clock()
        self._cancel()
        self._hide()

    def _show_now(self, ticket: int):
        with self._guard:
            if not self._pending or ticket != self._waiting:
                return
            self._pending = False
        if self._allowed():
            self._show()


def screen_is_free() -> bool:
    """False while a game, video or presentation is full screen, or the PC is locked."""
    state = ctypes.c_int(0)
    if ctypes.windll.shell32.SHQueryUserNotificationState(ctypes.byref(state)) != 0:
        return True
    return state.value in (5, 6)  # accepts notifications, quiet time


def is_in_front(hwnd: int) -> bool:
    return bool(hwnd) and ctypes.windll.user32.GetForegroundWindow() == hwnd


def ease_out(t: float) -> float:
    return 1 - (1 - t) ** 4


def resting_place(
    work: tuple[int, int, int, int], size: tuple[int, int], scale: float
) -> tuple[int, int]:
    """Bottom right of the usable screen, clear of the taskbar."""
    gap = round(MARGIN * scale)
    return work[2] - size[0] - gap, work[3] - size[1] - gap


class CardWindow:
    """Moves a native window without ever making it active."""

    _NOSIZE, _NOACTIVATE, _ASYNC = 0x0001, 0x0010, 0x4000
    _SHOW_INACTIVE = 8
    _TOPMOST = -1

    def __init__(self):
        self._user32 = ctypes.WinDLL("user32")
        self._user32.SetWindowPos.argtypes = (
            [wintypes.HWND, wintypes.HWND] + [ctypes.c_int] * 4 + [wintypes.UINT]
        )
        self._user32.MonitorFromPoint.argtypes = [wintypes.POINT, wintypes.DWORD]
        self._user32.MonitorFromPoint.restype = wintypes.HMONITOR
        self._run = 0  # a new slide replaces the one before it

    def _place(self, hwnd: int, x: int, y: int, flags: int = 0):
        self._user32.SetWindowPos(
            hwnd, self._TOPMOST, x, y, 0, 0, self._NOSIZE | self._NOACTIVATE | flags
        )

    def _spots(self, hwnd: int):
        rect, work = wintypes.RECT(), wintypes.RECT()
        self._user32.GetWindowRect(hwnd, ctypes.byref(rect))
        self._user32.SystemParametersInfoW(0x0030, 0, ctypes.byref(work), 0)  # SPI_GETWORKAREA
        scale = self._user32.GetDpiForWindow(hwnd) / 96 or 1.0
        size = (rect.right - rect.left, rect.bottom - rect.top)
        x, y = resting_place((work.left, work.top, work.right, work.bottom), size, scale)
        # From the right edge, unless another screen continues there: then up from just below.
        beyond = self._user32.MonitorFromPoint(wintypes.POINT(work.right + 20, y + 10), 0)
        away = (x, y + round(28 * scale)) if beyond else (work.right + 4, y)
        return (x, y), away

    def _animated(self) -> bool:
        on = wintypes.BOOL(True)
        self._user32.SystemParametersInfoW(
            0x1042, 0, ctypes.byref(on), 0
        )  # SPI_GETCLIENTAREAANIMATION
        return bool(on.value)

    def _slide(self, hwnd: int, start, end, curve, seconds: float, run: int) -> bool:
        began = time.perf_counter()
        while run == self._run:
            t = min(1.0, (time.perf_counter() - began) / seconds)
            k = curve(t)
            self._place(
                hwnd,
                round(start[0] + (end[0] - start[0]) * k),
                round(start[1] + (end[1] - start[1]) * k),
                self._ASYNC,
            )
            if t >= 1:
                return True
            try:
                ctypes.windll.dwmapi.DwmFlush()  # one step per screen refresh
            except (AttributeError, OSError):
                time.sleep(1 / 90)
            if time.perf_counter() - began < t * seconds + 0.002:
                time.sleep(0.004)
        return False

    def appear(self, hwnd: int, ready: Callable[[], None]):
        self._run += 1
        run = self._run
        rest, away = self._spots(hwnd)
        style = self._user32.GetWindowLongW(hwnd, -20)
        # Never active, and no button on the taskbar.
        self._user32.SetWindowLongW(hwnd, -20, (style | 0x08000000 | 0x80) & ~0x40000)
        moving = self._animated()
        start = away if moving else rest
        self._place(hwnd, *start)
        # ShowWindow, not SetWindowPos: only this tells the page it is visible, so that it draws.
        self._user32.ShowWindow(hwnd, self._SHOW_INACTIVE)
        ready()
        if moving:
            self._slide(hwnd, start, rest, ease_out, SLIDE_SECONDS, run)

    def leave(self, hwnd: int) -> bool:
        """Slides the card away. False if it was asked to come back meanwhile."""
        if not self._user32.IsWindowVisible(hwnd):
            return True
        self._run += 1
        run = self._run
        rest, away = self._spots(hwnd)
        if self._animated() and not self._slide(hwnd, rest, away, lambda t: t**3, 0.24, run):
            return False
        self._user32.ShowWindow(hwnd, 0)
        return True
