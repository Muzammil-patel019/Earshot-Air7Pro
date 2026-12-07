"""
Creates Desktop and Start Menu shortcuts for Realme Buds Air 7.
Having a Start Menu shortcut ensures Windows Search displays 'Realme Buds Air 7' without '.exe'.
"""

import os
import subprocess

def create_shortcuts():
    script_dir = os.path.dirname(os.path.abspath(__file__))
    exe_path = os.path.join(script_dir, "Realme Buds Air 7.exe")
    icon_path = os.path.join(script_dir, "app_icon.ico")

    desktop_dir = os.path.expanduser(r"~\OneDrive\Desktop")
    if not os.path.exists(desktop_dir):
        desktop_dir = os.path.expanduser(r"~\Desktop")

    # Remove old shortcut name if present
    old_desktop_lnk = os.path.join(desktop_dir, "Realme Buds Control.lnk")
    if os.path.exists(old_desktop_lnk):
        try:
            os.remove(old_desktop_lnk)
        except Exception:
            pass

    start_menu_dir = os.path.join(
        os.environ.get("APPDATA", os.path.expanduser(r"~\AppData\Roaming")),
        "Microsoft", "Windows", "Start Menu", "Programs"
    )

    targets = [
        os.path.join(desktop_dir, "Realme Buds Air 7.lnk"),
        os.path.join(start_menu_dir, "Realme Buds Air 7.lnk"),
    ]

    for shortcut_path in targets:
        ps_script = f"""
        $WshShell = New-Object -ComObject WScript.Shell
        $Shortcut = $WshShell.CreateShortcut('{shortcut_path}')
        $Shortcut.TargetPath = '{exe_path}'
        $Shortcut.WorkingDirectory = '{script_dir}'
        $Shortcut.IconLocation = '{icon_path},0'
        $Shortcut.Description = 'Realme Buds Air 7'
        $Shortcut.Save()
        """
        res = subprocess.run(["powershell", "-Command", ps_script], capture_output=True, text=True)
        if res.returncode == 0:
            print(f"Created shortcut: {shortcut_path}")
        else:
            print(f"Failed to create {shortcut_path}: {res.stderr}")

if __name__ == "__main__":
    create_shortcuts()
