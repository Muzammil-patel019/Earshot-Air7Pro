"""Starts Earshot and connects its parts: Bluetooth, windows, tray and walk-away lock."""

import ctypes
import os
import sys
import threading
import time
from ctypes import wintypes

import live_code
import windows
from bluetooth_transport import BluetoothTransport
from buds_protocol import ANCMode
from gui import BudsControlGUI
from tray_app import BudsTray
from walk_lock import WalkAwayLock, bluetooth_link_state

MUTEX_NAME = "Local\\RealmeBudsAir7_SingleInstance_Mutex"
SHOW_EVENT_NAME = "Local\\RealmeBudsAir7_RestoreEvent"
ERROR_ALREADY_EXISTS = 183
EVENT_MODIFY_STATE = 0x0002

_kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
_kernel32.CreateMutexW.argtypes = [wintypes.LPVOID, wintypes.BOOL, wintypes.LPCWSTR]
_kernel32.CreateMutexW.restype = wintypes.HANDLE
_kernel32.CreateEventW.argtypes = [wintypes.LPVOID, wintypes.BOOL, wintypes.BOOL, wintypes.LPCWSTR]
_kernel32.CreateEventW.restype = wintypes.HANDLE
_kernel32.OpenEventW.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.LPCWSTR]
_kernel32.OpenEventW.restype = wintypes.HANDLE
_kernel32.SetEvent.argtypes = [wintypes.HANDLE]
_kernel32.WaitForSingleObject.argtypes = [wintypes.HANDLE, wintypes.DWORD]
_kernel32.CloseHandle.argtypes = [wintypes.HANDLE]


def claim_single_instance(patience: float) -> bool:
    """False if Earshot is already running. Windows frees the claim when this process ends."""
    deadline = time.monotonic() + patience
    while True:
        mutex = _kernel32.CreateMutexW(None, False, MUTEX_NAME)
        if ctypes.get_last_error() != ERROR_ALREADY_EXISTS:
            return True
        _kernel32.CloseHandle(mutex)
        if time.monotonic() >= deadline:
            return False
        time.sleep(0.25)


def show_running_instance():
    event = _kernel32.OpenEventW(EVENT_MODIFY_STATE, False, SHOW_EVENT_NAME)
    if event:
        _kernel32.SetEvent(event)
        _kernel32.CloseHandle(event)


def watch_for_second_start(on_start):
    """Calls on_start whenever someone opens the app again while it is running."""
    event = _kernel32.CreateEventW(None, False, False, SHOW_EVENT_NAME)

    def wait():
        while _kernel32.WaitForSingleObject(event, 0xFFFFFFFF) == 0:
            on_start()

    if event:
        threading.Thread(target=wait, daemon=True).start()


def main():
    # After a live-editing restart, give the previous copy time to close.
    if not claim_single_instance(patience=20 if "--restarted" in sys.argv else 0):
        show_running_instance()
        return
    windows.use_full_resolution()
    ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("Earshot.App")
    if not windows.has_webview2():
        return

    transport = BluetoothTransport()
    transport.auto_detect_device()
    transport.link_state = lambda: bluetooth_link_state(transport.target_mac)
    walk_lock = WalkAwayLock(link_state=transport.link_state)

    def select_mode(mode: ANCMode) -> bool:
        if transport.set_anc_mode(mode):
            return True
        gui.update_anc_mode(transport.current_mode)
        tray.notify("Earbuds not connected", "Take them out of the case, close to this PC.")
        return False

    def exit_app():
        walk_lock.stop()
        transport.stop()
        tray.stop()
        gui.quit()

    def restart_app():
        """Closes this copy and opens a fresh one on the same page."""
        args = [f"--page={gui.current_page()}"]
        if not gui.is_visible():
            args.append("--minimized")
        live_code.restart(args)
        closer = threading.Timer(8, os._exit, args=(0,))  # in case something hangs
        closer.daemon = True
        closer.start()
        exit_app()

    gui = BudsControlGUI(
        transport=transport,
        walk_lock=walk_lock,
        on_mode_select=select_mode,
        on_restart=lambda: threading.Thread(target=restart_app, daemon=True).start(),
        on_exit=exit_app,
        start_page=next((a[7:] for a in sys.argv if a.startswith("--page=")), None),
        start_minimized="--minimized" in sys.argv,
    )
    # The tray reports clicks on the thread that keeps the icon alive, so don't hold it up.
    tray = BudsTray(
        on_open=lambda: threading.Thread(target=gui.show_window, daemon=True).start(),
        on_menu=lambda x, y: threading.Thread(
            target=gui.show_tray_menu, args=(x, y), daemon=True
        ).start(),
    )

    def on_state_change(connected: bool):
        walk_lock.on_connection(connected, dict(transport.battery_info))
        gui.update_connection_state(connected)
        tray.update_state(connected, transport.current_mode)
        if connected and not gui.connect_card.enabled:  # the card says it instead
            tray.notify("Earbuds connected", "Ready to use.")

    def on_mode_change(mode: ANCMode):
        gui.update_anc_mode(mode)
        tray.update_state(transport.is_connected, mode)

    transport.on_state_change = on_state_change
    transport.on_mode_change = on_mode_change
    transport.on_battery_change = gui.update_battery
    transport.on_controls_change = gui.update_controls
    transport.on_connections_change = gui.update_connections

    tray.run()
    transport.start()
    watch_for_second_start(gui.show_window)

    live_folder = live_code.saved_folder()
    if live_folder and getattr(sys, "frozen", False):
        live_code.Watcher(
            live_folder,
            on_ui_change=gui.reload_pages,
            on_code_change=restart_app,
            on_error=lambda message: tray.notify("Change not loaded yet", message),
        ).start()

    try:
        gui.mainloop()
    except KeyboardInterrupt:
        exit_app()


if __name__ == "__main__":
    main()
