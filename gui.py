"""
Responsive, High-DPI Main Window Coordinator for Realme Buds Air 7.
Uses a 2-column root grid (Sidebar + Scrollable Content), debounced <Configure>
breakpoint manager (wide / medium / narrow), and persistent window state.
"""

import os
import sys
import time
import queue
import ctypes
import threading
from typing import Callable, Optional
import customtkinter as ctk

from buds_protocol import ANCMode
from ui.theme import get_windows_theme, apply_windows_dwm_style, set_dwm_backdrop
from ui.scroll_container import ScrollContainer
from ui.layout import (
    DEFAULT_WIDTH,
    DEFAULT_HEIGHT,
    MIN_WIDTH,
    MIN_HEIGHT,
    LayoutManager,
    WindowStateStore,
    get_breakpoint,
)
from ui.sidebar import Sidebar, DEBUG_PERF
from ui.router import PageRouter
from ui.pages.header import ContentHeader
from ui.pages.home_page import HomePage
from ui.pages.noise_control_page import NoiseControlPage
from ui.pages.equalizer_page import EqualizerPage
from ui.pages.app_settings_page import AppSettingsPage
from ui.pages.placeholders import PlaceholderPage, InfoListPage

ctk.set_default_color_theme("blue")

PAGE_TITLES = {
    "home": None,
    "noise_control": "Noise Control",
    "equalizer": "Equalizer",
    "device_controls": "Device controls",
    "connections": "Connections",
    "app_settings": "App settings",
    "device_details": "Device details",
    "about": "About",
}


