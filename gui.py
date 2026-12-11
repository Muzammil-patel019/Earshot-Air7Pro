"""
Windows 11 Flat, Minimal UI powered by pywebview (Edge WebView2) + plain HTML/CSS/JS.
Preserves the exact public API expected by app.py while keeping Bluetooth/RFCOMM,
protocol, tray, and installer logic completely separate.
"""

import ctypes
from ctypes import wintypes
import json
import os
import sys
import threading
import time
import winreg
from typing import Callable, Dict, Optional

import webview

from buds_protocol import ANCMode
from ui.eq_backend import EqualizerBackend
from ui.layout import DEFAULT_WIDTH, DEFAULT_HEIGHT, MIN_WIDTH, MIN_HEIGHT
from ui.theme import get_windows_theme


def _resource_web_dir() -> str:
    base = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(base, "ui", "web")


def _hex_to_rgb_str(hex_color: str) -> str:
    h = hex_color.lstrip("#")
    if len(h) != 6:
        return "140, 196, 164"
    return f"{int(h[0:2], 16)}, {int(h[2:4], 16)}, {int(h[4:6], 16)}"


def _get_startup_enabled() -> bool:
    try:
        with winreg.OpenKey(
            winreg.HKEY_CURRENT_USER,
            r"Software\Microsoft\Windows\CurrentVersion\Run",
        ) as k:
            val, _ = winreg.QueryValueEx(k, "RealmeBudsControl")
            if isinstance(val, str) and "--minimized" not in val:
                _set_startup_enabled(True)
            return True
    except Exception:
        return False


def _set_startup_enabled(enabled: bool):
    try:
        with winreg.OpenKey(
            winreg.HKEY_CURRENT_USER,
            r"Software\Microsoft\Windows\CurrentVersion\Run",
            0,
            winreg.KEY_SET_VALUE,
        ) as k:
            if enabled:
                if getattr(sys, "frozen", False):
                    cmd = f'"{sys.executable}" --minimized'
                else:
                    app_py = os.path.join(os.path.dirname(os.path.abspath(__file__)), "app.py")
                    cmd = f'"{sys.executable}" "{app_py}" --minimized'
                winreg.SetValueEx(k, "RealmeBudsControl", 0, winreg.REG_SZ, cmd)
            else:
                try:
                    winreg.DeleteValue(k, "RealmeBudsControl")
                except FileNotFoundError:
                    pass
    except Exception as e:
        print(f"[Settings] Failed to update startup key: {e}")


def _apply_dwm_to_hwnd(hwnd: int, is_dark: bool) -> bool:
    """Applies Windows 11 solid dark/light titlebar matching --bg (#0B0C10 / #ECECEC)."""
    if not hwnd:
        return False
    try:
        dwmapi = ctypes.windll.dwmapi
        dark_val = ctypes.c_int(1 if is_dark else 0)
        dwmapi.DwmSetWindowAttribute(hwnd, 20, ctypes.byref(dark_val), ctypes.sizeof(dark_val))
        # Caption color matching --bg (#0B0C10 dark / #ECECEC light in 0x00BBGGRR)
        cap_color = ctypes.c_int(0x00100C0B if is_dark else 0x00ECECEC)
        dwmapi.DwmSetWindowAttribute(hwnd, 35, ctypes.byref(cap_color), ctypes.sizeof(cap_color))
        # Ensure solid backdrop (1 = DWMSBT_NONE)
        bd = ctypes.c_int(1)
        dwmapi.DwmSetWindowAttribute(hwnd, 38, ctypes.byref(bd), ctypes.sizeof(bd))
    except Exception:
        pass
    return False


