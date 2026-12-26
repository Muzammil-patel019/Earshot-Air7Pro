<img src="app_logo.png" width="96" alt="">

# Earshot

A Windows app for the realme Buds Air 7. It talks to the earbuds directly over Bluetooth, so you don't need the phone app. Unofficial, and not affiliated with realme.

- Battery of both earbuds and the case, with the time left
- Noise cancelling (Smart, Max, Moderate, Mild), transparency, volume enhancer, surround sound, game mode and high-definition audio
- Six-band equalizer for everything Windows plays, through [Equalizer APO](https://sourceforge.net/projects/equalizerapo/)
- Touch controls and auto play and pause
- Connected devices: connect, disconnect or forget them, and use two at once
- Walk-away lock: locks the PC when the earbuds go out of range, after a countdown. Off by default
- A tray icon for quick changes, and a card when the earbuds connect

## Run it from the code

You need Windows 10 or 11, Python 3.13 and earbuds that are paired with the PC.

```powershell
pip install -r requirements.txt
python app.py
```

## Change it without reinstalling

In the installed app, open **App settings > Live editing** and choose this folder. The app then runs these files instead of its own copy.

- Changes in `ui/web` show up within a second or two.
- Changes in `.py` files restart the app about 3 seconds after the last save. A file with a syntax error isn't loaded.
- If the code can't start, the built-in version opens and switches back once the code is fixed.

You only need to build again after adding a pip package or changing `launcher.py`, `live_code.py` or the installer.

## Build it

```powershell
pip install pyinstaller
python -m PyInstaller --noconfirm Earshot.spec
python -m PyInstaller --noconfirm "Earshot Setup.spec"
```

The app and its installer end up in `dist`. The version number is in `version.py`.

## Where things are

| File | What it does |
| --- | --- |
| `app.py` | Starts everything and connects the parts |
| `bluetooth_transport.py`, `buds_protocol.py` | The connection to the earbuds and its messages |
| `gui.py`, `bridge.py` | The windows, and the methods their pages can call |
| `tray_app.py`, `connect_card.py`, `walk_lock.py` | Tray icon, connection card, walk-away lock |
| `battery.py`, `settings.py`, `windows.py` | Time left, saved settings, Windows theme and start-up |
| `ui/eq_backend.py` | Equalizer APO |
| `ui/web` | The pages: HTML, CSS and JavaScript |
| `launcher.py`, `live_code.py` | Start of the packaged app, and live editing |
| `setup_wizard.py` | The installer |
| `icon_gen.py` | Draws the icons; run it after changing the shape or colours |

Some names still say "Realme Buds": the settings folder, the start-up entry and the Equalizer APO file. Renaming them would lose saved settings.
