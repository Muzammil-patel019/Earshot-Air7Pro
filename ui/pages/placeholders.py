"""
Responsive Placeholder & Info Pages: Equalizer, Device controls, Connections (Coming soon),
plus Device details and About.
"""

from typing import Dict, List, Tuple
import customtkinter as ctk

from ui.theme import FONT_DISPLAY, FONT_TEXT, FONT_SMALL, FONT_ICONS
from ui.layout import truncate_text


class PlaceholderPage(ctk.CTkFrame):
    def __init__(
        self,
        parent,
        theme: Dict[str, str],
        icon: str,
        title: str,
        description: str,
    ):
        super().__init__(parent, fg_color=theme["bg"], corner_radius=0)
        self._theme = theme

        self.card = ctk.CTkFrame(
            self,
            fg_color=theme["card"],
            corner_radius=0,
            border_width=1,
            border_color=theme["border"],
        )
        self.card.pack(fill="both", expand=True, pady=(4, 12))

        inner = ctk.CTkFrame(self.card, fg_color="transparent")
        inner.pack(expand=True, padx=24, pady=40)

        self.lbl_icon = ctk.CTkLabel(
            inner,
            text=icon,
            font=ctk.CTkFont(family=FONT_ICONS, size=34),
            text_color=theme["accent"],
        )
        self.lbl_icon.pack(pady=(0, 10))

        self.lbl_title = ctk.CTkLabel(
            inner,
            text=title,
            font=ctk.CTkFont(family=FONT_DISPLAY, size=18, weight="bold"),
            text_color=theme["text"],
        )
        self.lbl_title.pack(pady=(0, 4))

        self.lbl_badge = ctk.CTkLabel(
            inner,
            text="Coming soon",
            font=ctk.CTkFont(family=FONT_SMALL, size=11, weight="bold"),
            text_color=theme["accent_text"],
            fg_color=theme["accent"],
            corner_radius=4,
            padx=10,
            pady=2,
        )
        self.lbl_badge.pack(pady=(4, 10))

        self.lbl_desc = ctk.CTkLabel(
            inner,
            text=description,
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            text_color=theme["text_sec"],
            justify="center",
            wraplength=420,
        )
        self.lbl_desc.pack()

    def apply_layout(self, mode: str, content_width: int):
        self.lbl_desc.configure(wraplength=max(200, content_width - 80))

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        self.configure(fg_color=theme["bg"])
        self.card.configure(fg_color=theme["card"], border_color=theme["border"])
        self.lbl_icon.configure(text_color=theme["accent"])
        self.lbl_title.configure(text_color=theme["text"])
        self.lbl_badge.configure(fg_color=theme["accent"], text_color=theme["accent_text"])
        self.lbl_desc.configure(text_color=theme["text_sec"])


class InfoListPage(ctk.CTkFrame):
    """Clean responsive key-value WinUI 3 info card for Device details & About."""

    def __init__(
        self,
        parent,
        theme: Dict[str, str],
        section_title: str,
        rows: List[Tuple[str, str]],
    ):
        super().__init__(parent, fg_color="transparent")
        self._theme = theme
        self._row_data: List[Tuple[ctk.CTkLabel, ctk.CTkLabel, str]] = []
        self._dividers: List[ctk.CTkFrame] = []

        self.card = ctk.CTkFrame(
            self,
            fg_color=theme["card"],
            corner_radius=8,
            border_width=1,
            border_color=theme["border"],
        )
        self.card.pack(fill="x", pady=(4, 12))

        self.lbl_sec = ctk.CTkLabel(
            self.card,
            text=section_title,
            font=ctk.CTkFont(family=FONT_TEXT, size=13, weight="bold"),
            text_color=theme["text"],
        )
        self.lbl_sec.pack(anchor="w", padx=16, pady=(14, 10))

        for i, (k, v) in enumerate(rows):
            if i > 0:
                div = ctk.CTkFrame(self.card, height=1, fg_color=theme["border"])
                div.pack(fill="x", padx=16)
                self._dividers.append(div)

            r = ctk.CTkFrame(self.card, fg_color="transparent")
            r.pack(fill="x", padx=16, pady=10)

            lk = ctk.CTkLabel(
                r,
                text=k,
                font=ctk.CTkFont(family=FONT_TEXT, size=12),
                text_color=theme["text_sec"],
                anchor="w",
            )
            lk.pack(side="left")

            lv = ctk.CTkLabel(
                r,
                text=v,
                font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
                text_color=theme["text"],
                anchor="e",
            )
            lv.pack(side="right")
            self._row_data.append((lk, lv, v))

        ctk.CTkFrame(self.card, height=4, fg_color="transparent").pack()

    def apply_layout(self, mode: str, content_width: int):
        avail_chars = max(14, int((content_width - 170) / 7))
        for _, lv, raw_val in self._row_data:
            lv.configure(text=truncate_text(raw_val, avail_chars))

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        self.configure(fg_color=theme["bg"])
        self.card.configure(fg_color=theme["card"], border_color=theme["border"])
        self.lbl_sec.configure(text_color=theme["text"])
        for div in self._dividers:
            div.configure(fg_color=theme["border"])
        for lk, lv, _ in self._row_data:
            lk.configure(text_color=theme["text_sec"])
            lv.configure(text_color=theme["text"])