class BudsControlGUI(ctk.CTk):
    def __init__(
        self,
        on_mode_select: Callable[[ANCMode], None],
        on_reconnect: Callable[[], None],
        on_exit_app: Callable[[], None],
    ):
        self._theme = get_windows_theme()
        ctk.set_appearance_mode(self._theme["mode"])

        super().__init__()

        self.on_mode_select = on_mode_select
        self.on_reconnect = on_reconnect
        self.on_exit_app = on_exit_app

        self._device_name = "realme Buds Air 7"
        self._current_mode = ANCMode.OFF
        self._is_connected = False

        self._state_store = WindowStateStore()
        self._layout = LayoutManager()
        self._configure_job: Optional[str] = None
        self._backdrop_restore_job: Optional[str] = None
        self._backdrop_suspended = False
        self._last_applied_size: Optional[tuple] = None
        self._last_bp_mode: Optional[str] = None
        self._manual_collapsed: Optional[bool] = None
        self.current_page = "home"
        self._drawer_open = False
        self._normal_geom = (DEFAULT_WIDTH, DEFAULT_HEIGHT, 100, 100)
        self._ui_queue: queue.Queue = queue.Queue()
        self._main_thread_id = threading.get_ident()

        self.title(self._device_name)
        self.minsize(MIN_WIDTH, MIN_HEIGHT)
        self._restore_window_geometry()

        self._base_dir = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
        self._icon_path = os.path.join(self._base_dir, "app_icon.ico")
        if os.path.exists(self._icon_path):
            self.iconbitmap(self._icon_path)
            self.after(250, self._apply_window_icon)
            self.after(600, self._apply_window_icon)

        self.protocol("WM_DELETE_WINDOW", self.hide_window)

        self._build_layout()
        apply_windows_dwm_style(self, self._theme)
        set_dwm_backdrop(self, False)

        # Subscribe responsive layout listeners
        self._layout.subscribe(self._on_layout_change)
        self.bind("<Configure>", self._on_root_configure)

        # Keyboard navigation for sidebar
        self.bind("<Up>", self.sidebar.handle_key)
        self.bind("<Down>", self.sidebar.handle_key)
        self.bind("<Return>", self.sidebar.handle_key)

        # Initial layout pass
        self.update_idletasks()
        self._apply_current_configure()

        # Bring window to foreground on start
        self.lift()
        self.attributes("-topmost", True)
        self.after(200, lambda: self.attributes("-topmost", False))
        self.focus_force()

        # Thread-safe UI event queue + background theme/accent polling thread
        self._theme_running = True
        threading.Thread(target=self._theme_poll_worker, daemon=True).start()
        self.after(80, self._drain_ui_queue)

    def _restore_window_geometry(self):
        saved = self._state_store.load()
        sw = self.winfo_screenwidth()
        sh = self.winfo_screenheight()

        if saved is None:
            w, h = DEFAULT_WIDTH, DEFAULT_HEIGHT
            x = max(0, (sw - w) // 2)
            y = max(0, (sh - h) // 2)
            self._normal_geom = (w, h, x, y)
            self.geometry(f"{w}x{h}+{x}+{y}")
        else:
            w, h = saved["width"], saved["height"]
            if saved["x"] is None or saved["y"] is None:
                x = max(0, (sw - w) // 2)
                y = max(0, (sh - h) // 2)
            else:
                x, y = saved["x"], saved["y"]
            self._normal_geom = (w, h, x, y)
            self.geometry(f"{w}x{h}+{x}+{y}")
            if saved.get("maximized"):
                self.after(40, lambda: self.state("zoomed"))

    def _get_dpi_scale(self) -> float:
        try:
            return max(0.5, float(self._get_window_scaling()))
        except Exception:
            return 1.0

    def save_window_state(self):
        try:
            st = self.state()
            if st == "iconic":
                return
            maximized = (st == "zoomed")
            if maximized:
                w, h, x, y = self._normal_geom
            else:
                scale = self._get_dpi_scale()
                w = int(round(self.winfo_width() / scale))
                h = int(round(self.winfo_height() / scale))
                x = self.winfo_x()
                y = self.winfo_y()
                if w >= MIN_WIDTH and h >= MIN_HEIGHT:
                    self._normal_geom = (w, h, x, y)
            self._state_store.save(w, h, x, y, maximized)
        except Exception:
            pass

    def _build_layout(self):
        t = self._theme
        self.configure(fg_color=t["bg"])

        # Root 2-column grid
        self.grid_rowconfigure(0, weight=1)
        self.grid_columnconfigure(0, weight=0)
        self.grid_columnconfigure(1, weight=1)

        # Column 0: Sidebar
        self.sidebar = Sidebar(
            self,
            theme=t,
            device_name=self._device_name,
            on_navigate=self._navigate,
            on_device_click=lambda: self._navigate("home"),
            on_hamburger=self._on_sidebar_hamburger,
        )
        self.sidebar.grid(row=0, column=0, sticky="ns")

        # Column 1: Solid Content Area
        self.content_area = ctk.CTkFrame(self, corner_radius=0, fg_color=t["bg"])
        self.content_area.grid(row=0, column=1, sticky="nsew")
        self.content_area.grid_rowconfigure(0, weight=0)
        self.content_area.grid_rowconfigure(1, weight=1)
        self.content_area.grid_columnconfigure(0, weight=1)

        self.content_header = ContentHeader(
            self.content_area,
            theme=t,
            title=self._device_name,
            on_edit_name=self._prompt_edit_name,
            on_refresh=self.on_reconnect,
            on_open_drawer=self._toggle_drawer,
        )
        self.content_header.grid(row=0, column=0, sticky="ew", padx=28, pady=(22, 12))

        # Vertically scrollable plain tk.Canvas page host (solid background, no CTkScrollableFrame)
        self.page_host = ScrollContainer(self.content_area, theme=t)
        self.page_host.grid(row=1, column=0, sticky="nsew", padx=(24, 2), pady=(0, 14))

        # Close overlay drawer when clicking anywhere inside content area
        for w in (self.content_area, self.content_header, self.page_host, self.page_host.canvas, self.page_host.inner):
            w.bind("<Button-1>", self._close_drawer_if_open, add="+")

        self.bind_all("<MouseWheel>", self._on_global_mousewheel, add="+")

        self.router = PageRouter(self.page_host.inner, scroll_container=self.page_host)

        self.home_page = HomePage(
            self.page_host.inner,
            theme=t,
            base_dir=self._base_dir,
            on_mode_select=self.on_mode_select,
            on_navigate=self._navigate,
        )
        self.noise_page = NoiseControlPage(
            self.page_host.inner,
            theme=t,
            on_mode_select=self.on_mode_select,
        )
        self.app_settings_page = AppSettingsPage(
            self.page_host.inner,
            theme=t,
            on_hide_to_tray=self.hide_window,
            on_reconnect=self.on_reconnect,
            on_exit_app=self._handle_exit,
        )
        self.eq_page = EqualizerPage(
            self.page_host.inner,
            theme=t,
            on_preset_change=self.home_page.update_eq_preset,
        )
        self.controls_page = PlaceholderPage(
            self.page_host.inner,
            theme=t,
            icon="\uE772",
            title="Device controls",
            description="Touch gesture mapping for double-tap,\ntriple-tap, and press-and-hold.",
        )
        self.connections_page = PlaceholderPage(
            self.page_host.inner,
            theme=t,
            icon="\uE702",
            title="Connections",
            description="Dual-device switching, low-latency game mode,\nand active Bluetooth audio codec controls.",
        )
        self.details_page = InfoListPage(
            self.page_host.inner,
            theme=t,
            section_title="Hardware & protocol",
            rows=[
                ("Model", "realme Buds Air 7"),
                ("Firmware", "1.1.0.66"),
                ("Protocol", "OPOv1 Bluetooth Classic RFCOMM"),
                ("Control UUID", "0000079A-D102-11E1-9B23-00025B00A5A5"),
            ],
        )
        self.about_page = InfoListPage(
            self.page_host.inner,
            theme=t,
            section_title="Application",
            rows=[
                ("App Name", "Realme Buds Air 7"),
                ("Version", "1.0.0"),
                ("Interface", "Windows 11 Fluent Design"),
                ("System Tray", "Active (minimize to tray enabled)"),
            ],
        )

        self._all_pages = {
            "home": self.home_page,
            "noise_control": self.noise_page,
            "equalizer": self.eq_page,
            "device_controls": self.controls_page,
            "connections": self.connections_page,
            "app_settings": self.app_settings_page,
            "device_details": self.details_page,
            "about": self.about_page,
        }
        for key, frame in self._all_pages.items():
            self.router.register(key, frame)

        self.router.show("home")

    def _on_root_configure(self, event):
        if event.widget is not self:
            return
        # Debounce layout recalculation to 60 ms after last Configure event
        if self._configure_job is not None:
            self.after_cancel(self._configure_job)
        self._configure_job = self.after(60, self._apply_current_configure)

    def _apply_current_configure(self):
        self._configure_job = None
        t0 = time.perf_counter()
        try:
            raw_w = self.winfo_width()
            raw_h = self.winfo_height()
            if raw_w <= 1:
                win_w, win_h = self._normal_geom[0], self._normal_geom[1]
            else:
                scale = self._get_dpi_scale()
                win_w = max(MIN_WIDTH, int(round(raw_w / scale)))
                win_h = max(MIN_HEIGHT, int(round(raw_h / scale)))
        except Exception:
            win_w, win_h = DEFAULT_WIDTH, DEFAULT_HEIGHT

        if self.state() == "normal" and self.winfo_width() > 1:
            self._normal_geom = (
                win_w,
                win_h,
                self.winfo_x(),
                self.winfo_y(),
            )

        # Only react if width/height actually changed since last applied layout
        if self._last_applied_size == (win_w, win_h):
            self.save_window_state()
            return
        self._last_applied_size = (win_w, win_h)

        next_bp = get_breakpoint(win_w)
        if next_bp == "narrow":
            sb_w = 0
        else:
            collapsed = self._manual_collapsed if (self._manual_collapsed is not None and next_bp == self._last_bp_mode) else (next_bp == "medium")
            sb_w = Sidebar.COLLAPSED_W if collapsed else Sidebar.EXPANDED_W

        content_w = max(280, win_w - sb_w - 64)
        self._layout.update(win_w, content_w)
        self.sidebar.update_height(win_h)
        self.save_window_state()

        if DEBUG_PERF:
            ms = (time.perf_counter() - t0) * 1000
            print(f"[PERF] _apply_current_configure({win_w}x{win_h}): {ms:.2f} ms")

    def _on_layout_change(self, mode: str, content_width: int):
        bp_changed = (mode != self._last_bp_mode)
        if bp_changed:
            self._last_bp_mode = mode
            self._manual_collapsed = None  # Reset manual override on breakpoint change

            if mode == "narrow":
                self._drawer_open = False
                self.sidebar.place_forget()
                self.sidebar.grid_remove()
                self.sidebar.set_collapsed(False)
            else:
                if self._drawer_open:
                    self._drawer_open = False
                    self.sidebar.place_forget()
                self.sidebar.grid(row=0, column=0, sticky="ns")
                self.sidebar.set_collapsed(mode == "medium")

        pad_x = 18 if mode == "narrow" else 28
        if getattr(self, "_last_pad_x", None) != pad_x:
            self._last_pad_x = pad_x
            self.content_header.grid_configure(padx=pad_x)
            self.page_host.grid_configure(padx=(max(12, pad_x - 4), 2))

        self.content_header.apply_layout(mode, content_width)
        current_page = self._all_pages.get(self.router.current)
        if current_page is not None:
            current_page.apply_layout(mode, content_width)
        self.page_host.refresh_scrollregion()

    def _on_global_mousewheel(self, event):
        w = event.widget
        if not str(w).startswith(str(self.content_area)):
            return
        self.page_host.handle_mousewheel(event.delta)

    def _on_sidebar_hamburger(self):
        if self._layout.mode == "narrow":
            self._toggle_drawer()
        else:
            new_state = not self.sidebar.is_collapsed
            self._manual_collapsed = new_state
            self.sidebar.place_forget()
            self.sidebar.grid(row=0, column=0, sticky="ns")
            self.sidebar.set_collapsed(new_state)
            win_w = self._layout.window_width
            sb_w = Sidebar.COLLAPSED_W if new_state else Sidebar.EXPANDED_W
            content_w = max(280, win_w - sb_w - 64)
            self._layout.update(win_w, content_w)

    def _toggle_drawer(self):
        if self._layout.mode != "narrow":
            return
        if self._drawer_open:
            self._close_drawer_if_open()
        else:
            self._drawer_open = True
            self.sidebar.set_collapsed(False)
            self.sidebar.place(x=0, y=0, relheight=1.0)
            self.sidebar.lift()

    def _close_drawer_if_open(self, _=None):
        if self._drawer_open:
            self._drawer_open = False
            self.sidebar.place_forget()

    def _navigate(self, key: str):
        if key == self.current_page and self.router.current == key:
            self._close_drawer_if_open()
            return
        self.current_page = key
        # Single batch: swap page, update header & nav styles, apply layout, then one update_idletasks()
        self.router.show(key)
        title = PAGE_TITLES.get(key) or self._device_name
        self.content_header.set_title(title)
        self.sidebar.set_selected(key)
        page = self._all_pages.get(key)
        if page is not None:
            page.apply_layout(self._layout.mode, self._layout.content_width)
        self._close_drawer_if_open()
        self.update_idletasks()
        self.page_host.refresh_scrollregion()

    def _prompt_edit_name(self):
        dialog = ctk.CTkInputDialog(
            text="Enter a display name for your earbuds:",
            title="Edit device name",
        )
        new_name = dialog.get_input()
        if new_name and new_name.strip():
            self._device_name = new_name.strip()
            self.title(self._device_name)
            self.sidebar.set_device_name(self._device_name)
            if self.router.current == "home":
                self.content_header.set_title(self._device_name)

    def _theme_poll_worker(self):
        """Background worker thread polling Windows Registry theme & accent color."""
        last_theme = self._theme
        while self._theme_running:
            time.sleep(2.0)
            if not self._theme_running:
                break
            try:
                new_theme = get_windows_theme()
                if new_theme != last_theme:
                    last_theme = new_theme
                    self._ui_queue.put(("theme", new_theme))
            except Exception:
                pass

    def _drain_ui_queue(self):
        """Consumes queued background updates (Bluetooth, battery, theme) on the UI thread."""
        try:
            while True:
                kind, payload = self._ui_queue.get_nowait()
                try:
                    if kind == "conn":
                        connected, desc = payload
                        self._apply_connection_state(connected, desc)
                    elif kind == "mode":
                        self._apply_anc_mode(payload)
                    elif kind == "batt":
                        self.home_page.update_battery(payload)
                    elif kind == "theme":
                        self._theme = payload
                        self._apply_theme()
                except Exception as e:
                    print(f"[GUI] Error applying {kind} update: {e}")
        except queue.Empty:
            pass
        if self._theme_running:
            self.after(80, self._drain_ui_queue)

    def _apply_theme(self):
        t = self._theme
        ctk.set_appearance_mode(t["mode"])
        apply_windows_dwm_style(self, t)
        self.configure(fg_color=t["bg"])
        self.content_area.configure(fg_color=t["bg"])
        self.sidebar.apply_theme(t)
        self.content_header.apply_theme(t)
        self.page_host.apply_theme(t)
        for page in self._all_pages.values():
            page.apply_theme(t)

    def _handle_exit(self):
        self._theme_running = False
        self.save_window_state()
        self.on_exit_app()

    # ── Thread-safe Public API expected by app.py ────────────────────────────
    def _apply_connection_state(self, connected: bool, desc: str):
        self._is_connected = connected
        self.content_header.update_connection_state(connected)
        self.home_page.update_connection_state(connected)
        if not connected:
            self.home_page.clear_battery()

    def _apply_anc_mode(self, mode: ANCMode):
        self._current_mode = mode
        self.home_page.update_anc_mode(mode)
        self.noise_page.update_anc_mode(mode)

    def update_connection_state(self, connected: bool, desc: str):
        if threading.get_ident() == self._main_thread_id:
            self._apply_connection_state(connected, desc)
        else:
            self._ui_queue.put(("conn", (connected, desc)))

    def update_anc_mode(self, mode: ANCMode):
        if threading.get_ident() == self._main_thread_id:
            self._apply_anc_mode(mode)
        else:
            self._ui_queue.put(("mode", mode))

    def update_battery(self, batt: dict):
        if threading.get_ident() == self._main_thread_id:
            self.home_page.update_battery(batt)
        else:
            self._ui_queue.put(("batt", dict(batt)))

    def _apply_window_icon(self):
        try:
            if os.path.exists(self._icon_path):
                self.iconbitmap(self._icon_path)
                hwnd = ctypes.windll.user32.GetParent(self.winfo_id()) or self.winfo_id()
                hicon_sm = ctypes.windll.user32.LoadImageW(0, self._icon_path, 1, 16, 16, 0x0010)
                hicon_lg = ctypes.windll.user32.LoadImageW(0, self._icon_path, 1, 64, 64, 0x0010)
                if hicon_sm:
                    ctypes.windll.user32.SendMessageW(hwnd, 0x0080, 0, hicon_sm)
                if hicon_lg:
                    ctypes.windll.user32.SendMessageW(hwnd, 0x0080, 1, hicon_lg)
        except Exception:
            pass

    def hide_window(self):
        self.save_window_state()
        self.withdraw()

    def show_window(self):
        self.deiconify()
        self.lift()
        self.focus_force()
