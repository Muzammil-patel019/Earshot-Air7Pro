r"""
Windows Installer Wizard for Realme Buds Air 7.
Installs to %LocalAppData%\Programs\Realme Buds Air 7, creates Start Menu & Desktop shortcuts,
and registers in Windows Installed Apps with a clean uninstaller.
"""

import os
import sys
import shutil
import ctypes
import winreg
import subprocess
import threading
import tkinter as tk
from tkinter import ttk, messagebox


def resource_path(filename: str) -> str:
    base = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(base, filename)


def is_windows_dark() -> bool:
    try:
        with winreg.OpenKey(
            winreg.HKEY_CURRENT_USER,
            r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize",
        ) as k:
            val, _ = winreg.QueryValueEx(k, "AppsUseLightTheme")
            return val == 0
    except Exception:
        return True


def create_shortcut(shortcut_path: str, target_path: str, working_dir: str, icon_path: str):
    ps = f"""
    $WshShell = New-Object -ComObject WScript.Shell
    $Shortcut = $WshShell.CreateShortcut('{shortcut_path}')
    $Shortcut.TargetPath = '{target_path}'
    $Shortcut.WorkingDirectory = '{working_dir}'
    $Shortcut.IconLocation = '{icon_path},0'
    $Shortcut.Description = 'Realme Buds Air 7'
    $Shortcut.Save()
    """
    subprocess.run(
        ["powershell", "-Command", ps],
        capture_output=True,
        creationflags=subprocess.CREATE_NO_WINDOW,
    )


