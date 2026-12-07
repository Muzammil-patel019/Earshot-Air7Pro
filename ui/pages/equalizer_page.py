"""
Responsive Equalizer Page:
- Master Tuning presets (Balanced, Bass Boost, Serenade, Clear Vocals, Custom)
- 6-band interactive sliders (-6 dB to +6 dB) with live dB readouts & Reset
- Persistent settings in %LocalAppData% + live Windows output via Equalizer APO
"""

import tkinter as tk
from typing import Callable, Dict, List, Optional
import customtkinter as ctk

from ui.theme import FONT_TEXT, FONT_SMALL, FONT_ICONS
from ui.eq_backend import EQ_BANDS, EQ_PRESETS, EqualizerBackend


class EqualizerPage(ctk.CTkFrame):
    def __init__(
        self,
        parent,
        theme: Dict[str, str],
        on_preset_change: Optional[Callable[[str], None]] = None,
    ):
        super().__init__(parent, fg_color=theme["bg"], corner_radius=0)
        self._theme = theme
        self._on_preset_change = on_preset_change
        self._backend = EqualizerBackend()
        saved = self._backend.load_settings()
        self._current_preset: str = saved["preset"]
        self._gains: List[float] = list(saved["gains"])
        self._suppress_slider_cb = False
        self._presets_wrapped = None
        self._bands_2rows = None
        self._info_popup: Optional[tk.Toplevel] = None
        self._apo_active = False
        self._apo_status_text = ""

        # ── Presets Card ─────────────────────────────────────────────────────
        self.presets_card = ctk.CTkFrame(
            self,
            fg_color=theme["card"],
            corner_radius=0,
            border_width=1,
            border_color=theme["border"],
        )
        self.presets_card.pack(fill="x", pady=(4, 12))

        presets_hdr = ctk.CTkFrame(self.presets_card, fg_color="transparent")
        presets_hdr.pack(fill="x", padx=16, pady=(12, 8))

        self.lbl_presets = ctk.CTkLabel(
            presets_hdr,
            text="Sound profile",
            font=ctk.CTkFont(family=FONT_TEXT, size=13, weight="bold"),
            text_color=theme["text"],
        )
        self.lbl_presets.pack(side="left")

        self.btn_eq_info = ctk.CTkButton(
            presets_hdr,
            text="\uE946",
            width=26,
            height=26,
            corner_radius=4,
            fg_color="transparent",
            hover_color=theme["tile"],
            text_color=theme["text_sec"],
            font=ctk.CTkFont(family=FONT_ICONS, size=14),
            command=self._toggle_info_popup,
        )
        self.btn_eq_info.pack(side="right")

        self.presets_row = ctk.CTkFrame(
            self.presets_card,
            fg_color=theme["sub_card"],
            corner_radius=0,
            border_width=1,
            border_color=theme["border"],
        )
        self.presets_row.pack(fill="x", padx=14, pady=(0, 14))

        self._preset_buttons: Dict[str, ctk.CTkButton] = {}
        for name in EQ_PRESETS:
            btn = ctk.CTkButton(
                self.presets_row,
                text=name,
                width=0,
                height=32,
                corner_radius=4,
                fg_color="transparent",
                hover_color=theme["tile"],
                text_color=theme["text_sec"],
                border_width=0,
                font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
                command=lambda n=name: self._select_preset(n),
            )
            self._preset_buttons[name] = btn

        # ── 6-Band Sliders Card ──────────────────────────────────────────────
        self.bands_card = ctk.CTkFrame(
            self,
            fg_color=theme["card"],
            corner_radius=0,
            border_width=1,
            border_color=theme["border"],
        )
        self.bands_card.pack(fill="x", pady=(0, 12))

        top_bar = ctk.CTkFrame(self.bands_card, fg_color="transparent")
        top_bar.pack(fill="x", padx=16, pady=(14, 8))

        self.lbl_bands = ctk.CTkLabel(
            top_bar,
            text="6-band equalizer",
            font=ctk.CTkFont(family=FONT_TEXT, size=13, weight="bold"),
            text_color=theme["text"],
        )
        self.lbl_bands.pack(side="left")

        self.btn_reset = ctk.CTkButton(
            top_bar,
            text="Reset",
            width=64,
            height=26,
            corner_radius=4,
            fg_color=theme["tile"],
            hover_color=theme["tile_hover"],
            border_width=1,
            border_color=theme["tile_border"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_SMALL, size=11, weight="bold"),
            command=self._reset_flat,
        )
        self.btn_reset.pack(side="right")

        self.bands_grid = ctk.CTkFrame(self.bands_card, fg_color="transparent")
        self.bands_grid.pack(fill="x", padx=12, pady=(4, 16))

        self._band_frames: List[ctk.CTkFrame] = []
        self._band_val_labels: List[ctk.CTkLabel] = []
        self._band_sliders: List[ctk.CTkSlider] = []
        self._band_freq_labels: List[ctk.CTkLabel] = []

        for idx, (_, freq_label) in enumerate(EQ_BANDS):
            col = ctk.CTkFrame(self.bands_grid, fg_color="transparent")
            val_lbl = ctk.CTkLabel(
                col,
                text=self._fmt_db(self._gains[idx]),
                font=ctk.CTkFont(family=FONT_SMALL, size=11, weight="bold"),
                text_color=theme["text"],
            )
            val_lbl.pack(pady=(2, 6))

            slider = ctk.CTkSlider(
                col,
                from_=-6.0,
                to=6.0,
                number_of_steps=24,
                orientation="vertical",
                height=130,
                width=18,
                progress_color=theme["accent"],
                button_color=theme["accent"],
                button_hover_color=theme["accent_hover"],
                fg_color=theme["tile"],
                command=lambda val, i=idx: self._on_slider_change(i, val),
            )
            slider.set(self._gains[idx])
            slider.pack(pady=(0, 6))

            freq_lbl = ctk.CTkLabel(
                col,
                text=freq_label,
                font=ctk.CTkFont(family=FONT_SMALL, size=11),
                text_color=theme["text_sec"],
            )
            freq_lbl.pack()

            self._band_frames.append(col)
            self._band_val_labels.append(val_lbl)
            self._band_sliders.append(slider)
            self._band_freq_labels.append(freq_lbl)

        self._refresh_preset_styles()
        self._apply_to_backend()
        self.apply_layout("wide", 660)

    @staticmethod
    def _fmt_db(val: float) -> str:
        v = round(float(val), 1)
        if abs(v) < 0.05:
            return "0.0 dB"
        return f"+{v:.1f} dB" if v > 0 else f"{v:.1f} dB"

    def _select_preset(self, name: str):
        self._current_preset = name
        if name != "Custom":
            self._gains = list(EQ_PRESETS[name])
            self._suppress_slider_cb = True
            for i, g in enumerate(self._gains):
                self._band_sliders[i].set(g)
                self._band_val_labels[i].configure(text=self._fmt_db(g))
            self._suppress_slider_cb = False
        self._refresh_preset_styles()
        self._backend.save_settings(self._current_preset, self._gains)
        self._apply_to_backend()
        if self._on_preset_change:
            self._on_preset_change(self._current_preset)

    def _reset_flat(self):
        self._select_preset("Balanced")

    def _on_slider_change(self, idx: int, val: float):
        if self._suppress_slider_cb:
            return
        snapped = round(float(val) * 2.0) / 2.0
        self._gains[idx] = snapped
        self._band_val_labels[idx].configure(text=self._fmt_db(snapped))
        if self._current_preset != "Custom":
            self._current_preset = "Custom"
            self._refresh_preset_styles()
            if self._on_preset_change:
                self._on_preset_change(self._current_preset)
        self._backend.save_settings(self._current_preset, self._gains)
        self._apply_to_backend()

    def _apply_to_backend(self):
        ok, msg = self._backend.apply_gains(self._gains)
        self._apo_active = ok
        if ok:
            self._apo_status_text = (
                "Active via Equaliser APO - Changes apply live to Windows Audio Output."
            )
        else:
            self._apo_status_text = (
                f"{msg} - Install Equaliser APO to apply changes live to Windows Audio Output."
            )

    def _close_info_popup(self, _=None):
        if self._info_popup is not None:
            try:
                self._info_popup.destroy()
            except Exception:
                pass
            self._info_popup = None

    def _toggle_info_popup(self):
        if self._info_popup is not None:
            self._close_info_popup()
            return

        self._apply_to_backend()
        t = self._theme
        pop = tk.Toplevel(self)
        pop.wm_overrideredirect(True)
        pop.configure(bg=t["border"])

        box = tk.Frame(pop, bg=t["card"], padx=12, pady=9)
        box.pack(padx=1, pady=1)

        dot_color = "#16A34A" if t.get("mode") == "light" else "#22C55E"
        lbl = tk.Label(
            box,
            text=self._apo_status_text,
            font=(FONT_SMALL, 9),
            bg=t["card"],
            fg=dot_color if self._apo_active else t["text_sec"],
            wraplength=280,
            justify="left",
        )
        lbl.pack(anchor="w")

        pop.update_idletasks()
        pw = pop.winfo_reqwidth()
        ph = pop.winfo_reqheight()
        sw = pop.winfo_screenwidth()
        bx = self.btn_eq_info.winfo_rootx() + self.btn_eq_info.winfo_width() + 8
        if bx + pw > sw - 8:
            bx = max(8, sw - pw - 8)
        by = self.btn_eq_info.winfo_rooty() + (self.btn_eq_info.winfo_height() - ph) // 2
        pop.wm_geometry(f"+{max(0, bx)}+{max(0, by)}")
        pop.focus_force()
        pop.bind("<FocusOut>", self._close_info_popup)
        pop.bind("<Escape>", self._close_info_popup)
        self._info_popup = pop

    def _refresh_preset_styles(self):
        t = self._theme
        for name, btn in self._preset_buttons.items():
            if name == self._current_preset:
                btn.configure(
                    fg_color=t["accent"],
                    hover_color=t["accent_hover"],
                    text_color=t["accent_text"],
                )
            else:
                btn.configure(
                    fg_color="transparent",
                    hover_color=t["tile"],
                    text_color=t["text_sec"],
                )

    def apply_layout(self, mode: str, content_width: int):
        wrap_presets = content_width < 520
        two_rows = content_width < 500

        if wrap_presets != self._presets_wrapped:
            self._presets_wrapped = wrap_presets
            for btn in self._preset_buttons.values():
                btn.grid_forget()
            for c in range(5):
                self.presets_row.grid_columnconfigure(c, weight=0, uniform="")

            names = list(EQ_PRESETS.keys())
            if wrap_presets:
                for c in range(3):
                    self.presets_row.grid_columnconfigure(c, weight=1, uniform="eq_pre3")
                for idx, name in enumerate(names):
                    r, c = divmod(idx, 3)
                    self._preset_buttons[name].grid(
                        row=r, column=c, sticky="ew", padx=3, pady=3
                    )
            else:
                for c in range(5):
                    self.presets_row.grid_columnconfigure(c, weight=1, uniform="eq_pre5")
                for c, name in enumerate(names):
                    self._preset_buttons[name].grid(
                        row=0, column=c, sticky="ew", padx=3, pady=4
                    )

        if two_rows != self._bands_2rows:
            self._bands_2rows = two_rows
            for col in self._band_frames:
                col.grid_forget()
            for c in range(6):
                self.bands_grid.grid_columnconfigure(c, weight=0, uniform="")

            if two_rows:
                for c in range(3):
                    self.bands_grid.grid_columnconfigure(c, weight=1, uniform="eq_band3")
                for idx, col in enumerate(self._band_frames):
                    r, c = divmod(idx, 3)
                    col.grid(row=r, column=c, sticky="n", pady=(4, 8))
            else:
                for c in range(6):
                    self.bands_grid.grid_columnconfigure(c, weight=1, uniform="eq_band6")
                for c, col in enumerate(self._band_frames):
                    col.grid(row=0, column=c, sticky="n", pady=4)

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        self.configure(fg_color=theme["bg"])
        self.presets_card.configure(fg_color=theme["card"], border_color=theme["border"])
        self.lbl_presets.configure(text_color=theme["text"])
        self.btn_eq_info.configure(hover_color=theme["tile"], text_color=theme["text_sec"])
        self.presets_row.configure(fg_color=theme["sub_card"], border_color=theme["border"])

        self.bands_card.configure(fg_color=theme["card"], border_color=theme["border"])
        self.lbl_bands.configure(text_color=theme["text"])
        self.btn_reset.configure(
            fg_color=theme["tile"],
            hover_color=theme["tile_hover"],
            border_color=theme["tile_border"],
            text_color=theme["text"],
        )
        for i in range(len(self._band_frames)):
            self._band_val_labels[i].configure(text_color=theme["text"])
            self._band_freq_labels[i].configure(text_color=theme["text_sec"])
            self._band_sliders[i].configure(
                progress_color=theme["accent"],
                button_color=theme["accent"],
                button_hover_color=theme["accent_hover"],
                fg_color=theme["tile"],
            )

        self._close_info_popup()
        self._refresh_preset_styles()
        self._apply_to_backend()
