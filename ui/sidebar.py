"""
Zero-flicker Left Navigation Sidebar:
- Pre-builds both Expanded (240px) and Collapsed (56px icon-only) panes ONCE at startup.
- Toggling swaps panes via grid_remove()/grid() in a single step with zero animation,
  zero widget creation/destruction, and no update()/update_idletasks() calls.
"""

import os
import time
import tkinter as tk
from typing import Callable, Dict, List, Optional, Tuple
import customtkinter as ctk

from ui.theme import (
    FONT_TEXT,
    FONT_SMALL,
    FONT_ICONS,
)
from ui.layout import truncate_text


DEBUG_PERF = os.environ.get("REALME_BUDS_PERF") == "1"

NAV_ITEMS: List[Tuple[Optional[str], List[Tuple[str, str, str]]]] = [
    (None, [("home", "\uE80F", "Home")]),
    (
        "Settings",
        [
            ("noise_control", "\uE995", "Noise Control"),
            ("equalizer", "\uE9E9", "Equalizer"),
            ("device_controls", "\uE772", "Device controls"),
            ("connections", "\uE702", "Connections"),
            ("app_settings", "\uE713", "App settings"),
        ],
    ),
    (
        "Info",
        [
            ("device_details", "\uE946", "Device details"),
            ("about", "\uE897", "About"),
        ],
    ),
]


class _RailTooltip:
    """Lightweight floating tooltip shown when hovering icons in the collapsed rail."""

    def __init__(self, widget: tk.Widget):
        self._widget = widget
        self._tip: Optional[tk.Toplevel] = None
        self._job: Optional[str] = None

    def schedule(self, text: str, theme: Dict[str, str]):
        self.cancel()
        self._job = self._widget.after(300, lambda: self._show(text, theme))

    def _show(self, text: str, theme: Dict[str, str]):
        if self._tip is not None:
            return
        try:
            x = self._widget.winfo_rootx() + self._widget.winfo_width() + 6
            y = self._widget.winfo_rooty() + 4
            tip = tk.Toplevel(self._widget)
            tip.wm_overrideredirect(True)
            tip.wm_geometry(f"+{x}+{y}")
            tip.configure(bg=theme["border"])
            lbl = tk.Label(
                tip,
                text=text,
                font=(FONT_SMALL, 10),
                bg=theme["card"],
                fg=theme["text"],
                padx=8,
                pady=4,
            )
            lbl.pack(padx=1, pady=1)
            self._tip = tip
        except Exception:
            self._tip = None

    def cancel(self):
        if self._job is not None:
            try:
                self._widget.after_cancel(self._job)
            except Exception:
                pass
            self._job = None
        if self._tip is not None:
            try:
                self._tip.destroy()
            except Exception:
                pass
            self._tip = None


def _disable_focus(widget):
    for target in (widget, getattr(widget, "_canvas", None), getattr(widget, "_label", None)):
        if target is not None:
            try:
                target.configure(takefocus=0)
            except Exception:
                pass


class NavRow(ctk.CTkFrame):
    """Single 36px navigation row with far-left 3px accent bar, icon, and optional label."""

    def __init__(
        self,
        parent,
        key: str,
        icon: str,
        label: str,
        theme: Dict[str, str],
        on_click: Callable[[str], None],
        icon_only: bool = False,
    ):
        super().__init__(parent, height=36, corner_radius=4, fg_color="transparent")
        self.pack_propagate(False)

        self.key = key
        self.label_text = label
        self._theme = theme
        self._on_click = on_click
        self._icon_only = icon_only
        self._selected = False
        self._hovered = False
        self._ind_anim_job: Optional[str] = None
        self._tooltip = _RailTooltip(self) if icon_only else None
        self._font_normal = ctk.CTkFont(family=FONT_TEXT, size=13, weight="normal")
        self._font_bold = ctk.CTkFont(family=FONT_TEXT, size=13, weight="bold")

        self.indicator = ctk.CTkFrame(
            self,
            width=3,
            height=16,
            corner_radius=2,
            fg_color="transparent",
        )
        self.indicator.pack(side="left", padx=(2, 0))

        self.lbl_icon = ctk.CTkLabel(
            self,
            text=icon,
            width=26,
            font=ctk.CTkFont(family=FONT_ICONS, size=15),
            text_color=theme["text"],
            fg_color="transparent",
        )
        self.lbl_icon.pack(side="left", padx=(8, 4) if icon_only else (10, 10))

        self.lbl_text = None
        if not icon_only:
            self.lbl_text = ctk.CTkLabel(
                self,
                text=label,
                font=self._font_normal,
                text_color=theme["text"],
                fg_color="transparent",
                anchor="w",
            )
            self.lbl_text.pack(side="left", fill="x", expand=True, padx=(0, 8))

        widgets = [self, self.indicator, self.lbl_icon]
        if self.lbl_text is not None:
            widgets.append(self.lbl_text)
        for widget in widgets:
            _disable_focus(widget)
            widget.bind("<Enter>", self._on_enter)
            widget.bind("<Leave>", self._on_leave)
            widget.bind("<Button-1>", self._handle_click)

    def _on_enter(self, _=None):
        if self._selected:
            return
        self._hovered = True
        self._refresh_visuals()
        if self._tooltip is not None:
            self._tooltip.schedule(self.label_text, self._theme)

    def _on_leave(self, _=None):
        self._hovered = False
        if self._tooltip is not None:
            self._tooltip.cancel()
        if not self._selected:
            self._refresh_visuals()

    def _handle_click(self, _=None):
        if self._tooltip is not None:
            self._tooltip.cancel()
        self._on_click(self.key)

    def set_selected(self, selected: bool):
        self._selected = selected
        if not selected:
            self._hovered = False
        self._refresh_visuals()

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        self._refresh_visuals()

    def _refresh_visuals(self):
        t = self._theme
        if self._selected:
            bg = t["nav_active"]
            self.indicator.configure(fg_color=t["accent"], height=16)
            self.lbl_icon.configure(text_color=t["accent"])
            if self.lbl_text is not None:
                self.lbl_text.configure(font=self._font_bold, text_color=t["text"])
        elif self._hovered:
            bg = t["nav_hover"]
            self.indicator.configure(fg_color="transparent", height=16)
            self.lbl_icon.configure(text_color=t["text"])
            if self.lbl_text is not None:
                self.lbl_text.configure(font=self._font_normal, text_color=t["text"])
        else:
            bg = "transparent"
            self.indicator.configure(fg_color="transparent", height=16)
            self.lbl_icon.configure(text_color=t["text"])
            if self.lbl_text is not None:
                self.lbl_text.configure(font=self._font_normal, text_color=t["text"])

        self.configure(fg_color=bg)


