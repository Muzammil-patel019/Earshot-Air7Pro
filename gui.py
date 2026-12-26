"""The app's windows: main window, tray flyout, walk-away countdown and connection card."""

import ctypes
import json
import os
import sys
import threading
import time
from collections.abc import Callable

import webview

import connect_card
import live_code
import settings
import windows
from battery import BatteryEstimator
from bridge import Bridge
from buds_protocol import ANCMode
from ui.eq_backend import EqualizerBackend
from version import VERSION

WEB_DIR = os.path.join(windows.APP_DIR, "ui", "web")
TITLE = "Earshot"
SIZE, MIN_SIZE = (1120, 660), (520, 480)
TRAY_SIZE = (320, 332)
LOCK_SIZE = (380, 300)
CARD_SIZE = (connect_card.WIDTH, connect_card.HEIGHT)

DEFAULT_NAME = "realme Buds Air 7"
NO_BATTERY = {
    "left": None,
    "right": None,
    "case": None,
    "charging_left": False,
    "charging_right": False,
    "charging_case": False,
}
TRAY_KEYS = ("connected", "ancMode", "battery", "deviceName")
CONTROL_KEYS = {
    "anc_cycle_mask": "ancCycleMask",
    "in_ear": "inEar",
    "volume_enhancer": "volumeEnhancer",
    "spatial_audio": "spatialAudio",
    "game_mode": "gameMode",
    "hi_res": "hiRes",
}


