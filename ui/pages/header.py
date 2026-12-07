"""
Responsive Content Header displayed at the top of the content pane.
- Shows narrow-mode hamburger drawer button when width < 640px
- Truncates long titles with ellipsis
- Wraps connection status onto a second line in narrow mode instead of clipping
"""

from typing import Callable, Dict, Optional
import customtkinter as ctk

from ui.theme import FONT_DISPLAY, FONT_TEXT, FONT_SMALL, FONT_ICONS
from ui.layout import truncate_text


class ContentHeader(ctk.CTkFrame):
    def __init__(
        self,
        parent,
        theme: Dict[str, str],
        title: str,
        on_edit_name: Callable[[], None],
        on_refresh: Callable[[], None],
        on_open_drawer: Optional[Callable[[], None]] = None,
    ):
        super().__init__(parent, fg_color=theme["bg"], corner_radius=0)
        self._theme = theme
        self._connected = False
        self._raw_title = title
        self._mode = "wide"
        self._content_width = 650
        self._title_var = ctk.StringVar(value=title)
        self._status_var = ctk.StringVar(value="Disconnected")

        self.grid_columnconfigure(0, weight=1)

        # Row 0: Hamburger (narrow only) + Title + (inline Status when wide/medium)
        self.top_row = ctk.CTkFrame(self, fg_color=theme["bg"], corner_radius=0)
        self.top_row.grid(row=0, column=0, sticky="ew")

        self.btn_drawer = ctk.CTkButton(
            self.top_row,
            text="\uE700",
            width=34,
            height=32,
            corner_radius=4,
            fg_color=theme["bg"],
            hover_color=theme["tile"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_ICONS, size=15),
            command=on_open_drawer,
        )

        self.lbl_title = ctk.CTkLabel(
            self.top_row,
            textvariable=self._title_var,
            font=ctk.CTkFont(family=FONT_DISPLAY, size=24, weight="bold"),
            text_color=theme["text"],
            fg_color=theme["bg"],
            anchor="w",
        )
        self.lbl_title.pack(side="left")

        self.status_wrap = ctk.CTkFrame(self, fg_color=theme["bg"], corner_radius=0)
        self.status_wrap.pack(in_=self.top_row, side="left", padx=(14, 0), pady=(6, 0))

        self.lbl_dot = ctk.CTkLabel(
            self.status_wrap,
            text="●",
            font=ctk.CTkFont(family=FONT_SMALL, size=10),
            text_color=theme["text_sec"],
            fg_color=theme["bg"],
        )
        self.lbl_dot.pack(side="left", padx=(0, 5))

        self.lbl_status = ctk.CTkLabel(
            self.status_wrap,
            textvariable=self._status_var,
            width=92,
            anchor="w",
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            text_color=theme["text_sec"],
            fg_color=theme["bg"],
        )
        self.lbl_status.pack(side="left")

        # Row 1: Wrapped status row (used only in narrow mode)
        self.wrapped_status_row = ctk.CTkFrame(self, fg_color=theme["bg"], corner_radius=0)

        # Row 2: Edit name & Refresh links
        self.links_row = ctk.CTkFrame(self, fg_color=theme["bg"], corner_radius=0)
        self.links_row.grid(row=2, column=0, sticky="w", pady=(6, 0))

        self.btn_edit = ctk.CTkButton(
            self.links_row,
            text="\uE70F  Edit name",
            width=0,
            height=24,
            corner_radius=4,
            fg_color="transparent",
            hover_color=theme["tile"],
            text_color=theme["text_sec"],
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            command=on_edit_name,
        )
        self.btn_edit.pack(side="left", padx=(0, 14))

        self.btn_refresh = ctk.CTkButton(
            self.links_row,
            text="\uE72C  Refresh",
            width=0,
            height=24,
            corner_radius=4,
            fg_color="transparent",
            hover_color=theme["tile"],
            text_color=theme["text_sec"],
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            command=on_refresh,
        )
        self.btn_refresh.pack(side="left")

    def set_title(self, title: str):
        self._raw_title = title
        self._refresh_title_truncation()

    def _refresh_title_truncation(self):
        avail = max(160, self._content_width - (150 if self._mode != "narrow" else 60))
        max_chars = max(12, int(avail / 13))
        new_txt = truncate_text(self._raw_title, max_chars)
        if new_txt != getattr(self, "_last_title_txt", None):
            self._last_title_txt = new_txt
            self._title_var.set(new_txt)

    def apply_layout(self, mode: str, content_width: int):
        prev_mode = getattr(self, "_last_applied_mode", None)
        self._mode = mode
        self._content_width = content_width

        if (mode == "narrow") != (prev_mode == "narrow"):
            self._last_applied_mode = mode
            if mode == "narrow":
                self.btn_drawer.pack(side="left", padx=(0, 8), before=self.lbl_title)
                self.status_wrap.pack_forget()
                self.wrapped_status_row.grid(row=1, column=0, sticky="w", pady=(4, 0))
                self.status_wrap.pack(in_=self.wrapped_status_row, side="left")
            else:
                self.btn_drawer.pack_forget()
                self.wrapped_status_row.grid_forget()
                self.status_wrap.pack_forget()
                self.status_wrap.pack(in_=self.top_row, side="left", padx=(14, 0), pady=(6, 0))
        else:
            self._last_applied_mode = mode

        self._refresh_title_truncation()

    def update_connection_state(self, connected: bool):
        self._connected = connected
        t = self._theme
        if connected:
            self.lbl_dot.configure(text_color=t["status_ok"])
            self._status_var.set("Connected")
            self.lbl_status.configure(text_color=t["text"])
        else:
            self.lbl_dot.configure(text_color=t["text_sec"])
            self._status_var.set("Disconnected")
            self.lbl_status.configure(text_color=t["text_sec"])

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        bg = theme["bg"]
        self.configure(fg_color=bg)
        self.top_row.configure(fg_color=bg)
        self.status_wrap.configure(fg_color=bg)
        self.wrapped_status_row.configure(fg_color=bg)
        self.links_row.configure(fg_color=bg)
        self.btn_drawer.configure(fg_color=bg, hover_color=theme["tile"], text_color=theme["text"])
        self.lbl_title.configure(fg_color=bg, text_color=theme["text"])
        self.lbl_dot.configure(fg_color=bg)
        self.lbl_status.configure(fg_color=bg)
        self.lbl_title.configure(text_color=theme["text"])
        self.btn_edit.configure(hover_color=theme["tile"], text_color=theme["text_sec"])
        self.btn_refresh.configure(hover_color=theme["tile"], text_color=theme["text_sec"])
        self.update_connection_state(self._connected)