class Sidebar(ctk.CTkFrame):
    EXPANDED_W = 240
    COLLAPSED_W = 56

    def __init__(
        self,
        parent,
        theme: Dict[str, str],
        device_name: str,
        on_navigate: Callable[[str], None],
        on_device_click: Optional[Callable[[], None]] = None,
        on_hamburger: Optional[Callable[[], None]] = None,
    ):
        super().__init__(
            parent,
            width=self.EXPANDED_W,
            corner_radius=0,
            fg_color=theme["sidebar_bg"],
        )
        self.grid_propagate(False)
        self.grid_rowconfigure(0, weight=1)
        self.grid_columnconfigure(0, weight=1)

        self._theme = theme
        self._device_name = device_name
        self._on_navigate = on_navigate
        self._on_device_click = on_device_click
        self._on_hamburger = on_hamburger
        self._collapsed = False
        self._anim_job: Optional[str] = None
        self._grad_height = 640

        self._exp_rows: Dict[str, NavRow] = {}
        self._col_rows: Dict[str, NavRow] = {}
        self._row_order: List[str] = []
        self._section_labels: List[ctk.CTkLabel] = []
        self.current_page = "home"
        self._selected_key = "home"
        self._focus_index = 0

        # Build BOTH panes ONCE at startup (solid theme["sidebar_bg"] avoids expensive image blits)
        self.expanded_pane = ctk.CTkFrame(self, fg_color="transparent", corner_radius=0)
        self.collapsed_pane = ctk.CTkFrame(self, fg_color="transparent", corner_radius=0)

        self._build_expanded_pane(theme, device_name)
        self._build_collapsed_pane(theme)

        self.expanded_pane.grid(row=0, column=0, sticky="nsew")
        self.collapsed_pane.grid(row=0, column=0, sticky="nsew")
        self.collapsed_pane.grid_remove()

        self.select_item("home", trigger_callback=False)

    def _build_expanded_pane(self, theme: Dict[str, str], device_name: str):
        self.btn_hamburger_exp = ctk.CTkButton(
            self.expanded_pane,
            text="\uE700",
            width=38,
            height=34,
            corner_radius=4,
            fg_color="transparent",
            hover_color=theme["nav_hover"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_ICONS, size=15),
            command=self._handle_hamburger,
        )
        self.btn_hamburger_exp.pack(anchor="w", padx=9, pady=(10, 8))
        _disable_focus(self.btn_hamburger_exp)

        device_box = ctk.CTkFrame(self.expanded_pane, fg_color="transparent")
        device_box.pack(fill="x", padx=12, pady=(2, 10))

        self.lbl_device_cap = ctk.CTkLabel(
            device_box,
            text="Device",
            font=ctk.CTkFont(family=FONT_SMALL, size=11),
            text_color=theme["text_sec"],
            anchor="w",
        )
        self.lbl_device_cap.pack(anchor="w", padx=4, pady=(0, 4))

        self.btn_device_pill = ctk.CTkButton(
            device_box,
            text=f"{truncate_text(device_name, 20)}   \uE70D",
            height=32,
            corner_radius=4,
            fg_color=theme["pill_bg"],
            hover_color=theme["pill_hover"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
            anchor="w",
            command=self._handle_device_click,
        )
        self.btn_device_pill.pack(fill="x")
        _disable_focus(self.btn_device_pill)

        nav_wrap = ctk.CTkFrame(self.expanded_pane, fg_color="transparent")
        nav_wrap.pack(fill="both", expand=True, padx=4, pady=(2, 12))

        for idx, (section, items) in enumerate(NAV_ITEMS):
            if section:
                top_pad = 14 if idx > 0 else 6
                sec_lbl = ctk.CTkLabel(
                    nav_wrap,
                    text=section,
                    font=ctk.CTkFont(family=FONT_SMALL, size=11),
                    text_color=theme["text_sec"],
                    anchor="w",
                )
                sec_lbl.pack(fill="x", padx=12, pady=(top_pad, 4))
                self._section_labels.append(sec_lbl)

            for key, icon, label in items:
                row = NavRow(
                    nav_wrap,
                    key=key,
                    icon=icon,
                    label=label,
                    theme=theme,
                    on_click=self.select_item,
                    icon_only=False,
                )
                row.pack(fill="x", pady=1)
                self._exp_rows[key] = row
                self._row_order.append(key)

    def _build_collapsed_pane(self, theme: Dict[str, str]):
        self.btn_hamburger_col = ctk.CTkButton(
            self.collapsed_pane,
            text="\uE700",
            width=38,
            height=34,
            corner_radius=4,
            fg_color="transparent",
            hover_color=theme["nav_hover"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_ICONS, size=15),
            command=self._handle_hamburger,
        )
        self.btn_hamburger_col.pack(anchor="w", padx=9, pady=(10, 12))
        _disable_focus(self.btn_hamburger_col)

        nav_wrap = ctk.CTkFrame(self.collapsed_pane, fg_color="transparent")
        nav_wrap.pack(fill="both", expand=True, padx=4, pady=(0, 12))

        for _, items in NAV_ITEMS:
            for key, icon, label in items:
                row = NavRow(
                    nav_wrap,
                    key=key,
                    icon=icon,
                    label=label,
                    theme=theme,
                    on_click=self.select_item,
                    icon_only=True,
                )
                row.pack(fill="x", pady=1)
                self._col_rows[key] = row

    def _handle_hamburger(self):
        if self._on_hamburger:
            self._on_hamburger()
        else:
            self.set_collapsed(not self._collapsed)

    def _handle_device_click(self):
        if self._on_device_click:
            self._on_device_click()
        else:
            self.select_item("home")

    def set_device_name(self, name: str):
        self._device_name = name
        self.btn_device_pill.configure(text=f"{truncate_text(name, 20)}   \uE70D")

    def set_selected(self, name: str):
        if name not in self._exp_rows:
            return
        # First reset every nav item to its default style, then apply selected style
        for k in self._row_order:
            self._exp_rows[k].set_selected(False)
            self._col_rows[k].set_selected(False)
        self.current_page = name
        self._selected_key = name
        self._focus_index = self._row_order.index(name)
        self._exp_rows[name].set_selected(True)
        self._col_rows[name].set_selected(True)

    def select_item(self, key: str, trigger_callback: bool = True):
        if key not in self._exp_rows:
            return
        self.set_selected(key)
        if trigger_callback:
            self._on_navigate(key)

    def handle_key(self, event):
        if event.keysym == "Up":
            self._focus_index = (self._focus_index - 1) % len(self._row_order)
            self.select_item(self._row_order[self._focus_index])
            return "break"
        elif event.keysym == "Down":
            self._focus_index = (self._focus_index + 1) % len(self._row_order)
            self.select_item(self._row_order[self._focus_index])
            return "break"
        elif event.keysym in ("Return", "space"):
            self.select_item(self._row_order[self._focus_index])
            return "break"

    @property
    def is_collapsed(self) -> bool:
        return self._collapsed

    def set_collapsed(self, collapsed: bool, animate: bool = False):
        if self._collapsed == collapsed:
            return
        t0 = time.perf_counter()
        self._collapsed = collapsed
        target = self.COLLAPSED_W if collapsed else self.EXPANDED_W

        if collapsed:
            self.expanded_pane.grid_remove()
            self.collapsed_pane.grid(row=0, column=0, sticky="nsew")
        else:
            self.collapsed_pane.grid_remove()
            self.expanded_pane.grid(row=0, column=0, sticky="nsew")

        self.configure(width=target)

        if DEBUG_PERF:
            ms = (time.perf_counter() - t0) * 1000
            print(f"[PERF] sidebar.set_collapsed({collapsed}): {ms:.2f} ms")

    def update_height(self, height: int):
        self._grad_height = height

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        self.configure(fg_color=theme["sidebar_bg"])

        self.btn_hamburger_exp.configure(hover_color=theme["nav_hover"], text_color=theme["text"])
        self.btn_hamburger_col.configure(hover_color=theme["nav_hover"], text_color=theme["text"])
        self.lbl_device_cap.configure(text_color=theme["text_sec"])
        self.btn_device_pill.configure(
            fg_color=theme["pill_bg"],
            hover_color=theme["pill_hover"],
            text_color=theme["text"],
        )
        for lbl in self._section_labels:
            lbl.configure(text_color=theme["text_sec"])
        for row in self._exp_rows.values():
            row.apply_theme(theme)
        for row in self._col_rows.values():
            row.apply_theme(theme)