class BudsControlGUI:
    def __init__(
        self,
        transport,
        walk_lock,
        on_mode_select: Callable[[ANCMode], bool],
        on_restart: Callable[[], None],
        on_exit: Callable[[], None],
        start_page: str | None = None,
        start_minimized: bool = False,
    ):
        self.transport = transport
        self.on_mode_select = on_mode_select
        self.on_restart = on_restart
        self.on_exit = on_exit
        self.walk_lock = walk_lock
        walk_lock.on_show = self.show_lock_countdown
        walk_lock.on_hide = self.hide_lock_countdown

        self.exiting = False
        self._ready = False
        self._polling_theme = False
        self._restore_page = start_page
        self._hwnd = 0
        self._tray_shown_at = 0.0
        self._card_open = False
        self._windows_theme = windows.theme()
        choice = settings.load("theme_pref.json").get("override")
        self._theme_choice = choice if choice in ("dark", "light") else "auto"
        self._estimator = BatteryEstimator()

        self._equalizer = EqualizerBackend()
        eq = self._equalizer.load_settings()
        # What the pages show. The names match `state` in state.js.
        self.state = {
            "connected": False,
            "deviceName": settings.load("device_name.json").get("name") or DEFAULT_NAME,
            "ancMode": ANCMode.OFF.name,
            "battery": dict(NO_BATTERY),
            "gestures": {},  # empty until the buds have reported them
            "ancCycleMask": 0x0B,
            "inEar": True,
            "volumeEnhancer": False,
            "spatialAudio": False,
            "gameMode": False,
            "hiRes": False,
            "dualEnabled": True,
            "devices": [],
            "eqPreset": eq["preset"],
            "eqGains": eq["gains"],
            "eqCustomGains": eq["custom_gains"],
            "eqApoText": self._equalizer.apply_gains(eq["gains"]),
        }

        bridge = Bridge(self)
        self.window = self._create_window(
            bridge, TITLE, "index.html", SIZE, min_size=MIN_SIZE, hidden=start_minimized
        )
        self.window.events.loaded += self._on_loaded
        self.window.events.closing += self._on_closing

        popup = {"frameless": True, "on_top": True, "hidden": True}
        fixed = {**popup, "resizable": False, "easy_drag": False}
        self._tray_win = self._create_window(
            bridge, "Noise Control", "tray.html", TRAY_SIZE, **popup
        )
        self._lock_win = self._create_window(
            bridge, "Walk-away lock", "lock.html", LOCK_SIZE, **fixed
        )
        self._lock_win.events.closing += self._on_lock_closing
        self._card_win = self._create_window(
            bridge,
            "Buds connected",
            "card.html",
            CARD_SIZE,
            min_size=CARD_SIZE,
            focus=False,
            **fixed,
        )
        self._card_win.events.closing += self._on_card_closing

        self._card = connect_card.CardWindow()
        self.connect_card = connect_card.ConnectCard(
            show=self.show_connect_card,
            hide=self.hide_connect_card,
            allowed=lambda: (
                self._ready
                and connect_card.screen_is_free()
                and not connect_card.is_in_front(self._hwnd)  # the app already shows it
            ),
            just_restarted="--restarted" in sys.argv,
        )

    def _create_window(self, bridge: Bridge, title: str, page: str, size: tuple, **options):
        return webview.create_window(
            title,
            url=os.path.join(WEB_DIR, page),
            js_api=bridge,
            width=size[0],
            height=size[1],
            background_color=windows.BACKGROUND[self._mode()],
            **options,
        )

    def mainloop(self):
        webview.start(gui="edgechromium")

    def quit(self):
        self.exiting = True
        for win in (self._card_win, self._lock_win, self._tray_win, self.window):
            try:
                win.destroy()
            except Exception as exc:
                print(f"[GUI] Couldn't close a window: {exc}")

    # Pages

    def _run_js(self, win, script: str):
        if not self._ready:
            return
        try:
            win.evaluate_js(script)
        except Exception as exc:
            print(f"[GUI] A page didn't respond: {exc}")

    def _call_js(self, win, function: str, data: dict):
        self._run_js(win, f"window.{function}?.({json.dumps(data)});")

    def _update(self, **patch):
        """Changes the state and passes the changes on to the pages that show them."""
        self.state.update(patch)
        if patch.keys() & {"connected", "battery", "ancMode"}:
            patch["batteryEstimate"] = self._estimate()
        self._call_js(self.window, "__budsUpdate", patch)

        small = {key: patch[key] for key in TRAY_KEYS if key in patch}
        if small:
            self._call_js(self._tray_win, "__trayUpdate", small)
            if self._card_open and self.state["connected"]:
                self._call_js(self._card_win, "__cardUpdate", small)

    def _estimate(self) -> dict:
        state = self.state
        return self._estimator.update(
            state["connected"], state["battery"], ANCMode[state["ancMode"]]
        )

    def snapshot(self) -> dict:
        return {
            **self.state,
            "batteryEstimate": self._estimate(),
            "startup": windows.starts_with_windows(),
            "connectCard": self.connect_card.enabled,
            "walkLock": self.walk_lock.enabled,
            "walkLockDelay": self.walk_lock.delay,
            "liveAvailable": bool(getattr(sys, "frozen", False)),
            "liveFolder": live_code.saved_folder(),
            "liveFailed": live_code.fell_back,
            "version": VERSION,
        }

    def _on_loaded(self):
        self._ready = True
        self._hwnd = windows.handle(self.window)
        windows.set_icon(self._hwnd)
        self._apply_theme()
        self._call_js(self.window, "__budsUpdate", self.snapshot())
        if self._restore_page:
            self._run_js(self.window, f"BudsApp.navigateTo({json.dumps(self._restore_page)});")
            self._restore_page = None
        if not self._polling_theme:  # pages can load again after a live edit
            self._polling_theme = True
            threading.Thread(target=self._follow_windows_theme, daemon=True).start()

    def current_page(self) -> str:
        try:
            return self.window.evaluate_js("BudsApp.state.page") or "home"
        except Exception:
            return "home"

    def reload_pages(self):
        """Loads edited HTML, CSS and JS without restarting the app."""
        self._restore_page = self.current_page()
        for win in (self.window, self._tray_win, self._lock_win, self._card_win):
            self._run_js(win, "location.reload();")

    # Theme

    def _mode(self) -> str:
        if self._theme_choice == "auto":
            return self._windows_theme
        return self._theme_choice.capitalize()

    def theme_for_pages(self) -> dict:
        return {"mode": self._mode(), "override": self._theme_choice}

    def set_theme_choice(self, choice: str):
        if choice not in ("auto", "dark", "light"):
            return
        self._theme_choice = choice
        settings.save("theme_pref.json", {"override": choice})
        self._apply_theme()

    def _style_windows(self):
        windows.style_window(self._hwnd, self._mode())
        windows.style_window(windows.handle(self._tray_win), self._mode())
        for win in (self._lock_win, self._card_win):
            windows.style_window(windows.handle(win), self._mode(), rounded=True)

    def _apply_theme(self):
        self._style_windows()
        self._call_js(self.window, "__applyTheme", self.theme_for_pages())
        self._call_js(self._tray_win, "__trayUpdate", {"theme": self.theme_for_pages()})

    def _follow_windows_theme(self):
        while not self.exiting:
            time.sleep(2)
            theme = windows.theme()
            if theme != self._windows_theme:
                self._windows_theme = theme
                self._apply_theme()

    # Settings kept on this PC

    def set_device_name(self, name: str):
        name = name.strip() or DEFAULT_NAME
        settings.save("device_name.json", {"name": name})
        self._update(deviceName=name)

    def set_equalizer(self, preset: str, gains: list[float]) -> str:
        custom = gains if preset == "Custom" else self.state["eqCustomGains"]
        self._equalizer.save_settings(preset, gains, custom)
        status = self._equalizer.apply_gains(gains)
        self.state.update(eqPreset=preset, eqGains=gains, eqCustomGains=custom, eqApoText=status)
        return status

    # News from the earbuds

    def update_connection_state(self, connected: bool):
        was_connected = self.state["connected"]
        patch = {"connected": connected}
        if not connected:
            patch.update(battery=dict(NO_BATTERY), devices=[], gestures={})
        self._update(**patch)
        if connected and not was_connected:
            self.connect_card.on_connected()
        elif was_connected and not connected:
            self.connect_card.on_disconnected()

    def update_anc_mode(self, mode: ANCMode):
        self._update(ancMode=mode.name)

    def update_battery(self, battery: dict):
        self._update(battery=dict(battery))
        self.connect_card.on_battery(battery)

    def update_controls(self, controls: dict):
        patch = {CONTROL_KEYS[key]: controls[key] for key in CONTROL_KEYS if key in controls}
        if "gestures" in controls:
            patch["gestures"] = {
                f"{side}:{gesture}": action
                for (side, gesture), action in controls["gestures"].items()
            }
        self._update(**patch)

    def update_connections(self, dual_enabled: bool, devices: list[dict]):
        self._update(dualEnabled=dual_enabled, devices=devices)

    # Main window

    def is_visible(self) -> bool:
        return bool(self._hwnd and ctypes.windll.user32.IsWindowVisible(self._hwnd))

    def show_window(self):
        self.window.show()
        if self._hwnd:
            ctypes.windll.user32.ShowWindow(self._hwnd, 9)  # SW_RESTORE
            ctypes.windll.user32.SetForegroundWindow(self._hwnd)

    def _on_closing(self) -> bool:
        """Closing the window only hides it; the app stays in the tray."""
        if not self.exiting:
            self.window.hide()
        return self.exiting

    # Tray flyout

    def show_tray_menu(self, x: int, y: int):
        self._tray_shown_at = time.monotonic()
        screen_w, screen_h = (ctypes.windll.user32.GetSystemMetrics(i) for i in (0, 1))
        width, height = TRAY_SIZE
        now = {key: self.state[key] for key in TRAY_KEYS}
        self._call_js(self._tray_win, "__trayUpdate", {**now, "theme": self.theme_for_pages()})
        self._tray_win.move(
            max(8, min(x - width // 2, screen_w - width - 12)),
            max(8, min(y - height - 12, screen_h - height - 48)),
        )
        self._tray_win.show()
        ctypes.windll.user32.SetForegroundWindow(windows.handle(self._tray_win))
        self._run_js(self._tray_win, "window.focus();")

    def hide_tray_menu(self, from_blur: bool = False):
        # Windows can take the focus away for a moment while the flyout opens.
        if from_blur and time.monotonic() - self._tray_shown_at < 0.3:
            return
        self._tray_win.hide()

    # Connection card

    def show_connect_card(self, preview: bool = False):
        """Slides the card in. Returns at once; the movement runs on its own thread."""
        hwnd = windows.handle(self._card_win)
        if not hwnd:
            return
        example = preview and not self.state["connected"]
        content = {
            "theme": self.theme_for_pages(),
            "deviceName": self.state["deviceName"],
            "preview": preview,
            "battery": {"left": 82, "right": 78, "case": 64} if example else self.state["battery"],
        }
        self._card_open = True

        def fill():
            self._call_js(self._card_win, "__cardShow", content)

        def slide_in():
            self._style_windows()
            self._card.appear(
                hwnd, ready=lambda: threading.Thread(target=fill, daemon=True).start()
            )

        threading.Thread(target=slide_in, daemon=True).start()

    def hide_connect_card(self):
        if not self._card_open:
            return
        self._card_open = False

        def slide_out():
            if self._card.leave(windows.handle(self._card_win)):
                self._run_js(self._card_win, "window.__cardHide?.();")

        threading.Thread(target=slide_out, daemon=True).start()

    def _on_card_closing(self) -> bool:
        if not self.exiting:
            self.hide_connect_card()
        return self.exiting

    # Walk-away countdown

    def show_lock_countdown(self, seconds: int):
        start = {"seconds": seconds, "theme": self.theme_for_pages()}
        self._call_js(self._lock_win, "__lockStart", start)
        self._lock_win.show()
        self._style_windows()

    def hide_lock_countdown(self):
        self._lock_win.hide()
        self._run_js(self._lock_win, "window.__lockStop?.();")

    def _on_lock_closing(self) -> bool:
        if not self.exiting:
            self.walk_lock.cancel()
        return self.exiting
