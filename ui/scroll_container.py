"""
Flicker-free, ghosting-free ScrollContainer:
- Plain tk.Canvas + single solid-bg tk.Frame inner container (no CTkScrollableFrame).
- 60 Hz (16 ms) coalesced mouse-wheel scrolling via canvas.yview_scroll in fixed steps.
- Debounced scrollregion updates only when inner frame / canvas size changes.
- Slim auto-hiding tk.Canvas scrollbar (supports drag & track click, fades out 1s after scroll).
"""

import tkinter as tk
from typing import Dict, Optional
from ui.theme import blend_hex


class ScrollContainer(tk.Frame):
    def __init__(self, parent, theme: Dict[str, str], **kwargs):
        bg = theme["bg"]
        super().__init__(parent, bg=bg, bd=0, highlightthickness=0, **kwargs)
        self._theme = theme

        self.grid_rowconfigure(0, weight=1)
        self.grid_columnconfigure(0, weight=1)
        self.grid_columnconfigure(1, weight=0)

        self.canvas = tk.Canvas(
            self,
            bg=bg,
            bd=0,
            highlightthickness=0,
            yscrollincrement=20,
        )
        self.canvas.grid(row=0, column=0, sticky="nsew")

        self.inner = tk.Frame(self.canvas, bg=bg, bd=0, highlightthickness=0)
        self.inner.grid_columnconfigure(0, weight=1)
        self._win_id = self.canvas.create_window((0, 0), window=self.inner, anchor="nw")

        # Slim custom scrollbar (8px wide, hugging right edge)
        self.sb_canvas = tk.Canvas(
            self,
            width=8,
            bg=bg,
            bd=0,
            highlightthickness=0,
            cursor="hand2",
        )
        self.sb_canvas.grid(row=0, column=1, sticky="ns", padx=(4, 2), pady=4)
        self._thumb_id = self.sb_canvas.create_rectangle(1, 0, 7, 40, fill=bg, outline="")

        self._sb_alpha = 0.0
        self._sb_hide_job: Optional[str] = None
        self._sb_anim_job: Optional[str] = None
        self._dragging = False
        self._drag_offset_y = 0.0

        self._sr_job: Optional[str] = None
        self._last_inner_size = (0, 0)
        self._last_canvas_w = 0

        self._pending_units = 0
        self._wheel_job: Optional[str] = None

        self.canvas.configure(yscrollcommand=self._on_yscroll)
        self.inner.bind("<Configure>", self._on_inner_configure)
        self.canvas.bind("<Configure>", self._on_canvas_configure)

        self.sb_canvas.bind("<Enter>", lambda _e: self._show_scrollbar())
        self.sb_canvas.bind("<ButtonPress-1>", self._on_sb_press)
        self.sb_canvas.bind("<B1-Motion>", self._on_sb_drag)
        self.sb_canvas.bind("<ButtonRelease-1>", self._on_sb_release)

    def _on_canvas_configure(self, event):
        w = max(1, event.width)
        if w != self._last_canvas_w:
            self._last_canvas_w = w
            self.canvas.itemconfigure(self._win_id, width=w)
            self._schedule_scrollregion()

    def _on_inner_configure(self, _event=None):
        sz = (self.inner.winfo_reqwidth(), self.inner.winfo_reqheight())
        if sz != self._last_inner_size:
            self._last_inner_size = sz
            self._schedule_scrollregion()

    def _schedule_scrollregion(self):
        if self._sr_job is not None:
            try:
                self.after_cancel(self._sr_job)
            except Exception:
                pass
        self._sr_job = self.after(40, self._update_scrollregion)

    def _update_scrollregion(self):
        self._sr_job = None
        try:
            w = max(1, self.canvas.winfo_width(), self.inner.winfo_reqwidth())
            h = max(1, self.inner.winfo_reqheight())
            self.canvas.configure(scrollregion=(0, 0, w, h))
            self._redraw_thumb(*self.canvas.yview())
        except Exception:
            pass

    def refresh_scrollregion(self):
        self._last_inner_size = (0, 0)
        self._schedule_scrollregion()

    def scroll_to_top(self):
        self._pending_units = 0
        self.canvas.yview_moveto(0.0)
        self._redraw_thumb(*self.canvas.yview())

    def handle_mousewheel(self, delta: int):
        top, bot = self.canvas.yview()
        if top <= 0.0 and bot >= 1.0:
            return
        steps = int(-1 * (delta / 120))
        if steps == 0:
            steps = -1 if delta > 0 else 1
        # 2 units * 20px = 40px per wheel notch, coalesced at 60 Hz (16 ms)
        self._pending_units += steps * 2
        if self._wheel_job is None:
            self._wheel_job = self.after(16, self._flush_wheel)

    def _flush_wheel(self):
        self._wheel_job = None
        units = self._pending_units
        self._pending_units = 0
        if units != 0:
            self.canvas.yview_scroll(units, "units")
            self._show_scrollbar()

    def _on_yscroll(self, first: str, last: str):
        self._redraw_thumb(float(first), float(last))

    def _redraw_thumb(self, first: float, last: float):
        h = max(1, self.sb_canvas.winfo_height())
        if first <= 0.0 and last >= 1.0:
            self.sb_canvas.coords(self._thumb_id, 1, 0, 7, 0)
            return
        y0 = int(first * h)
        y1 = max(y0 + 24, int(last * h))
        if y1 > h:
            y1 = h
            y0 = max(0, h - 24)
        self.sb_canvas.coords(self._thumb_id, 1, y0, 7, y1)

    def _on_sb_press(self, event):
        self._show_scrollbar()
        top, bot = self.canvas.yview()
        if top <= 0.0 and bot >= 1.0:
            return
        h = max(1, self.sb_canvas.winfo_height())
        y0, y1 = top * h, bot * h
        if y0 <= event.y <= y1:
            self._dragging = True
            self._drag_offset_y = event.y - y0
        else:
            frac = max(0.0, min(1.0 - (bot - top), (event.y / h) - (bot - top) * 0.5))
            self.canvas.yview_moveto(frac)
            self._dragging = True
            self._drag_offset_y = (bot - top) * h * 0.5

    def _on_sb_drag(self, event):
        if not self._dragging:
            return
        self._show_scrollbar()
        top, bot = self.canvas.yview()
        span = bot - top
        if span >= 1.0:
            return
        h = max(1, self.sb_canvas.winfo_height())
        new_y0 = max(0.0, min(h * (1.0 - span), event.y - self._drag_offset_y))
        self.canvas.yview_moveto(new_y0 / h)

    def _on_sb_release(self, _event):
        self._dragging = False
        self._show_scrollbar()

    def _apply_sb_alpha(self, alpha: float):
        self._sb_alpha = max(0.0, min(1.0, alpha))
        bg = self._theme["bg"]
        thumb = "#787878" if self._theme.get("mode") == "dark" else "#8A8A8A"
        col = bg if self._sb_alpha <= 0.01 else blend_hex(thumb, bg, self._sb_alpha)
        self.sb_canvas.itemconfigure(self._thumb_id, fill=col)

    def _show_scrollbar(self):
        if self._sb_hide_job is not None:
            try:
                self.after_cancel(self._sb_hide_job)
            except Exception:
                pass
            self._sb_hide_job = None
        if self._sb_alpha < 0.99:
            self._animate_sb(1.0, 120)
        if not self._dragging:
            self._sb_hide_job = self.after(1000, self._fade_out_sb)

    def _fade_out_sb(self):
        self._sb_hide_job = None
        if not self._dragging:
            self._animate_sb(0.0, 220)

    def _animate_sb(self, target: float, duration_ms: int):
        if self._sb_anim_job is not None:
            try:
                self.after_cancel(self._sb_anim_job)
            except Exception:
                pass
            self._sb_anim_job = None
        start = self._sb_alpha
        if abs(target - start) < 0.02:
            self._apply_sb_alpha(target)
            return
        interval = 20
        steps = max(1, duration_ms // interval)

        def _step(i: int):
            if i >= steps:
                self._sb_anim_job = None
                self._apply_sb_alpha(target)
                return
            t = (i + 1) / steps
            self._apply_sb_alpha(start + (target - start) * t)
            self._sb_anim_job = self.after(interval, lambda: _step(i + 1))

        _step(0)

    def apply_theme(self, theme: Dict[str, str]):
        self._theme = theme
        bg = theme["bg"]
        self.configure(bg=bg)
        self.canvas.configure(bg=bg)
        self.inner.configure(bg=bg)
        self.sb_canvas.configure(bg=bg)
        self._apply_sb_alpha(self._sb_alpha)
