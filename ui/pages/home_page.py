"""
Windows 11 Settings-style Responsive Home Page:
- Normal view (1-column centered cards)
- Maximized / ultra-wide view (2-column Windows 11 Settings card grid)
- Small / narrow view (compact header + 1-column stacked cards)
- Preserves pre-rendered hero_buds.png cache, green charging icons, and cached case battery.
"""

import os
import json
from typing import Callable, Dict, Optional
from PIL import Image
import customtkinter as ctk

from buds_protocol import ANCMode
from ui.theme import FONT_TEXT, FONT_SMALL, FONT_ICONS
from ui.layout import truncate_text
from ui.eq_backend import EqualizerBackend


MODE_TO_DROPDOWN = {
    ANCMode.ANC_SMART: "Cancelling - Smart",
    ANCMode.ANC_MAX: "Cancelling - Max",
    ANCMode.ANC_MODERATE: "Cancelling - Moderate",
    ANCMode.ANC_MILD: "Cancelling - Mild",
    ANCMode.TRANSPARENCY: "Transparency",
    ANCMode.OFF: "Off",
}
DROPDOWN_TO_MODE = {v: k for k, v in MODE_TO_DROPDOWN.items()}


class HomePage(ctk.CTkFrame):
    def __init__(
        self,
        parent,
        theme: Dict[str, str],
        base_dir: str,
        on_mode_select: Callable[[ANCMode], None],
        on_navigate: Optional[Callable[[str], None]] = None,
    ):
        super().__init__(parent, fg_color=theme["bg"], corner_radius=0)
        self._theme = theme
        self._on_mode_select = on_mode_select
        self._on_navigate = on_navigate
        self._last_batt: dict = {}
        self._current_mode = ANCMode.OFF
        self._is_connected = False
        self._case_cache_path = os.path.join(
            os.environ.get("LOCALAPPDATA", os.path.expanduser(r"~\AppData\Local")),
            "Realme Buds Air 7",
            "last_battery.json",
        )
        self._cached_case_pct: Optional[int] = self._load_cached_case()
        self._eq_backend = EqualizerBackend()
        self._mode = "wide"
        self._content_width = 660
        self._last_cols = None
        self._last_summary_horiz = None
        self._last_hero_bucket = None

        # Pre-render hero_buds.png at fixed sizes (never resize during drag)
        self._hero_cache: Dict[int, ctk.CTkImage] = {}
        hero_path = os.path.join(base_dir, "hero_buds.png")
        if os.path.exists(hero_path):
            pil_hero = Image.open(hero_path)
            orig_w, orig_h = pil_hero.size
            aspect = orig_w / orig_h
            for bucket in (72, 92, 112):
                bh = bucket
                bw = max(1, int(bh * aspect))
                self._hero_cache[bucket] = ctk.CTkImage(
                    light_image=pil_hero,
                    dark_image=pil_hero,
                    size=(bw, bh),
                )

        # ── Top Device Summary Strip (matches Win11 Settings Home header) ──
        self.summary_strip = ctk.CTkFrame(self, fg_color="transparent")

        self.summary_left = ctk.CTkFrame(self.summary_strip, fg_color="transparent")
        self.summary_left.pack(side="left", fill="x", expand=True)

        self.lbl_hero = ctk.CTkLabel(self.summary_left, text="")
        self.lbl_hero.pack(side="left", padx=(0, 14))

        self.summary_meta = ctk.CTkFrame(self.summary_left, fg_color="transparent")
        self.summary_meta.pack(side="left", fill="x")

        self.lbl_device_sub = ctk.CTkLabel(
            self.summary_meta,
            text="realme Buds Air 7",
            font=ctk.CTkFont(family=FONT_TEXT, size=14, weight="bold"),
            text_color=theme["text"],
            anchor="w",
        )
        self.lbl_device_sub.pack(anchor="w")

        self.lbl_fw_sub = ctk.CTkLabel(
            self.summary_meta,
            text="Firmware v1.1.0.66",
            font=ctk.CTkFont(family=FONT_SMALL, size=11),
            text_color=theme["text_sec"],
            anchor="w",
        )
        self.lbl_fw_sub.pack(anchor="w", pady=(1, 0))

        self.summary_right = ctk.CTkFrame(self.summary_strip, fg_color="transparent")
        self.summary_right.pack(side="right", padx=(12, 0))

        self.pill_conn = self._make_summary_stat(
            self.summary_right, "\uE702", "Bluetooth", "Disconnected"
        )
        self.pill_conn.pack(side="left", padx=(0, 20))

        self.pill_anc = self._make_summary_stat(
            self.summary_right, "\uE995", "Noise control", "Off"
        )
        self.pill_anc.pack(side="left")

        # ── Card 1: Battery levels (Recommended settings style rows) ─────────
        self.card_battery = self._make_card(
            "Battery levels",
            "Live charge status for earbuds and charging case",
        )
        self.lbl_batt_left = self._make_batt_row(self.card_battery, "\uE7F6", "Left earbud")
        self.div_b1 = self._make_divider(self.card_battery)
        self.lbl_batt_right = self._make_batt_row(self.card_battery, "\uE7F6", "Right earbud")
        self.div_b2 = self._make_divider(self.card_battery)
        self.lbl_batt_case = self._make_batt_row(self.card_battery, "\uE83F", "Charging case")
        if self._cached_case_pct is not None:
            self.lbl_batt_case._val_var.set(f"{self._cached_case_pct}%")

        # ── Card 2: Noise Control ────────────────────────────────────────────
        self.card_noise = self._make_card(
            "Noise control",
            "Switch active noise cancellation or transparency",
        )
        nc_row = ctk.CTkFrame(self.card_noise, fg_color="transparent")
        nc_row.pack(fill="x", padx=16, pady=(6, 10))

        self.lbl_nc_row = ctk.CTkLabel(
            nc_row,
            text="Active mode",
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            text_color=theme["text"],
            anchor="w",
        )
        self.lbl_nc_row.pack(side="left")

        self.var_mode = ctk.StringVar(value="Off")
        self.dropdown_mode = ctk.CTkOptionMenu(
            nc_row,
            values=list(DROPDOWN_TO_MODE.keys()),
            variable=self.var_mode,
            width=175,
            height=30,
            corner_radius=4,
            fg_color=theme["tile"],
            button_color=theme["tile"],
            button_hover_color=theme["tile_hover"],
            dropdown_fg_color=theme["card"],
            dropdown_hover_color=theme["tile_hover"],
            dropdown_text_color=theme["text"],
            text_color=theme["text"],
            font=ctk.CTkFont(family=FONT_SMALL, size=11),
            command=self._on_dropdown_change,
        )
        self.dropdown_mode.pack(side="right")

        self.div_nc = self._make_divider(self.card_noise)
        self.link_noise = self._make_nav_row(
            self.card_noise,
            "All noise control settings",
            lambda: self._go("noise_control"),
        )

        # ── Card 3: Sound & Equalizer ────────────────────────────────────────
        self.card_eq = self._make_card(
            "Equalizer",
            "6-band Windows audio profile via Equalizer APO",
        )
        eq_row = ctk.CTkFrame(self.card_eq, fg_color="transparent")
        eq_row.pack(fill="x", padx=16, pady=(6, 10))

        self.lbl_eq_title = ctk.CTkLabel(
            eq_row,
            text="Active profile",
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            text_color=theme["text"],
            anchor="w",
        )
        self.lbl_eq_title.pack(side="left")

        eq_saved = self._eq_backend.load_settings()
        self.lbl_eq_val = ctk.CTkLabel(
            eq_row,
            text=eq_saved.get("preset", "Balanced"),
            font=ctk.CTkFont(family=FONT_SMALL, size=11, weight="bold"),
            text_color=theme["accent"],
            fg_color=theme["card"],
            anchor="e",
        )
        self.lbl_eq_val.pack(side="right")

        self.div_eq = self._make_divider(self.card_eq)
        self.link_eq = self._make_nav_row(
            self.card_eq,
            "Customize presets & 6-band EQ",
            lambda: self._go("equalizer"),
        )

        # ── Card 4: Device & Protocol ────────────────────────────────────────
        self.card_info = self._make_card(
            "Device details",
            "Hardware & Bluetooth connection status",
        )
        self.row_proto = self._make_kv_row(self.card_info, "Protocol", "OPOv1 Serial / RFCOMM")
        self.div_inf = self._make_divider(self.card_info)
        self.link_details = self._make_nav_row(
            self.card_info,
            "View full device details",
            lambda: self._go("device_details"),
        )

        self.apply_layout("wide", 660)

    def _go(self, key: str):
        if self._on_navigate:
            self._on_navigate(key)

    def _make_summary_stat(self, parent, icon: str, title: str, subtitle: str):
        t = self._theme
        box = ctk.CTkFrame(parent, fg_color="transparent")
        lbl_ic = ctk.CTkLabel(
            box,
            text=icon,
            font=ctk.CTkFont(family=FONT_ICONS, size=16),
            text_color=t["accent"],
        )
        lbl_ic.pack(side="left", padx=(0, 8))
        txt = ctk.CTkFrame(box, fg_color="transparent")
        txt.pack(side="left")
        lbl_t = ctk.CTkLabel(
            txt,
            text=title,
            font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
            text_color=t["text"],
            anchor="w",
        )
        lbl_t.pack(anchor="w")
        sub_var = ctk.StringVar(value=subtitle)
        lbl_s = ctk.CTkLabel(
            txt,
            textvariable=sub_var,
            font=ctk.CTkFont(family=FONT_SMALL, size=10),
            text_color=t["text_sec"],
            fg_color=t["bg"],
            anchor="w",
        )
        lbl_s.pack(anchor="w")
        box._lbl_ic = lbl_ic
        box._lbl_t = lbl_t
        box._lbl_s = lbl_s
        box._sub_var = sub_var
        return box

    def _make_card(self, title: str, subtitle: str):
        t = self._theme
        card = ctk.CTkFrame(
            self,
            fg_color=t["card"],
            corner_radius=0,
            border_width=1,
            border_color=t["border"],
        )
        hdr = ctk.CTkFrame(card, fg_color="transparent")
        hdr.pack(fill="x", padx=16, pady=(14, 6))
        lbl_t = ctk.CTkLabel(
            hdr,
            text=title,
            font=ctk.CTkFont(family=FONT_TEXT, size=14, weight="bold"),
            text_color=t["text"],
            anchor="w",
        )
        lbl_t.pack(anchor="w")
        lbl_s = ctk.CTkLabel(
            hdr,
            text=subtitle,
            font=ctk.CTkFont(family=FONT_SMALL, size=11),
            text_color=t["text_sec"],
            anchor="w",
        )
        lbl_s.pack(anchor="w", pady=(1, 0))
        card._lbl_t = lbl_t
        card._lbl_s = lbl_s
        return card

    def _make_divider(self, parent):
        div = ctk.CTkFrame(parent, height=1, fg_color=self._theme["border"])
        div.pack(fill="x", padx=16, pady=2)
        return div

    def _make_batt_row(self, parent, icon: str, name: str):
        t = self._theme
        row = ctk.CTkFrame(parent, fg_color="transparent")
        row.pack(fill="x", padx=16, pady=8)

        lbl_ic = ctk.CTkLabel(
            row,
            text=icon,
            font=ctk.CTkFont(family=FONT_ICONS, size=14),
            text_color=t["text_sec"],
        )
        lbl_ic.pack(side="left", padx=(0, 10))

        lbl_name = ctk.CTkLabel(
            row,
            text=name,
            anchor="w",
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            text_color=t["text"],
        )
        lbl_name.pack(side="left")

        right_wrap = ctk.CTkFrame(row, fg_color="transparent")
        right_wrap.pack(side="right")

        val_var = ctk.StringVar(value="--")
        lbl_val = ctk.CTkLabel(
            right_wrap,
            textvariable=val_var,
            width=44,
            anchor="e",
            font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
            text_color=t["text"],
            fg_color=t["card"],
        )
        lbl_val.pack(side="left")

        chg_color = "#16A34A" if t.get("mode") == "light" else "#22C55E"
        lbl_chg = ctk.CTkLabel(
            right_wrap,
            text="\uE945",
            anchor="w",
            font=ctk.CTkFont(family=FONT_ICONS, size=12),
            text_color=chg_color,
            fg_color=t["card"],
        )

        row._lbl_ic = lbl_ic
        row._lbl_name = lbl_name
        row._lbl_val = lbl_val
        row._val_var = val_var
        row._lbl_chg = lbl_chg
        row._chg_visible = False
        return row

    def _make_kv_row(self, parent, key: str, val: str):
        t = self._theme
        row = ctk.CTkFrame(parent, fg_color="transparent")
        row.pack(fill="x", padx=16, pady=8)
        lbl_k = ctk.CTkLabel(
            row,
            text=key,
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            text_color=t["text"],
            anchor="w",
        )
        lbl_k.pack(side="left")
        lbl_v = ctk.CTkLabel(
            row,
            text=val,
            font=ctk.CTkFont(family=FONT_SMALL, size=11),
            text_color=t["text_sec"],
            anchor="e",
        )
        lbl_v.pack(side="right")
        row._lbl_k = lbl_k
        row._lbl_v = lbl_v
        return row

    def _make_nav_row(self, parent, label: str, command: Callable[[], None]):
        t = self._theme
        btn = ctk.CTkButton(
            parent,
            text=f"{label}    \uE76C",
            height=36,
            corner_radius=6,
            fg_color="transparent",
            hover_color=t["tile"],
            text_color=t["text"],
            font=ctk.CTkFont(family=FONT_TEXT, size=12),
            anchor="w",
            command=command,
        )
        btn.pack(fill="x", padx=8, pady=(2, 8))
        return btn

    @staticmethod
    def _set_charging_indicator(row, is_charging: bool):
        if is_charging and not row._chg_visible:
            row._lbl_chg.pack(side="left", padx=(4, 0))
            row._chg_visible = True
        elif not is_charging and row._chg_visible:
            row._lbl_chg.pack_forget()
            row._chg_visible = False

    def _update_hero_size(self, target_h: int):
        if not self._hero_cache:
            return
        bucket = min(self._hero_cache.keys(), key=lambda b: abs(b - target_h))
        if bucket != self._last_hero_bucket:
            self._last_hero_bucket = bucket
            self.lbl_hero.configure(image=self._hero_cache[bucket])

    def update_eq_preset(self, preset: str):
        self.lbl_eq_val.configure(text=preset)

    def refresh_eq_label(self):
        eq_saved = self._eq_backend.load_settings()
        self.lbl_eq_val.configure(text=eq_saved.get("preset", "Balanced"))

    def apply_layout(self, mode: str, content_width: int):
        self._mode = mode
        self._content_width = content_width

        # Summary strip: hide right stats in very narrow mode to prevent clipping
        summary_horiz = content_width >= 520
        if summary_horiz != self._last_summary_horiz:
            self._last_summary_horiz = summary_horiz
            if summary_horiz:
                self.summary_right.pack(side="right", padx=(12, 0))
            else:
                self.summary_right.pack_forget()

        hero_bucket = 72 if mode == "narrow" else (92 if mode == "medium" else 112)
        self._update_hero_size(hero_bucket)

        # 2-column Windows 11 Settings grid when maximized / ultra-wide (>= 920px content)
        cols = 2 if content_width >= 920 else 1
        if cols != self._last_cols:
            self._last_cols = cols
            for w in (
                self.summary_strip,
                self.card_battery,
                self.card_noise,
                self.card_eq,
                self.card_info,
            ):
                w.grid_forget()
            self.grid_columnconfigure(0, weight=0, uniform="")
            self.grid_columnconfigure(1, weight=0, uniform="")

            if cols == 2:
                self.grid_columnconfigure(0, weight=1, uniform="home_col2")
                self.grid_columnconfigure(1, weight=1, uniform="home_col2")
                self.summary_strip.grid(row=0, column=0, columnspan=2, sticky="ew", pady=(4, 16))
                self.card_battery.grid(row=1, column=0, sticky="new", padx=(0, 8), pady=(0, 12))
                self.card_eq.grid(row=1, column=1, sticky="new", padx=(8, 0), pady=(0, 12))
                self.card_noise.grid(row=2, column=0, sticky="new", padx=(0, 8), pady=(0, 12))
                self.card_info.grid(row=2, column=1, sticky="new", padx=(8, 0), pady=(0, 12))
            else:
                self.grid_columnconfigure(0, weight=1)
                self.summary_strip.grid(row=0, column=0, sticky="ew", pady=(4, 14))
                self.card_battery.grid(row=1, column=0, sticky="ew", pady=(0, 12))
                self.card_noise.grid(row=2, column=0, sticky="ew", pady=(0, 12))
                self.card_eq.grid(row=3, column=0, sticky="ew", pady=(0, 12))
                self.card_info.grid(row=4, column=0, sticky="ew", pady=(0, 12))

    def _on_dropdown_change(self, choice: str):
        mode = DROPDOWN_TO_MODE.get(choice)
        if mode is not None:
            self._on_mode_select(mode)

    def update_connection_state(self, connected: bool):
        self._is_connected = connected
        t = self._theme
        if connected:
            self.pill_conn._sub_var.set("Connected")
            self.pill_conn._lbl_s.configure(
                text_color="#16A34A" if t.get("mode") == "light" else "#22C55E",
            )
        else:
            self.pill_conn._sub_var.set("Disconnected")
            self.pill_conn._lbl_s.configure(
                text_color=t["text_sec"],
            )

    def update_anc_mode(self, mode: ANCMode):
        self._current_mode = mode
        label = MODE_TO_DROPDOWN.get(mode, "Off")
        if self.var_mode.get() != label:
            self.var_mode.set(label)
        self.pill_anc._sub_var.set(mode.label)

    def _load_cached_case(self) -> Optional[int]:
        try:
            if os.path.exists(self._case_cache_path):
                with open(self._case_cache_path, "r", encoding="utf-8") as f:
                    data = json.load(f)
                val = data.get("case")
                if isinstance(val, int) and 0 < val <= 100:
                    return val
        except Exception:
            pass
        return None

    def _save_cached_case(self, val: int):
        try:
            os.makedirs(os.path.dirname(self._case_cache_path), exist_ok=True)
            with open(self._case_cache_path, "w", encoding="utf-8") as f:
                json.dump({"case": int(val)}, f)
        except Exception:
            pass

    def update_battery(self, batt: dict):
        self._last_batt = batt
        for widget, key, chg_key in [
            (self.lbl_batt_left, "left", "charging_left"),
            (self.lbl_batt_right, "right", "charging_right"),
            (self.lbl_batt_case, "case", "charging_case"),
        ]:
            val = batt.get(key)
            if key == "case":
                if val is not None and val > 0:
                    if val != self._cached_case_pct:
                        self._cached_case_pct = val
                        self._save_cached_case(val)
                    widget._val_var.set(f"{val}%")
                    self._set_charging_indicator(widget, bool(batt.get(chg_key)))
                elif self._cached_case_pct is not None:
                    widget._val_var.set(f"{self._cached_case_pct}%")
                    self._set_charging_indicator(widget, False)
                else:
                    widget._val_var.set("--")
                    self._set_charging_indicator(widget, False)
            else:
                if val is not None:
                    widget._val_var.set(f"{val}%")
                    self._set_charging_indicator(widget, bool(batt.get(chg_key)))
                else:
                    widget._val_var.set("--")
                    self._set_charging_indicator(widget, False)

    def clear_battery(self):
        for widget in (self.lbl_batt_left, self.lbl_batt_right):
            widget._val_var.set("--")
            self._set_charging_indicator(widget, False)
        self.lbl_batt_case._val_var.set(
            f"{self._cached_case_pct}%" if self._cached_case_pct is not None else "--"
        )
        self._set_charging_indicator(self.lbl_batt_case, False)

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        self.configure(fg_color=theme["bg"])
        self.lbl_device_sub.configure(text_color=theme["text"])
        self.lbl_fw_sub.configure(text_color=theme["text_sec"])

        for pill in (self.pill_conn, self.pill_anc):
            pill._lbl_ic.configure(text_color=theme["accent"])
            pill._lbl_t.configure(text_color=theme["text"])
            pill._lbl_s.configure(text_color=theme["text_sec"], fg_color=theme["bg"])
        self.update_connection_state(self._is_connected)

        for card in (self.card_battery, self.card_noise, self.card_eq, self.card_info):
            card.configure(fg_color=theme["card"], border_color=theme["border"])
            card._lbl_t.configure(text_color=theme["text"])
            card._lbl_s.configure(text_color=theme["text_sec"])

        for div in (self.div_b1, self.div_b2, self.div_nc, self.div_eq, self.div_inf):
            div.configure(fg_color=theme["border"])

        chg_color = "#16A34A" if theme.get("mode") == "light" else "#22C55E"
        for w in (self.lbl_batt_left, self.lbl_batt_right, self.lbl_batt_case):
            w._lbl_ic.configure(text_color=theme["text_sec"])
            w._lbl_name.configure(text_color=theme["text"])
            w._lbl_val.configure(text_color=theme["text"], fg_color=theme["card"])
            w._lbl_chg.configure(text_color=chg_color, fg_color=theme["card"])

        self.lbl_nc_row.configure(text_color=theme["text"])
        self.dropdown_mode.configure(
            fg_color=theme["tile"],
            button_color=theme["tile"],
            button_hover_color=theme["tile_hover"],
            dropdown_fg_color=theme["card"],
            dropdown_hover_color=theme["tile_hover"],
            dropdown_text_color=theme["text"],
            text_color=theme["text"],
        )

        self.lbl_eq_title.configure(text_color=theme["text"])
        self.lbl_eq_val.configure(text_color=theme["accent"], fg_color=theme["card"])
        self.row_proto._lbl_k.configure(text_color=theme["text"])
        self.row_proto._lbl_v.configure(text_color=theme["text_sec"])

        for btn in (self.link_noise, self.link_eq, self.link_details):
            btn.configure(hover_color=theme["tile"], text_color=theme["text"])
