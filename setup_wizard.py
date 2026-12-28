"""The installer: copies Earshot into the user's profile, so it needs no administrator rights."""

import json
import os
import shutil
import subprocess
import time
import winreg
from collections.abc import Callable

import webview

import windows
from settings import LOCAL_APP_DATA
from ui.eq_backend import APO_CONFIG
from version import VERSION

NAME = "Earshot"
OLD_NAME = "Realme Buds Air 7"  # before version 2.4
FILES = windows.APP_DIR  # where the packaged installer unpacks what it carries
EQUALIZER_SETUP = "EqualizerAPO-x64-1.4.2.exe"

PROGRAMS = os.path.join(LOCAL_APP_DATA, "Programs")
INSTALL_DIR = os.path.join(PROGRAMS, NAME)
EXE = os.path.join(INSTALL_DIR, f"{NAME}.exe")
ICON = os.path.join(INSTALL_DIR, "app_icon.ico")
UNINSTALLER = os.path.join(INSTALL_DIR, "Uninstall.bat")
UNINSTALL_KEY = r"Software\Microsoft\Windows\CurrentVersion\Uninstall\RealmeBudsAir7"

PATIENCE = 15  # seconds for Windows to let go of the files of an app that was just closed


def shell_folder(name: str) -> str:
    """Where Windows keeps the Desktop or the Start menu, also when OneDrive has moved it."""
    key = r"Software\Microsoft\Windows\CurrentVersion\Explorer\Shell Folders"
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, key) as k:
        return winreg.QueryValueEx(k, name)[0]


def shortcut(folder: str, name: str = NAME) -> str:
    return os.path.join(shell_folder(folder), f"{name}.lnk")


def installed_version() -> str | None:
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, UNINSTALL_KEY) as k:
            return winreg.QueryValueEx(k, "DisplayVersion")[0]
    except OSError:
        return None


def current_choices() -> dict:
    """The switches to start with: the usual ones for a new install, unchanged for an update."""
    new = installed_version() is None

    def has_shortcut(folder):
        return new or any(os.path.exists(shortcut(folder, name)) for name in (NAME, OLD_NAME))

    return {
        "desktop": has_shortcut("Desktop"),
        "startMenu": has_shortcut("Programs"),
        "startup": windows.starts_with_windows(),
        "equalizer": False,
    }


def run_hidden(*command: str) -> subprocess.CompletedProcess:
    return subprocess.run(command, capture_output=True, creationflags=subprocess.CREATE_NO_WINDOW)


def run_powershell(script: str) -> bool:
    return run_hidden("powershell", "-NoProfile", "-Command", script).returncode == 0


def quoted(text: str) -> str:
    """As a PowerShell string that is taken literally."""
    return "'" + text.replace("'", "''") + "'"


def retry(action: Callable[[], None]):
    deadline = time.monotonic() + PATIENCE
    while True:
        try:
            action()
            return
        except PermissionError:
            if time.monotonic() >= deadline:
                raise
            time.sleep(0.25)


def remove(path: str):
    if os.path.exists(path):
        retry(lambda: os.remove(path))


def remove_old_name():
    """Clears away the app under its old name. Its settings are still in use, so they stay."""
    old_dir = os.path.join(PROGRAMS, OLD_NAME)
    for file in (f"{OLD_NAME}.exe", "app_icon.ico", "Uninstall.bat"):
        remove(os.path.join(old_dir, file))
    for folder in ("Desktop", "Programs"):
        remove(shortcut(folder, OLD_NAME))
    if os.path.isdir(old_dir) and not os.listdir(old_dir):
        os.rmdir(old_dir)


