"""Entry point of the packaged app.

Runs the code in the live folder if one is set, otherwise the built-in copy.
"""

import ctypes
import os
import sys
import traceback

import live_code


def run_app():
    import app

    app.main()


def main():
    folder = live_code.saved_folder()
    if not folder:
        run_app()
        return
    if "--built-in" in sys.argv or not live_code.is_app_folder(folder):
        live_code.fell_back = True
        run_app()
        return
    try:
        live_code.use_folder(folder)
        run_app()
    except Exception:
        details = traceback.format_exc()
        ctypes.windll.user32.MessageBoxW(
            0,
            f"The code in your live folder couldn't start:\n{folder}\n\n"
            f"{details[-900:]}\n"
            "The built-in version will open instead. Fix the code and the app will switch back.",
            "Earshot",
            0x10030,  # warning icon, in front
        )
        live_code.restart(["--built-in"])
        os._exit(1)


if __name__ == "__main__":
    main()
