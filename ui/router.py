"""
Frame router for swapping pages inside a scrollable content area without recreating widgets.
"""

from typing import Dict, Optional
import customtkinter as ctk


class PageRouter:
    def __init__(self, container, scroll_container=None):
        self.container = container
        self.scroll_container = scroll_container
        self.container.grid_rowconfigure(0, weight=0)
        self.container.grid_columnconfigure(0, weight=1)
        self._pages: Dict[str, ctk.CTkFrame] = {}
        self._current: Optional[str] = None

    def register(self, key: str, frame: ctk.CTkFrame):
        self._pages[key] = frame
        frame.grid(row=0, column=0, sticky="new", padx=(0, 14))
        frame.grid_remove()

    def show(self, key: str):
        if key not in self._pages:
            return
        if self._current and self._current in self._pages:
            self._pages[self._current].grid_remove()
        self._current = key
        self._pages[key].grid()
        if self.scroll_container is not None:
            self.scroll_container.scroll_to_top()
            self.scroll_container.refresh_scrollregion()

    @property
    def current(self) -> Optional[str]:
        return self._current
