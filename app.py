"""
Main Application Coordinator for Realme Buds Controller.
Integrates GUI, System Tray, and Bluetooth Transport seamlessly.
"""

import os
import sys
import ctypes
from ctypes import wintypes
import threading
import time

from buds_protocol import ANCMode
from bluetooth_transport import BluetoothTransport
from gui import BudsControlGUI
from tray_app import BudsTray
from icon_gen import generate_all_icons

def _enable_dpi_awareness():
    try:
        ctypes.windll.shcore.SetProcessDpiAwareness(2)  # Per-Monitor DPI Aware
    except Exception:
        try:
            ctypes.windll.user32.SetProcessDPIAware()
        except Exception:
            pass

_SINGLE_MUTEX_NAME = "Local\\RealmeBudsAir7_SingleInstance_Mutex"
_RESTORE_EVENT_NAME = "Local\\RealmeBudsAir7_RestoreEvent"

_k32 = ctypes.WinDLL("kernel32", use_last_error=True)
_k32.CreateMutexW.argtypes = [wintypes.LPVOID, wintypes.BOOL, wintypes.LPCWSTR]
_k32.CreateMutexW.restype = wintypes.HANDLE
_k32.CreateEventW.argtypes = [wintypes.LPVOID, wintypes.BOOL, wintypes.BOOL, wintypes.LPCWSTR]
_k32.CreateEventW.restype = wintypes.HANDLE
_k32.OpenEventW.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.LPCWSTR]
_k32.OpenEventW.restype = wintypes.HANDLE
_k32.SetEvent.argtypes = [wintypes.HANDLE]
_k32.SetEvent.restype = wintypes.BOOL
_k32.WaitForSingleObject.argtypes = [wintypes.HANDLE, wintypes.DWORD]
_k32.WaitForSingleObject.restype = wintypes.DWORD
_k32.CloseHandle.argtypes = [wintypes.HANDLE]
_k32.CloseHandle.restype = wintypes.BOOL


def main():
    _enable_dpi_awareness()

    mutex = _k32.CreateMutexW(None, False, _SINGLE_MUTEX_NAME)
    if ctypes.get_last_error() == 183:  # ERROR_ALREADY_EXISTS
        ev = _k32.OpenEventW(0x0002, False, _RESTORE_EVENT_NAME)
        if ev:
            _k32.SetEvent(ev)
            _k32.CloseHandle(ev)
        if mutex:
            _k32.CloseHandle(mutex)
        return

    restore_event = _k32.CreateEventW(None, False, False, _RESTORE_EVENT_NAME)

    try:
        ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("RealmeBudsAir7.Controller")
    except Exception:
        pass

    base_dir = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    if not getattr(sys, "frozen", False):
        os.chdir(base_dir)

    # Ensure icons exist
    if not os.path.exists(os.path.join(base_dir, "icon_anc.png")):
        generate_all_icons(base_dir)

    transport = BluetoothTransport()
    # Try auto-detecting paired device and COM ports
    transport.auto_detect_device()

    gui_instance = None
    tray_instance = None

    def on_mode_select(mode: ANCMode):
        print(f"[App] Selected mode: {mode.name}")
        success = transport.set_anc_mode(mode)
        if not success:
            print("[App] Device not connected, unable to set mode.")
            if tray_instance:
                tray_instance.notify("Earbuds Disconnected", "Please ensure your earbuds are out of the case and connected to your PC.")

    def on_reconnect():
        print("[App] Manual reconnect requested.")
        if transport.is_connected:
            gui.after(0, lambda: gui.update_connection_state(True, "Connected (RFCOMM)"))
            tray.update_state(True, transport.current_mode)
        else:
            threading.Thread(target=transport.connect, daemon=True).start()

    def on_exit_app():
        print("[App] Exiting application...")
        transport.stop()
        if tray_instance:
            tray_instance.stop()
        if gui_instance:
            gui_instance.quit()
        sys.exit(0)

    def on_show_gui():
        if gui_instance:
            gui_instance.after(0, gui_instance.show_window)

    start_minimized = "--minimized" in sys.argv or "--tray" in sys.argv

    # Initialize GUI in main thread
    gui = BudsControlGUI(
        on_mode_select=on_mode_select,
        on_reconnect=on_reconnect,
        on_exit_app=on_exit_app,
        on_set_gesture=lambda side, gest, act: transport.set_gesture(side, gest, act),
        on_set_anc_cycle=lambda mask: transport.set_anc_cycle_mask(mask),
        on_set_in_ear=lambda enabled: transport.set_in_ear_detection(enabled),
        on_set_dual_connection=lambda enabled: transport.set_dual_connection(enabled),
        on_refresh_connections=lambda: transport.refresh_dual_devices(),
        on_device_action=lambda mac_raw, act: transport.device_action(mac_raw, act),
        on_set_volume_enhancer=lambda enabled: transport.set_volume_enhancer(enabled),
        on_set_spatial_audio=lambda enabled: transport.set_spatial_audio(enabled),
        on_set_game_mode=lambda enabled: transport.set_game_mode(enabled),
        on_set_hi_res=lambda enabled: transport.set_hi_res(enabled),
        start_minimized=start_minimized,
    )
    gui_instance = gui

    def on_show_tray_menu(x: int, y: int):
        if gui_instance:
            gui_instance.after(0, lambda: gui_instance.show_tray_menu(x, y))

    # Initialize Tray
    tray = BudsTray(
        on_mode_select=on_mode_select,
        on_show_gui=on_show_gui,
        on_reconnect=on_reconnect,
        on_exit=on_exit_app,
        on_show_menu=on_show_tray_menu,
    )
    tray_instance = tray

    # Connect transport callbacks to UI
    def handle_transport_state(connected: bool, desc: str):
        print(f"[App] Connection state changed: connected={connected} ({desc})")
        gui.update_connection_state(connected, desc)
        tray.update_state(connected, transport.current_mode)
        if connected:
            tray.notify("realme Buds Connected", f"Connected via {desc}. Ready for controls.")

    def handle_mode_change(mode: ANCMode):
        print(f"[App] ANC Mode updated: {mode.label}")
        gui.update_anc_mode(mode)
        tray.update_state(transport.is_connected, mode)

    def handle_battery_change(batt: dict):
        gui.update_battery(batt)

    def handle_controls_change(controls: dict):
        gui.update_controls(controls)

    def handle_connections_change(conns: dict):
        gui.update_connections(conns)

    transport.on_state_change = handle_transport_state
    transport.on_mode_change = handle_mode_change
    transport.on_battery_change = handle_battery_change
    transport.on_controls_change = handle_controls_change
    transport.on_connections_change = handle_connections_change

    # Start Tray in detached background mode
    tray.run()

    # Initial UI state
    gui.update_connection_state(False, "Searching...")
    gui.update_anc_mode(ANCMode.OFF)

    # Start background connection monitor & auto-connect now that callbacks are wired
    transport.start()

    if restore_event:
        def _watch_restore():
            while not gui._exiting:
                rc = _k32.WaitForSingleObject(restore_event, 500)
                if rc == 0:  # WAIT_OBJECT_0
                    gui.after(0, gui.show_window)
        threading.Thread(target=_watch_restore, daemon=True).start()

    # Start GUI main loop
    print("[App] Starting GUI loop...")
    try:
        gui.mainloop()
    except KeyboardInterrupt:
        on_exit_app()
    finally:
        if restore_event:
            _k32.CloseHandle(restore_event)
        if mutex:
            _k32.CloseHandle(mutex)

if __name__ == "__main__":
    main()
