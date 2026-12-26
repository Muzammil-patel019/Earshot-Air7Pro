"""The methods the pages can call, as window.pywebview.api. Each call runs on its own thread."""

import os
import threading

import webview

import live_code
import windows
from buds_protocol import ANCMode


class Bridge:
    def __init__(self, gui):
        self._gui = gui  # the underscore keeps pywebview from exposing it to the pages

    def _send(self, key: str, value, setter) -> bool:
        """Sends a setting to the earbuds and records it only if they got it."""
        try:
            sent = bool(setter(value))
        except Exception as exc:
            print(f"[Bridge] Couldn't set {key}: {exc}")
            return False
        if sent:
            self._gui.state[key] = value
        return sent

    def get_initial_state(self) -> dict:
        return {"theme": self._gui.theme_for_pages(), "state": self._gui.snapshot()}

    # Earbuds

    def set_anc_mode(self, name: str) -> bool:
        return self._gui.on_mode_select(ANCMode[name])

    def set_gesture(self, side: str, gesture: str, action: int) -> bool:
        try:
            stored = self._gui.transport.set_gesture(side, gesture, action)
        except Exception as exc:
            print(f"[Bridge] Couldn't set {side} {gesture}: {exc}")
            return False
        if stored:
            self._gui.state["gestures"][f"{side}:{gesture}"] = action
        return stored

    def refresh_touch_controls(self):
        self._gui.transport.refresh_touch_controls()

    def set_anc_cycle(self, mask: int) -> bool:
        return self._send("ancCycleMask", mask, self._gui.transport.set_anc_cycle_mask)

    def set_in_ear(self, enabled: bool) -> bool:
        return self._send("inEar", enabled, self._gui.transport.set_in_ear_detection)

    def set_volume_enhancer(self, enabled: bool) -> bool:
        return self._send("volumeEnhancer", enabled, self._gui.transport.set_volume_enhancer)

    def set_spatial_audio(self, enabled: bool) -> bool:
        return self._send("spatialAudio", enabled, self._gui.transport.set_spatial_audio)

    def set_game_mode(self, enabled: bool) -> bool:
        return self._send("gameMode", enabled, self._gui.transport.set_game_mode)

    def set_hi_res(self, enabled: bool) -> bool:
        return self._send("hiRes", enabled, self._gui.transport.set_hi_res)

    def set_dual_connection(self, enabled: bool) -> bool:
        return self._send("dualEnabled", enabled, self._gui.transport.set_dual_connection)

    def refresh_connections(self):
        self._gui.transport.refresh_dual_devices()

    def device_action(self, mac: str, action: int):
        self._gui.transport.device_action(bytes.fromhex(mac), action)

    def reconnect(self):
        self._gui.transport.connect()

    # App

    def set_eq(self, preset: str, gains: list) -> dict:
        return {"status": self._gui.set_equalizer(preset, [float(g) for g in gains])}

    def set_device_name(self, name: str):
        self._gui.set_device_name(name)

    def set_theme_override(self, choice: str):
        self._gui.set_theme_choice(choice)

    def set_startup(self, enabled: bool):
        windows.set_start_with_windows(enabled)

    def set_walk_lock(self, enabled: bool) -> bool:
        return self._gui.walk_lock.set_enabled(enabled)

    def set_walk_lock_delay(self, seconds: int) -> bool:
        return self._gui.walk_lock.set_delay(seconds)

    def cancel_walk_lock(self):
        self._gui.walk_lock.cancel()

    def set_connect_card(self, enabled: bool) -> bool:
        if not enabled:
            self._gui.hide_connect_card()
        return self._gui.connect_card.set_enabled(enabled)

    def preview_connect_card(self):
        self._gui.show_connect_card(preview=True)

    def close_connect_card(self):
        self._gui.hide_connect_card()

    def choose_live_folder(self) -> dict:
        picked = self._gui.window.create_file_dialog(webview.FileDialog.FOLDER)
        if not picked:
            return {"ok": False}
        folder = os.path.normpath(picked if isinstance(picked, str) else picked[0])
        if not live_code.is_app_folder(folder):
            return {"ok": False, "error": "That folder has no app.py. Pick your project folder."}
        return self._set_live_folder(folder)

    def stop_live_folder(self) -> dict:
        return self._set_live_folder(None)

    def _set_live_folder(self, folder: str | None) -> dict:
        try:
            live_code.save_folder(folder)
        except OSError as exc:
            print(f"[Live] Couldn't save the folder: {exc}")
            return {"ok": False, "error": "Couldn't save the folder. Try again."}
        self._gui.on_restart()
        return {"ok": True}

    # Windows

    def open_app(self):
        self._gui.hide_tray_menu()
        self._gui.hide_connect_card()
        self._gui.show_window()

    def hide_to_tray(self):
        self._gui.window.hide()

    def tray_hide(self, from_blur: bool = False):
        self._gui.hide_tray_menu(from_blur)

    def exit_app(self):
        threading.Thread(target=self._gui.on_exit, daemon=True).start()
