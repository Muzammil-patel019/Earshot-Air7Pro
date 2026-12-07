"""
Main Application Coordinator for Realme Buds Controller.
Integrates GUI, System Tray, and Bluetooth Transport seamlessly.
"""

import os
import sys
import ctypes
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

def main():
    _enable_dpi_awareness()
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

    # Initialize GUI in main thread
    gui = BudsControlGUI(
        on_mode_select=on_mode_select,
        on_reconnect=on_reconnect,
        on_exit_app=on_exit_app
    )
    gui_instance = gui

    # Initialize Tray
    tray = BudsTray(
        on_mode_select=on_mode_select,
        on_show_gui=on_show_gui,
        on_reconnect=on_reconnect,
        on_exit=on_exit_app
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

    transport.on_state_change = handle_transport_state
    transport.on_mode_change = handle_mode_change
    transport.on_battery_change = handle_battery_change

    # Start Tray in detached background mode
    tray.run()

    # Initial UI state
    gui.update_connection_state(False, "Searching...")
    gui.update_anc_mode(ANCMode.OFF)

    # Start background connection monitor & auto-connect now that callbacks are wired
    transport.start()

    # Start GUI main loop
    print("[App] Starting GUI loop...")
    try:
        gui.mainloop()
    except KeyboardInterrupt:
        on_exit_app()

if __name__ == "__main__":
    main()