class _JsApi:
    """Thread-safe bridge exposed to window.pywebview.api."""

    def __init__(self, owner: "BudsControlGUI"):
        self._owner = owner

    def get_initial_state(self) -> dict:
        return {
            "theme": self._owner._build_js_theme(),
            "state": self._owner._snapshot_state(),
        }

    def set_anc_mode(self, mode_name: str):
        def _work():
            try:
                mode = ANCMode[mode_name]
                self._owner.on_mode_select(mode)
            except Exception as e:
                print(f"[Bridge] set_anc_mode error: {e}")

        threading.Thread(target=_work, daemon=True).start()

    def set_gesture(self, side: str, key: str, code: int) -> bool:
        try:
            ok = bool(self._owner.on_set_gesture(side, key, int(code)))
            if ok:
                self._owner._gestures[f"{side}:{key}"] = int(code)
            return ok
        except Exception as e:
            print(f"[Bridge] set_gesture error: {e}")
            return False

    def set_anc_cycle(self, mask: int):
        threading.Thread(
            target=lambda: self._owner.on_set_anc_cycle(int(mask)),
            daemon=True,
        ).start()

    def set_in_ear(self, enabled: bool):
        threading.Thread(
            target=lambda: self._owner.on_set_in_ear(bool(enabled)),
            daemon=True,
        ).start()

    def set_dual_connection(self, enabled: bool):
        threading.Thread(
            target=lambda: self._owner.on_set_dual_connection(bool(enabled)),
            daemon=True,
        ).start()

    def set_volume_enhancer(self, enabled: bool):
        threading.Thread(
            target=lambda: self._owner.on_set_volume_enhancer(bool(enabled)),
            daemon=True,
        ).start()

    def set_spatial_audio(self, enabled: bool):
        threading.Thread(
            target=lambda: self._owner.on_set_spatial_audio(bool(enabled)),
            daemon=True,
        ).start()

    def set_game_mode(self, enabled: bool):
        threading.Thread(
            target=lambda: self._owner.on_set_game_mode(bool(enabled)),
            daemon=True,
        ).start()

    def set_hi_res(self, enabled: bool):
        threading.Thread(
            target=lambda: self._owner.on_set_hi_res(bool(enabled)),
            daemon=True,
        ).start()

    def set_theme_override(self, mode: str):
        self._owner.set_theme_override(mode)

    def refresh_connections(self):
        threading.Thread(target=self._owner.on_refresh_connections, daemon=True).start()

    def device_action(self, mac_hex: str, action: int):
        def _work():
            try:
                mac_raw = bytes.fromhex(mac_hex)
                self._owner.on_device_action(mac_raw, int(action))
            except Exception as e:
                print(f"[Bridge] device_action error: {e}")

        threading.Thread(target=_work, daemon=True).start()

    def set_eq(self, preset: str, gains: list) -> dict:
        self._owner._eq_preset = preset
        self._owner._eq_gains = [float(g) for g in gains]
        self._owner._eq_backend.save_settings(preset, self._owner._eq_gains)
        ok, msg = self._owner._eq_backend.apply_gains(self._owner._eq_gains)
        self._owner._eq_apo_text = msg
        return {"ok": ok, "status": msg}

    def set_startup(self, enabled: bool):
        threading.Thread(target=lambda: _set_startup_enabled(bool(enabled)), daemon=True).start()

    def set_device_name(self, name: str):
        clean = name.strip() or "realme Buds Air 7"
        self._owner._save_device_name(clean)

    def reconnect(self):
        threading.Thread(target=self._owner.on_reconnect, daemon=True).start()

    def hide_to_tray(self):
        self._owner.hide_window()

    def exit_app(self):
        self._owner._exiting = True
        threading.Thread(target=self._owner.on_exit_app, daemon=True).start()

    def tray_select_mode(self, mode_name: str):
        self._owner.hide_tray_menu()
        self.set_anc_mode(mode_name)

    def tray_hide(self, from_blur: bool = False):
        self._owner.hide_tray_menu(from_blur=bool(from_blur))

    def open_app(self):
        self._owner.hide_tray_menu()
        self._owner.show_window()