class SetupWizard(tk.Tk):
    def __init__(self):
        super().__init__()
        self.dark = is_windows_dark()

        self.bg = "#202020" if self.dark else "#F3F3F3"
        self.card = "#2B2B2B" if self.dark else "#FFFFFF"
        self.border = "#383838" if self.dark else "#E5E5E5"
        self.fg = "#FFFFFF" if self.dark else "#1A1A1A"
        self.fg_sec = "#A6A6A6" if self.dark else "#5C5C5C"
        self.accent = "#60CDFF" if self.dark else "#0067C0"
        self.accent_fg = "#141414" if self.dark else "#FFFFFF"

        self.title("Realme Buds Air 7 Setup")
        self.geometry("460x390")
        self.resizable(False, False)
        self.configure(bg=self.bg)

        ico = resource_path("app_icon.ico")
        if os.path.exists(ico):
            self.iconbitmap(ico)

        self._apply_dwm()

        self.install_dir = os.path.join(
            os.environ.get("LOCALAPPDATA", os.path.expanduser(r"~\AppData\Local")),
            "Programs",
            "Realme Buds Air 7",
        )

        self.var_desktop = tk.BooleanVar(value=True)
        self.var_startmenu = tk.BooleanVar(value=True)
        self.var_startup = tk.BooleanVar(value=False)
        self.var_eq_apo = tk.BooleanVar(value=True)
        self.var_launch = tk.BooleanVar(value=True)

        self._build_page_options()

    def _apply_dwm(self):
        try:
            self.update_idletasks()
            hwnd = ctypes.windll.user32.GetParent(self.winfo_id()) or self.winfo_id()
            dwmapi = ctypes.windll.dwmapi
            dark_mode = ctypes.c_int(1 if self.dark else 0)
            dwmapi.DwmSetWindowAttribute(hwnd, 20, ctypes.byref(dark_mode), 4)
            corner = ctypes.c_int(2)
            dwmapi.DwmSetWindowAttribute(hwnd, 33, ctypes.byref(corner), 4)
            cap = ctypes.c_int(0x00202020 if self.dark else 0x00F3F3F3)
            dwmapi.DwmSetWindowAttribute(hwnd, 35, ctypes.byref(cap), 4)
        except Exception:
            pass

    def _clear(self):
        for w in self.winfo_children():
            w.destroy()

    def _build_header(self, subtitle: str):
        hdr = tk.Frame(self, bg=self.bg)
        hdr.pack(fill="x", padx=24, pady=(20, 12))

        logo_path = resource_path("app_logo.png")
        if os.path.exists(logo_path):
            try:
                img = tk.PhotoImage(file=logo_path).subsample(5, 5)
                self._logo_img = img
                tk.Label(hdr, image=img, bg=self.bg).pack(side="left", padx=(0, 14))
            except Exception:
                pass

        col = tk.Frame(hdr, bg=self.bg)
        col.pack(side="left", fill="x")
        tk.Label(
            col,
            text="Realme Buds Air 7",
            font=("Segoe UI Variable Display", 16, "bold"),
            fg=self.fg,
            bg=self.bg,
        ).pack(anchor="w")
        tk.Label(
            col,
            text=subtitle,
            font=("Segoe UI Variable Text", 10),
            fg=self.fg_sec,
            bg=self.bg,
        ).pack(anchor="w")

    def _build_page_options(self):
        self._clear()
        self._build_header("Version 2.0.0 • Windows Installer")

        box = tk.Frame(
            self,
            bg=self.card,
            highlightbackground=self.border,
            highlightthickness=1,
        )
        box.pack(fill="x", padx=24, pady=(4, 14))

        tk.Label(
            box,
            text="Install location",
            font=("Segoe UI Variable Text", 10, "bold"),
            fg=self.fg,
            bg=self.card,
        ).pack(anchor="w", padx=14, pady=(12, 2))

        tk.Label(
            box,
            text=self.install_dir,
            font=("Segoe UI Variable Small", 9),
            fg=self.fg_sec,
            bg=self.card,
        ).pack(anchor="w", padx=14, pady=(0, 10))

        for text, var in [
            ("Create Desktop shortcut", self.var_desktop),
            ("Create Start Menu shortcut", self.var_startmenu),
            ("Start automatically with Windows", self.var_startup),
            ("Install Equalizer APO (live Windows EQ)", self.var_eq_apo),
        ]:
            cb = tk.Checkbutton(
                box,
                text=text,
                variable=var,
                font=("Segoe UI Variable Text", 10),
                fg=self.fg,
                bg=self.card,
                selectcolor=self.card,
                activebackground=self.card,
                activeforeground=self.fg,
                anchor="w",
            )
            cb.pack(fill="x", padx=12, pady=2)

        tk.Frame(box, height=8, bg=self.card).pack()

        btn_row = tk.Frame(self, bg=self.bg)
        btn_row.pack(fill="x", padx=24, pady=(4, 16))

        tk.Button(
            btn_row,
            text="Cancel",
            command=self.destroy,
            font=("Segoe UI Variable Text", 10),
            fg=self.fg,
            bg=self.card,
            activebackground=self.border,
            activeforeground=self.fg,
            relief="flat",
            padx=18,
            pady=6,
            cursor="hand2",
        ).pack(side="right", padx=(8, 0))

        tk.Button(
            btn_row,
            text="Install",
            command=self._start_install,
            font=("Segoe UI Variable Text", 10, "bold"),
            fg=self.accent_fg,
            bg=self.accent,
            activebackground=self.accent,
            activeforeground=self.accent_fg,
            relief="flat",
            padx=22,
            pady=6,
            cursor="hand2",
        ).pack(side="right")

    def _start_install(self):
        self._clear()
        self._build_header("Installing Realme Buds Air 7...")

        box = tk.Frame(
            self,
            bg=self.card,
            highlightbackground=self.border,
            highlightthickness=1,
        )
        box.pack(fill="x", padx=24, pady=(12, 16))

        self.lbl_prog = tk.Label(
            box,
            text="Preparing files...",
            font=("Segoe UI Variable Text", 10),
            fg=self.fg,
            bg=self.card,
        )
        self.lbl_prog.pack(anchor="w", padx=14, pady=(14, 8))

        self.progress = ttk.Progressbar(box, mode="indeterminate", length=380)
        self.progress.pack(padx=14, pady=(0, 16))
        self.progress.start(12)

        threading.Thread(target=self._run_install, daemon=True).start()

    def _set_status(self, text: str):
        self.after(0, lambda: self.lbl_prog.configure(text=text))

    def _run_install(self):
        try:
            self._set_status("Stopping running instances...")
            subprocess.run(
                ["taskkill", "/F", "/IM", "Realme Buds Air 7.exe"],
                capture_output=True,
                creationflags=subprocess.CREATE_NO_WINDOW,
            )

            self._set_status("Copying application files...")
            os.makedirs(self.install_dir, exist_ok=True)
            exe_dst = os.path.join(self.install_dir, "Realme Buds Air 7.exe")
            ico_dst = os.path.join(self.install_dir, "app_icon.ico")
            shutil.copy2(resource_path("Realme Buds Air 7.exe"), exe_dst)
            shutil.copy2(resource_path("app_icon.ico"), ico_dst)

            # Create Uninstall.bat
            uninst_bat = os.path.join(self.install_dir, "Uninstall.bat")
            desktop_dir = os.path.expanduser(r"~\OneDrive\Desktop")
            if not os.path.exists(desktop_dir):
                desktop_dir = os.path.expanduser(r"~\Desktop")
            start_menu_dir = os.path.join(
                os.environ.get("APPDATA", os.path.expanduser(r"~\AppData\Roaming")),
                "Microsoft", "Windows", "Start Menu", "Programs",
            )
            desk_lnk = os.path.join(desktop_dir, "Realme Buds Air 7.lnk")
            start_lnk = os.path.join(start_menu_dir, "Realme Buds Air 7.lnk")

            with open(uninst_bat, "w", encoding="utf-8") as f:
                f.write(
                    f'@echo off\n'
                    f'taskkill /F /IM "Realme Buds Air 7.exe" >nul 2>&1\n'
                    f'del /Q "{desk_lnk}" >nul 2>&1\n'
                    f'del /Q "{start_lnk}" >nul 2>&1\n'
                    f'reg delete "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run" /v "RealmeBudsControl" /f >nul 2>&1\n'
                    f'reg delete "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\RealmeBudsAir7" /f >nul 2>&1\n'
                    f'start /b "" cmd /c "timeout /t 1 >nul & rmdir /S /Q \\"{self.install_dir}\\""\n'
                )

            # Register in Windows Uninstall / Installed Apps
            self._set_status("Registering application...")
            uninst_key = r"Software\Microsoft\Windows\CurrentVersion\Uninstall\RealmeBudsAir7"
            with winreg.CreateKey(winreg.HKEY_CURRENT_USER, uninst_key) as k:
                winreg.SetValueEx(k, "DisplayName", 0, winreg.REG_SZ, "Realme Buds Air 7")
                winreg.SetValueEx(k, "DisplayVersion", 0, winreg.REG_SZ, "2.0.0")
                winreg.SetValueEx(k, "Publisher", 0, winreg.REG_SZ, "RealmeBudsControl")
                winreg.SetValueEx(k, "DisplayIcon", 0, winreg.REG_SZ, ico_dst)
                winreg.SetValueEx(k, "InstallLocation", 0, winreg.REG_SZ, self.install_dir)
                winreg.SetValueEx(k, "UninstallString", 0, winreg.REG_SZ, f'cmd.exe /c "{uninst_bat}"')
                winreg.SetValueEx(k, "NoModify", 0, winreg.REG_DWORD, 1)
                winreg.SetValueEx(k, "NoRepair", 0, winreg.REG_DWORD, 1)

            self._set_status("Creating shortcuts...")
            if self.var_desktop.get():
                create_shortcut(desk_lnk, exe_dst, self.install_dir, ico_dst)
            if self.var_startmenu.get():
                create_shortcut(start_lnk, exe_dst, self.install_dir, ico_dst)

            if self.var_startup.get():
                run_key = r"Software\Microsoft\Windows\CurrentVersion\Run"
                with winreg.CreateKey(winreg.HKEY_CURRENT_USER, run_key) as k:
                    winreg.SetValueEx(k, "RealmeBudsControl", 0, winreg.REG_SZ, f'"{exe_dst}" --minimized')

            if self.var_eq_apo.get():
                apo_cfg = r"C:\Program Files\EqualizerAPO\config\config.txt"
                apo_src = resource_path("EqualizerAPO-x64-1.4.2.exe")
                if not os.path.exists(apo_cfg) and os.path.exists(apo_src):
                    self._set_status("Installing Equalizer APO...")
                    subprocess.run([apo_src], check=False)

            try:
                ctypes.windll.shell32.SHChangeNotify(0x08000000, 0x0000, None, None)
            except Exception:
                pass

            self.after(0, lambda: self._build_page_done(exe_dst))
        except Exception as e:
            self.after(0, lambda: messagebox.showerror("Installation Failed", str(e)))
            self.after(0, self.destroy)

    def _build_page_done(self, exe_dst: str):
        self._clear()
        self._build_header("Installation Complete")

        box = tk.Frame(
            self,
            bg=self.card,
            highlightbackground=self.border,
            highlightthickness=1,
        )
        box.pack(fill="x", padx=24, pady=(8, 16))

        tk.Label(
            box,
            text="Realme Buds Air 7 has been installed successfully.",
            font=("Segoe UI Variable Text", 10),
            fg=self.fg,
            bg=self.card,
        ).pack(anchor="w", padx=14, pady=(14, 8))

        cb = tk.Checkbutton(
            box,
            text="Launch Realme Buds Air 7 now",
            variable=self.var_launch,
            font=("Segoe UI Variable Text", 10),
            fg=self.fg,
            bg=self.card,
            selectcolor=self.card,
            activebackground=self.card,
            activeforeground=self.fg,
            anchor="w",
        )
        cb.pack(fill="x", padx=12, pady=(0, 14))

        def finish():
            if self.var_launch.get():
                subprocess.Popen([exe_dst], cwd=self.install_dir)
            self.destroy()

        btn_row = tk.Frame(self, bg=self.bg)
        btn_row.pack(fill="x", padx=24, pady=(4, 16))

        tk.Button(
            btn_row,
            text="Finish",
            command=finish,
            font=("Segoe UI Variable Text", 10, "bold"),
            fg=self.accent_fg,
            bg=self.accent,
            activebackground=self.accent,
            activeforeground=self.accent_fg,
            relief="flat",
            padx=24,
            pady=6,
            cursor="hand2",
        ).pack(side="right")


if __name__ == "__main__":
    app = SetupWizard()
    app.mainloop()
