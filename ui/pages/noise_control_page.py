"""
Responsive Noise Control Page:
- 3-tile grid becomes a 1-column stack when content width < 520px
- 4-segment ANC strength bar wraps to a 2x2 grid when content width < 420px
"""

from typing import Callable, Dict
import customtkinter as ctk

from buds_protocol import ANCMode
from ui.theme import FONT_TEXT, FONT_SMALL


class NoiseControlPage(ctk.CTkFrame):
    def __init__(
        self,
        parent,
        theme: Dict[str, str],
        on_mode_select: Callable[[ANCMode], None],
    ):
        super().__init__(parent, fg_color=theme["bg"], corner_radius=0)
        self._theme = theme
        self._on_mode_select = on_mode_select
        self._current_mode = ANCMode.OFF
        self._last_anc_level = ANCMode.ANC_MAX
        self._tiles_stacked = None
        self._levels_2x2 = None

        self.modes_card = ctk.CTkFrame(
            self,
            fg_color=theme["card"],
            corner_radius=0,
            border_width=1,
            border_color=theme["border"],
        )
        self.modes_card.pack(fill="x", pady=(4, 12))

        self.lbl_header = ctk.CTkLabel(
            self.modes_card,
            text="Noise control mode",
            font=ctk.CTkFont(family=FONT_TEXT, size=13, weight="bold"),
            text_color=theme["text"],
        )
        self.lbl_header.pack(anchor="w", padx=16, pady=(14, 10))

        self.tiles_row = ctk.CTkFrame(self.modes_card, fg_color="transparent")
        self.tiles_row.pack(fill="x", padx=14, pady=(0, 12))

        self.btn_anc = self._create_tile(
            parent=self.tiles_row,
            icon_glyph="\uE995",
            label="Cancelling",
            mode=ANCMode.ANC_MAX,
            on_click=lambda: self._on_mode_select(self._last_anc_level),
        )
        self.btn_transparency = self._create_tile(
            parent=self.tiles_row,
            icon_glyph="\uE701",
            label="Transparency",
            mode=ANCMode.TRANSPARENCY,
        )
        self.btn_off = self._create_tile(
            parent=self.tiles_row,
            icon_glyph="\uF140",
            label="Off",
            mode=ANCMode.OFF,
        )

        self.lbl_strength = ctk.CTkLabel(
            self.modes_card,
            text="Cancellation strength",
            font=ctk.CTkFont(family=FONT_SMALL, size=11),
            text_color=theme["text_sec"],
        )
        self.lbl_strength.pack(anchor="w", padx=16, pady=(2, 6))

        self.levels_row = ctk.CTkFrame(
            self.modes_card,
            fg_color=theme["sub_card"],
            corner_radius=0,
            border_width=1,
            border_color=theme["border"],
        )
        self.levels_row.pack(fill="x", padx=14, pady=(0, 16))

        self._anc_level_buttons: Dict[ANCMode, ctk.CTkButton] = {}
        self._level_order = [
            ("Smart", ANCMode.ANC_SMART),
            ("Max", ANCMode.ANC_MAX),
            ("Moderate", ANCMode.ANC_MODERATE),
            ("Mild", ANCMode.ANC_MILD),
        ]
        for label, lvl_mode in self._level_order:
            lvl_btn = ctk.CTkButton(
                self.levels_row,
                text=label,
                width=0,
                height=32,
                corner_radius=4,
                fg_color="transparent",
                hover_color=theme["tile"],
                text_color=theme["text_sec"],
                border_width=0,
                font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
                command=lambda m=lvl_mode: self._on_mode_select(m),
            )
            self._anc_level_buttons[lvl_mode] = lvl_btn

        self.apply_layout("wide", 660)

    def _create_tile(self, parent, icon_glyph: str, label: str, mode: ANCMode, on_click=None):
        t = self._theme
        btn = ctk.CTkButton(
            parent,
            text=f"{icon_glyph}\n{label}",
            width=0,
            height=74,
            corner_radius=6,
            fg_color=t["tile"],
            hover_color=t["tile_hover"],
            border_width=1,
            border_color=t["tile_border"],
            text_color=t["text"],
            font=ctk.CTkFont(family=FONT_TEXT, size=12, weight="bold"),
            anchor="center",
            command=on_click if on_click else (lambda: self._on_mode_select(mode)),
        )
        btn._mode_val = mode
        return btn

    def apply_layout(self, mode: str, content_width: int):
        stack_tiles = content_width < 520
        wrap_levels = content_width < 420

        if stack_tiles != self._tiles_stacked:
            self._tiles_stacked = stack_tiles
            tiles = [self.btn_anc, self.btn_transparency, self.btn_off]
            for tile in tiles:
                tile.grid_forget()
            for c in range(3):
                self.tiles_row.grid_columnconfigure(c, weight=0, uniform="")

            if stack_tiles:
                self.tiles_row.grid_columnconfigure(0, weight=1)
                for r, tile in enumerate(tiles):
                    tile.configure(height=54)
                    tile.grid(row=r, column=0, sticky="ew", pady=(0 if r == 0 else 6, 0))
            else:
                for c in range(3):
                    self.tiles_row.grid_columnconfigure(c, weight=1, uniform="nc_tile")
                for c, tile in enumerate(tiles):
                    tile.configure(height=74)
                    pad_l = 0 if c == 0 else 5
                    pad_r = 0 if c == 2 else 5
                    tile.grid(row=0, column=c, sticky="ew", padx=(pad_l, pad_r))

        if wrap_levels != self._levels_2x2:
            self._levels_2x2 = wrap_levels
            for btn in self._anc_level_buttons.values():
                btn.grid_forget()
            for c in range(4):
                self.levels_row.grid_columnconfigure(c, weight=0, uniform="")

            if wrap_levels:
                for c in range(2):
                    self.levels_row.grid_columnconfigure(c, weight=1, uniform="nc_lvl2")
                for idx, (_, lvl_mode) in enumerate(self._level_order):
                    r, c = divmod(idx, 2)
                    btn = self._anc_level_buttons[lvl_mode]
                    pad_l = 4 if c == 0 else 2
                    pad_r = 4 if c == 1 else 2
                    pad_t = 4 if r == 0 else 2
                    pad_b = 4 if r == 1 else 2
                    btn.grid(row=r, column=c, sticky="ew", padx=(pad_l, pad_r), pady=(pad_t, pad_b))
            else:
                for c in range(4):
                    self.levels_row.grid_columnconfigure(c, weight=1, uniform="nc_lvl4")
                for c, (_, lvl_mode) in enumerate(self._level_order):
                    btn = self._anc_level_buttons[lvl_mode]
                    pad_l = 4 if c == 0 else 2
                    pad_r = 4 if c == 3 else 2
                    btn.grid(row=0, column=c, sticky="ew", padx=(pad_l, pad_r), pady=4)

    def update_anc_mode(self, mode: ANCMode):
        self._current_mode = mode
        if mode.is_anc:
            self._last_anc_level = mode

        t = self._theme
        tiles = [self.btn_anc, self.btn_transparency, self.btn_off]
        for tile in tiles:
            is_active = (tile is self.btn_anc and mode.is_anc) or (tile._mode_val == mode)
            if is_active:
                tile.configure(
                    fg_color=t["accent"],
                    hover_color=t["accent_hover"],
                    border_width=0,
                    text_color=t["accent_text"],
                )
            else:
                tile.configure(
                    fg_color=t["tile"],
                    hover_color=t["tile_hover"],
                    border_width=1,
                    border_color=t["tile_border"],
                    text_color=t["text"],
                )

        for lvl_mode, lvl_btn in self._anc_level_buttons.items():
            if mode == lvl_mode:
                lvl_btn.configure(
                    fg_color=t["accent"],
                    hover_color=t["accent_hover"],
                    text_color=t["accent_text"],
                )
            else:
                lvl_btn.configure(
                    fg_color="transparent",
                    hover_color=t["tile"],
                    text_color=t["text_sec"],
                )

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        self.configure(fg_color=theme["bg"])
        self.modes_card.configure(fg_color=theme["card"], border_color=theme["border"])
        self.lbl_header.configure(text_color=theme["text"])
        self.lbl_strength.configure(text_color=theme["text_sec"])
        self.levels_row.configure(fg_color=theme["sub_card"], border_color=theme["border"])
        self.update_anc_mode(self._current_mode)
