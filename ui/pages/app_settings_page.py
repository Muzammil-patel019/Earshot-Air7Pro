"""
App Settings Page: Start with Windows toggle, tray minimize, reconnect, and exit.
"""

import os
import sys
import winreg
from typing import Callable, Dict
import customtkinter as ctk

from ui.theme import FONT_TEXT, FONT_SMALL


class AppSettingsPage(ctk.CTkFrame):
    def __init__(
        self,
        parent,
        theme: Dict[str, str],
        on_hide_to_tray: Callable[[], None],
        on_reconnect: Callable[[], None],
        on_exit_app: Callable[[], None],
    ):
        super().__init__(parent, fg_color=theme["bg"], corner_radius=0)
        self._theme = theme

        # Card 1: Startup
        self.startup_card = ctk.CTkFrame(
            self,
            fg_color=theme["card"],
            corner_radius=0,
            border_width=1,
            border_color=theme["border"],
        )
        self.startup_card.pack(fill="x", pady=(4, 10))

        row = ctk.CTkFrame(self.startup_card, fg_color="transparent")
        row.pack(fill="x", padx=16, pady=14)

        left = ctk.CTkFrame(row, fg_color="transparent")
        left.pack(side="left", fill="x", expand=True)

        self.lbl_startup = ctk.CTkLabel(
            left,
            text="Start with Windows",
            font=ctk.CTkFont(family=FONT_TEXT, size=13, weight="bold"),
            text_color=theme["text"],
            anchor="w",
        )
        self.lbl_startup.pack(anchor="w")

        self.lbl_startup_sub = ctk.CTkLabel(
            left,
            text="Launch automatically in the system tray on sign-in",
            font=ctk.CTkFont(family=FONT_SMALL, size=11),
            text_color=theme["text_sec"],
            anchor="w",
        )
        self.lbl_startup_sub.pack(anchor="w")

        self.switch_startup = ctk.CTkSwitch(
            row,
            text="",
            width=40,
            progress_color=theme["accent"],
            button_color="#FFFFFF",
            button_hover_color="#E5E5E5",
            fg_color=theme["switch_off"],
            switch_width=40,
            switch_height=20,
            command=self._toggle_startup,
        )
        self.switch_startup.pack(side="right")
        if self._check_startup():
            self.switch_startup.select()

        # Card 2: Tray & Connection Actions
        self.actions_card = ctk.CTkFrame(
            self,
            fg_color=theme["card"],
            corner_radius=8,
            border_width=1,
            border_color=theme["border"],
        )
        self.actions_card.pack(fill="x", pady=(0, 10))

        self.lbl_actions = ctk.CTkLabel(
            self.actions_card,
            text="Window & connection",
            font=ctk.CTkFont(family=FONT_TEXT, size=13, weight="bold"),
            text_color=theme["text"],
        )
        self.lbl_actions.pack(anchor="w", padx=16, pady=(14, 10))

        self._btns_stacked = None
        self.btn_row = ctk.CTkFrame(self.actions_card, fg_color="transparent")
        self.btn_row.pack(fill="x", padx=16, pady=(0, 14))

        self.btn_tray = ctk.CTkButton(
            self.btn_row,
            text="Hide to Tray",
            width=0,
            height=34,
            corner_radius=4,
            fg_color=theme["tile"],
            hover_color=theme["tile_hover"],
            border_width=1,
            border_color=theme["tile_border"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
            command=on_hide_to_tray,
        )

        self.btn_reconnect = ctk.CTkButton(
            self.btn_row,
            text="Reconnect",
            width=0,
            height=34,
            corner_radius=4,
            fg_color=theme["tile"],
            hover_color=theme["tile_hover"],
            border_width=1,
            border_color=theme["tile_border"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
            command=on_reconnect,
        )

        self.btn_exit = ctk.CTkButton(
            self.btn_row,
            text="Exit App",
            width=0,
            height=34,
            corner_radius=4,
            fg_color=theme["tile"],
            hover_color=theme["tile_hover"],
            border_width=1,
            border_color=theme["tile_border"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
            command=on_exit_app,
        )

        self.apply_layout("wide", 660)

    def apply_layout(self, mode: str, content_width: int):
        self.lbl_startup_sub.configure(wraplength=max(180, content_width - 120))
        stack = content_width < 460
        if stack == self._btns_stacked:
            return
        self._btns_stacked = stack
        btns = (self.btn_tray, self.btn_reconnect, self.btn_exit)
        for b in btns:
            b.grid_forget()
        for c in range(3):
            self.btn_row.grid_columnconfigure(c, weight=0, uniform="")

        if stack:
            self.btn_row.grid_columnconfigure(0, weight=1)
            for r, b in enumerate(btns):
                b.grid(row=r, column=0, sticky="ew", pady=(0 if r == 0 else 6, 0))
        else:
            for c in range(3):
                self.btn_row.grid_columnconfigure(c, weight=1, uniform="app_btn")
            for c, b in enumerate(btns):
                pad_l = 0 if c == 0 else 5
                pad_r = 0 if c == 2 else 5
                b.grid(row=0, column=c, sticky="ew", padx=(pad_l, pad_r))

    def _check_startup(self) -> bool:
        key_path = r"Software\Microsoft\Windows\CurrentVersion\Run"
        try:
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, key_path, 0, winreg.KEY_READ) as key:
                winreg.QueryValueEx(key, "RealmeBudsControl")
                return True
        except FileNotFoundError:
            return False

    def _toggle_startup(self):
        key_path = r"Software\Microsoft\Windows\CurrentVersion\Run"
        if getattr(sys, "frozen", False):
            cmd_val = f'"{sys.executable}"'
        else:
            pythonw_path = sys.executable.replace("python.exe", "pythonw.exe")
            app_path = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "app.py"))
            cmd_val = f'"{pythonw_path}" "{app_path}"'
        try:
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, key_path, 0, winreg.KEY_ALL_ACCESS) as key:
                if self.switch_startup.get():
                    winreg.SetValueEx(key, "RealmeBudsControl", 0, winreg.REG_SZ, cmd_val)
                else:
                    try:
                        winreg.DeleteValue(key, "RealmeBudsControl")
                    except FileNotFoundError:
                        pass
        except Exception as e:
            print(f"[AppSettings] Failed to toggle startup: {e}")

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        self.configure(fg_color=theme["bg"])
        self.startup_card.configure(fg_color=theme["card"], border_color=theme["border"])
        self.lbl_startup.configure(text_color=theme["text"])
        self.lbl_startup_sub.configure(text_color=theme["text_sec"])
        self.switch_startup.configure(progress_color=theme["accent"], fg_color=theme["switch_off"])

        self.actions_card.configure(fg_color=theme["card"], border_color=theme["border"])
        self.lbl_actions.configure(text_color=theme["text"])
        for btn in (self.btn_tray, self.btn_reconnect, self.btn_exit):
            btn.configure(
                fg_color=theme["tile"],
                hover_color=theme["tile_hover"],
                border_color=theme["tile_border"],
                text_color=theme["text"],
            )
