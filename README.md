# Realme Buds Air 7 — Windows Companion App

A native-feeling Windows 11 desktop controller for **realme Buds Air 7**, built with Python and CustomTkinter over the OPOv1 Bluetooth protocol (Serial COM / Winsock RFCOMM).

## Features

- **Live Connection & Battery Status:** Displays Left, Right, and Charging Case battery levels, green lightning charging indicators while charging, and persistent last-known case battery when closed.
- **Noise Control:** Switch between **Cancelling** (`Smart`, `Max`, `Moderate`, `Mild`), **Transparency**, and **Off** — synced bidirectionally with the earbuds.
- **6-Band Equalizer (via Equalizer APO):** Includes `Balanced`, `Bass Boost`, `Serenade`, `Clear Vocals`, and `Custom` profiles with live Windows audio output through Equalizer APO (`60 Hz`, `230 Hz`, `910 Hz`, `3.6 kHz`, `7.5 kHz`, `14 kHz`).
- **Windows 11 Settings-Style Responsive UI:**
  - Adapts across normal (1-column), maximized (2-column), and narrow (hamburger drawer) layouts.
  - Follows Windows Light/Dark mode and accent color.
  - Custom flicker-free `tk.Canvas` scroll container with an auto-hiding slim scrollbar.
- **System Tray & Startup:** Minimize to system tray with quick ANC switching and optional "Start with Windows" setting.

## Run from Source (Windows 10/11)

1. Pair and connect your **realme Buds Air 7** to your PC via Bluetooth.
2. Install dependencies:
   ```powershell
   pip install -r requirements.txt
   ```
3. *(Optional, for live Equalizer tab)* Install [Equalizer APO](https://sourceforge.net/projects/equalizerapo/) and enable it for `Headphones (realme Buds Air7)` in Configurator.
4. Launch the app:
   ```powershell
   python app.py
   ```

## Build Standalone Executable

```powershell
pip install pyinstaller
python -m PyInstaller --noconfirm "Realme Buds Air 7.spec"
```

The compiled executable will be generated in `dist/Realme Buds Air 7.exe`.