def write_uninstaller():
    # Files are deleted one by one, by name. A recursive delete with a quoting mistake
    # could reach far more than this folder.
    lines = [
        "@echo off",
        "chcp 65001 >nul",
        f'taskkill /F /IM "{NAME}.exe" >nul 2>&1',
        f'del /Q "{shortcut("Desktop")}" >nul 2>&1',
        f'del /Q "{shortcut("Programs")}" >nul 2>&1',
        f'reg delete "HKCU\\{windows.RUN_KEY}" /v "{windows.RUN_NAME}" /f >nul 2>&1',
        f'reg delete "HKCU\\{UNINSTALL_KEY}" /f >nul 2>&1',
        'cd /d "%TEMP%"',
        "ping -n 3 127.0.0.1 >nul",
        f'del /F /Q "{EXE}" >nul 2>&1',
        f'del /F /Q "{ICON}" >nul 2>&1',
        f'(goto) 2>nul & del /F /Q "{UNINSTALLER}" & rmdir "{INSTALL_DIR}"',
    ]
    with open(UNINSTALLER, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


def register():
    """Adds Earshot to the installed apps in Windows settings."""
    values = {
        "DisplayName": NAME,
        "DisplayVersion": VERSION,
        "Publisher": NAME,
        "DisplayIcon": ICON,
        "InstallLocation": INSTALL_DIR,
        "UninstallString": f'cmd.exe /c "{UNINSTALLER}"',
        "NoModify": 1,
        "NoRepair": 1,
    }
    with winreg.CreateKey(winreg.HKEY_CURRENT_USER, UNINSTALL_KEY) as k:
        for name, value in values.items():
            kind = winreg.REG_DWORD if isinstance(value, int) else winreg.REG_SZ
            winreg.SetValueEx(k, name, 0, kind, value)


def set_shortcut(folder: str, wanted: bool):
    path = shortcut(folder)
    if not wanted:
        remove(path)
        return
    run_powershell(
        f"$s = (New-Object -ComObject WScript.Shell).CreateShortcut({quoted(path)});"
        f"$s.TargetPath = {quoted(EXE)};"
        f"$s.WorkingDirectory = {quoted(INSTALL_DIR)};"
        f"$s.IconLocation = {quoted(ICON + ',0')};"
        f"$s.Description = {quoted(NAME)};"
        "$s.Save()"
    )


def install_equalizer() -> bool:
    """Runs Equalizer APO's own setup, which asks for administrator rights itself."""
    path = quoted(os.path.join(FILES, EQUALIZER_SETUP))
    return run_powershell(f"Start-Process -FilePath {path} -Wait -ErrorAction Stop")


def install(choices: dict, report: Callable[[float, str], None]) -> str:
    """Installs or updates Earshot. Returns a note for the user, usually empty."""
    report(0.05, "Closing Earshot if it's open")
    for name in (NAME, OLD_NAME):
        run_hidden("taskkill", "/F", "/IM", f"{name}.exe")

    report(0.25, "Copying files")
    os.makedirs(INSTALL_DIR, exist_ok=True)
    retry(lambda: shutil.copyfile(os.path.join(FILES, f"{NAME}.exe"), EXE))
    shutil.copyfile(os.path.join(FILES, "app_icon.ico"), ICON)
    write_uninstaller()

    report(0.55, "Adding it to your apps")
    remove_old_name()
    register()

    report(0.7, "Setting up shortcuts")
    set_shortcut("Desktop", choices["desktop"])
    set_shortcut("Programs", choices["startMenu"])
    windows.set_start_with_windows(choices["startup"], f'"{EXE}"')
    windows.refresh_icons()

    if choices["equalizer"] and not os.path.exists(APO_CONFIG):
        report(0.85, "Finish the Equalizer APO setup in its own window")
        if not install_equalizer():
            return "Equalizer APO wasn't installed. Run this setup again to add it."
    return ""


class SetupBridge:
    """The methods the setup page can call."""

    def __init__(self):
        self._window = None
        self._busy = False

    def get_setup(self) -> dict:
        return {
            "theme": {"mode": windows.theme()},
            "version": VERSION,
            "installed": installed_version(),
            "folder": INSTALL_DIR,
            "hasEqualizer": os.path.exists(APO_CONFIG),
            "choices": current_choices(),
        }

    def install(self, choices: dict) -> dict:
        self._busy = True
        try:
            return {"ok": True, "note": install(choices, self._report)}
        except OSError as exc:
            return {"ok": False, "note": exc.strerror or str(exc)}
        finally:
            self._busy = False

    def finish(self, open_app: bool):
        if open_app:
            subprocess.Popen([EXE], cwd=INSTALL_DIR)
        self._window.destroy()

    def _report(self, progress: float, step: str):
        self._window.evaluate_js(f"window.__setupProgress?.({progress}, {json.dumps(step)});")

    def _on_loaded(self):
        hwnd = windows.handle(self._window)
        windows.style_window(hwnd, windows.theme())
        windows.set_icon(hwnd)

    def _on_closing(self) -> bool:
        return not self._busy  # half an install helps nobody


def main():
    windows.use_full_resolution()
    if not windows.has_webview2():
        return
    bridge = SetupBridge()
    window = webview.create_window(
        f"{NAME} Setup",
        url=os.path.join(FILES, "ui", "web", "setup.html"),
        js_api=bridge,
        width=760,
        height=560,
        resizable=False,
        background_color=windows.BACKGROUND[windows.theme()],
    )
    bridge._window = window
    window.events.loaded += bridge._on_loaded
    window.events.closing += bridge._on_closing
    webview.start(gui="edgechromium")


if __name__ == "__main__":
    main()