class BudsControlGUI:
    def __init__(
        self,
        on_mode_select: Callable[[ANCMode], None],
        on_reconnect: Callable[[], None],
        on_exit_app: Callable[[], None],
        on_set_gesture: Optional[Callable[[str, str, int], None]] = None,
        on_set_anc_cycle: Optional[Callable[[int], None]] = None,
        on_set_in_ear: Optional[Callable[[bool], None]] = None,
        on_set_dual_connection: Optional[Callable[[bool], None]] = None,
        on_refresh_connections: Optional[Callable[[], None]] = None,
        on_device_action: Optional[Callable[[bytes, int], None]] = None,
        on_set_volume_enhancer: Optional[Callable[[bool], None]] = None,
        on_set_spatial_audio: Optional[Callable[[bool], None]] = None,
        on_set_game_mode: Optional[Callable[[bool], None]] = None,
        on_set_hi_res: Optional[Callable[[bool], None]] = None,
        start_minimized: bool = False,
    ):
        self.on_mode_select = on_mode_select
        self.on_reconnect = on_reconnect
        self.on_exit_app = on_exit_app
        self.on_set_gesture = on_set_gesture or (lambda s, g, a: None)
        self.on_set_anc_cycle = on_set_anc_cycle or (lambda m: None)
        self.on_set_in_ear = on_set_in_ear or (lambda e: None)
        self.on_set_dual_connection = on_set_dual_connection or (lambda e: None)
        self.on_refresh_connections = on_refresh_connections or (lambda: None)
        self.on_device_action = on_device_action or (lambda m, a: None)
        self.on_set_volume_enhancer = on_set_volume_enhancer or (lambda e: None)
        self.on_set_spatial_audio = on_set_spatial_audio or (lambda e: None)
        self.on_set_game_mode = on_set_game_mode or (lambda e: None)
        self.on_set_hi_res = on_set_hi_res or (lambda e: None)

        self._device_name = self._load_device_name()
        self._window_title = self._device_name
        self._hwnd: int = 0
        self._connected = False
        self._conn_desc = "Searching..."
        self._current_mode = ANCMode.OFF
        self._battery = {
            "left": None,
            "right": None,
            "case": None,
            "charging_left": False,
            "charging_right": False,
            "charging_case": False,
        }
        self._gestures: Dict[str, int] = {
            "left:double": 0x00,
            "left:triple": 0x00,
            "left:hold": 0x08,
            "right:double": 0x00,
            "right:triple": 0x00,
            "right:hold": 0x08,
        }
        self._anc_cycle_mask = 0x07
        self._in_ear = True
        self._volume_enhancer = False
        self._spatial_audio = False
        self._game_mode = False
        self._hi_res = False
        self._dual_enabled = True
        self._devices = []

        self._eq_backend = EqualizerBackend()
        eq_saved = self._eq_backend.load_settings()
        self._eq_preset = eq_saved["preset"]
        self._eq_gains = eq_saved["gains"]
        _, eq_msg = self._eq_backend.apply_gains(self._eq_gains)
        self._eq_apo_text = eq_msg

        self._theme = get_windows_theme()
        self._theme_override = self._load_theme_override()
        self._has_mica = False
        self._exiting = False
        self._ready = False
        self._theme_running = True
        self._tray_shown_at = 0.0

        web_dir = _resource_web_dir()
        index_url = os.path.join(web_dir, "index.html")
        tray_url = os.path.join(web_dir, "tray.html")
        self._api = _JsApi(self)

        self._window = webview.create_window(
            self._window_title,
            url=index_url,
            js_api=self._api,
            width=DEFAULT_WIDTH,
            height=DEFAULT_HEIGHT,
            min_size=(MIN_WIDTH, MIN_HEIGHT),
            hidden=bool(start_minimized),
            background_color=self._theme["bg"],
            text_select=False,
        )
        self._window.events.closing += self._on_closing
        self._window.events.loaded += self._on_loaded

        self._tray_win = webview.create_window(
            "Noise Control",
            url=tray_url,
            js_api=self._api,
            width=320,
            height=332,
            frameless=True,
            on_top=True,
            hidden=True,
            background_color=self._theme["bg"],
            text_select=False,
        )

    def _apply_dwm_all(self):
        eff_mode = (
            self._theme["mode"]
            if self._theme_override == "auto"
            else ("Light" if self._theme_override == "light" else "Dark")
        )
        is_dark = eff_mode == "Dark"
        try:
            if self._window and self._window.native is not None:
                self._hwnd = int(self._window.native.Handle.ToInt64())
            hwnd = self._hwnd or ctypes.windll.user32.FindWindowW(None, self._window_title)
            self._has_mica = _apply_dwm_to_hwnd(hwnd, is_dark)
        except Exception:
            self._has_mica = False
        try:
            if self._tray_win and self._tray_win.native is not None:
                tray_hwnd = int(self._tray_win.native.Handle.ToInt64())
                _apply_dwm_to_hwnd(tray_hwnd, is_dark)
        except Exception:
            pass

    def _on_loaded(self):
        self._ready = True
        self._apply_dwm_all()
        self._push_theme()
        self._push_update(self._snapshot_state())
        threading.Thread(target=self._theme_poll_worker, daemon=True).start()

    def _on_closing(self):
        if self._exiting:
            return True
        try:
            self._window.hide()
        except Exception:
            pass
        return False

    def _load_device_name(self) -> str:
        try:
            p = os.path.join(
                os.environ.get("LOCALAPPDATA", os.path.expanduser(r"~\AppData\Local")),
                "Realme Buds Air 7",
                "device_name.json",
            )
            if os.path.exists(p):
                with open(p, "r", encoding="utf-8") as f:
                    v = str(json.load(f).get("name", "")).strip()
                    if v:
                        return v
        except Exception:
            pass
        return "realme Buds Air 7"

    def _save_device_name(self, name: str):
        self._device_name = name
        self._window_title = name
        try:
            d = os.path.join(
                os.environ.get("LOCALAPPDATA", os.path.expanduser(r"~\AppData\Local")),
                "Realme Buds Air 7",
            )
            os.makedirs(d, exist_ok=True)
            with open(os.path.join(d, "device_name.json"), "w", encoding="utf-8") as f:
                json.dump({"name": name}, f)
        except Exception:
            pass
        try:
            self._window.set_title(name)
        except Exception:
            pass
        self._push_update({"deviceName": name})

    def _load_theme_override(self) -> str:
        try:
            p = os.path.join(
                os.environ.get("LOCALAPPDATA", os.path.expanduser(r"~\AppData\Local")),
                "Realme Buds Air 7",
                "theme_pref.json",
            )
            if os.path.exists(p):
                with open(p, "r", encoding="utf-8") as f:
                    v = json.load(f).get("override", "auto")
                    if v in ("auto", "dark", "light"):
                        return v
        except Exception:
            pass
        return "auto"

    def set_theme_override(self, mode: str):
        if mode not in ("auto", "dark", "light"):
            return
        self._theme_override = mode
        try:
            d = os.path.join(
                os.environ.get("LOCALAPPDATA", os.path.expanduser(r"~\AppData\Local")),
                "Realme Buds Air 7",
            )
            os.makedirs(d, exist_ok=True)
            with open(os.path.join(d, "theme_pref.json"), "w", encoding="utf-8") as f:
                json.dump({"override": mode}, f)
        except Exception:
            pass
        self._apply_dwm_all()
        self._push_theme()

    def _build_js_theme(self) -> dict:
        t = self._theme
        eff_mode = (
            t["mode"]
            if self._theme_override == "auto"
            else ("Light" if self._theme_override == "light" else "Dark")
        )
        return {
            "mode": eff_mode,
            "override": self._theme_override,
            "accentHex": t["accent"],
            "accentRgb": _hex_to_rgb_str(t["accent"]),
            "hasMica": False,
        }

    def _snapshot_state(self) -> dict:
        return {
            "connected": self._connected,
            "connDesc": self._conn_desc,
            "deviceName": self._device_name,
            "ancMode": self._current_mode.name,
            "battery": dict(self._battery),
            "gestures": dict(self._gestures),
            "ancCycleMask": self._anc_cycle_mask,
            "inEar": self._in_ear,
            "volumeEnhancer": self._volume_enhancer,
            "spatialAudio": self._spatial_audio,
            "gameMode": self._game_mode,
            "hiRes": self._hi_res,
            "dualEnabled": self._dual_enabled,
            "devices": list(self._devices),
            "eqPreset": self._eq_preset,
            "eqGains": list(self._eq_gains),
            "eqApoText": self._eq_apo_text,
            "startup": _get_startup_enabled(),
        }

    def _eval_js(self, win, script: str):
        if not self._ready or win is None:
            return
        try:
            win.evaluate_js(script)
        except Exception:
            pass

    def _push_update(self, patch: dict):
        payload = json.dumps(patch)
        self._eval_js(self._window, f"window.__budsUpdate && window.__budsUpdate({payload});")
        if "connected" in patch or "ancMode" in patch or "battery" in patch or "deviceName" in patch:
            tray_patch = {}
            if "connected" in patch:
                tray_patch["connected"] = patch["connected"]
            if "ancMode" in patch:
                tray_patch["ancMode"] = patch["ancMode"]
            if "battery" in patch:
                tray_patch["battery"] = patch["battery"]
            if "deviceName" in patch:
                tray_patch["deviceName"] = patch["deviceName"]
            self._eval_js(self._tray_win, f"window.__trayUpdate && window.__trayUpdate({json.dumps(tray_patch)});")

    def _push_theme(self):
        theme_js = self._build_js_theme()
        self._eval_js(self._window, f"window.__applyTheme && window.__applyTheme({json.dumps(theme_js)});")
        self._eval_js(self._tray_win, f"window.__trayUpdate && window.__trayUpdate({json.dumps({'theme': theme_js})});")

    def _theme_poll_worker(self):
        while self._theme_running and not self._exiting:
            time.sleep(2.0)
            try:
                new_theme = get_windows_theme()
                if (
                    new_theme["mode"] != self._theme["mode"]
                    or new_theme["accent"] != self._theme["accent"]
                ):
                    self._theme = new_theme
                    self._apply_dwm_all()
                    self._push_theme()
            except Exception:
                pass

    # ── Public API expected by app.py ────────────────────────────────────────
    def after(self, ms: int, func: Callable):
        if ms <= 0:
            threading.Thread(target=func, daemon=True).start()
        else:
            threading.Timer(ms / 1000.0, func).start()

    def update_connection_state(self, connected: bool, desc: str):
        self._connected = connected
        self._conn_desc = desc
        if not connected:
            self._battery = {
                "left": None,
                "right": None,
                "case": None,
                "charging_left": False,
                "charging_right": False,
                "charging_case": False,
            }
            self._devices = []
        self._push_update({
            "connected": self._connected,
            "connDesc": self._conn_desc,
            "battery": dict(self._battery),
            "devices": list(self._devices),
        })

    def update_anc_mode(self, mode: ANCMode):
        self._current_mode = mode
        self._push_update({"ancMode": mode.name})

    def update_battery(self, batt: dict):
        self._battery = dict(batt)
        self._push_update({"battery": dict(self._battery)})

    def update_controls(self, state: dict):
        patch = {}
        if "gestures" in state:
            for (side, g_key), code in state["gestures"].items():
                self._gestures[f"{side}:{g_key}"] = code
            patch["gestures"] = dict(self._gestures)
        if "anc_cycle_mask" in state:
            self._anc_cycle_mask = state["anc_cycle_mask"]
            patch["ancCycleMask"] = self._anc_cycle_mask
        if "in_ear" in state:
            self._in_ear = bool(state["in_ear"])
            patch["inEar"] = self._in_ear
        if "volume_enhancer" in state:
            self._volume_enhancer = bool(state["volume_enhancer"])
            patch["volumeEnhancer"] = self._volume_enhancer
        if "spatial_audio" in state:
            self._spatial_audio = bool(state["spatial_audio"])
            patch["spatialAudio"] = self._spatial_audio
        if "game_mode" in state:
            self._game_mode = bool(state["game_mode"])
            patch["gameMode"] = self._game_mode
        if "hi_res" in state:
            self._hi_res = bool(state["hi_res"])
            patch["hiRes"] = self._hi_res
        if patch:
            self._push_update(patch)

    def update_connections(self, state: dict):
        patch = {}
        if "dual_enabled" in state:
            self._dual_enabled = bool(state["dual_enabled"])
            patch["dualEnabled"] = self._dual_enabled
        if "devices" in state:
            self._devices = [
                {
                    "name": d.get("name", "Unknown Device"),
                    "mac": d.get("mac", ""),
                    "mac_hex": d.get("mac_raw", b"").hex(),
                    "connected": bool(d.get("connected", False)),
                    "is_this_device": bool(d.get("is_this_device", False)),
                    "is_playing": bool(d.get("is_playing", False)),
                }
                for d in state["devices"]
            ]
            patch["devices"] = list(self._devices)
        if patch:
            self._push_update(patch)

    def show_window(self):
        try:
            self._window.show()
            hwnd = self._hwnd or ctypes.windll.user32.FindWindowW(None, self._window_title)
            if hwnd:
                ctypes.windll.user32.ShowWindow(hwnd, 9)  # SW_RESTORE
                ctypes.windll.user32.SetForegroundWindow(hwnd)
        except Exception:
            pass

    def hide_window(self):
        try:
            self._window.hide()
        except Exception:
            pass

    def show_tray_menu(self, x: int, y: int):
        try:
            self._tray_shown_at = time.monotonic()
            sw = ctypes.windll.user32.GetSystemMetrics(0)
            sh = ctypes.windll.user32.GetSystemMetrics(1)
            pw, ph = 320, 332
            px = max(8, min(x - pw // 2, sw - pw - 12))
            py = max(8, min(y - ph - 12, sh - ph - 48))
            self._eval_js(
                self._tray_win,
                f"window.__trayUpdate && window.__trayUpdate({json.dumps({'theme': self._build_js_theme(), 'deviceName': self._device_name, 'connected': self._connected, 'ancMode': self._current_mode.name, 'battery': dict(self._battery)})});",
            )
            self._tray_win.move(px, py)
            self._tray_win.show()
            try:
                if self._tray_win.native is not None:
                    tray_hwnd = int(self._tray_win.native.Handle.ToInt64())
                    ctypes.windll.user32.SetForegroundWindow(tray_hwnd)
            except Exception:
                pass
            self._eval_js(self._tray_win, "window.focus();")
        except Exception:
            pass

    def hide_tray_menu(self, from_blur: bool = False):
        if from_blur and (time.monotonic() - getattr(self, "_tray_shown_at", 0.0)) < 0.3:
            return
        try:
            self._tray_win.hide()
        except Exception:
            pass

    def quit(self):
        self._exiting = True
        self._theme_running = False
        try:
            self._tray_win.destroy()
        except Exception:
            pass
        try:
            self._window.destroy()
        except Exception:
            pass

    def mainloop(self):
        try:
            webview.start(gui="edgechromium", debug=False)
        except Exception as e:
            print(f"[GUI] WebView2 error: {e}")
            ctypes.windll.user32.MessageBoxW(
                0,
                "Microsoft Edge WebView2 Runtime is required to run realme Buds Air 7.\n\n"
                "Please install the Evergreen WebView2 Runtime from Microsoft and relaunch the app.\n\n"
                f"Details: {e}",
                "realme Buds Air 7 — WebView2 Required",
                0x10,
            )
