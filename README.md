# Realme Buds Air 7 — Windows Companion App (v2.0.0)

A clean, flat Windows 10/11 desktop controller for **realme Buds Air 7**, built with Python and **pywebview (Edge WebView2)** over the OPOv1 Bluetooth protocol (Serial COM / Winsock RFCOMM).

## Features

- **Home & Live Battery:** Displays Left earbud, Right earbud, and Charging Case battery levels with segmented meters, charging indicators, combined readiness readout, and persistent custom device rename.
- **Noise Control & Sound Effects:** Switch between **Cancelling** (`Smart`, `Max`, `Moderate`, `Mild`), **Transparency**, and **Off**, plus **Volume enhancer**, **Spatial audio**, **Game mode**, and **Hi-Res audio** — synced bidirectionally with the earbuds.
- **6-Band Equalizer (via Equalizer APO):** Includes `Balanced`, `Bass Boost`, `Serenade`, `Clear Vocals`, and `Custom` profiles with live Windows audio output (`60 Hz`, `230 Hz`, `910 Hz`, `3.6 kHz`, `7.5 kHz`, `14 kHz`).
- **Device Controls:** Configure **Auto play/pause** (in-ear detection) and **Touch controls** *(Experimental)* for Left & Right earbuds (`Double-tap`, `Triple-tap`, `Touch and hold`, and ANC cycle modes).
- **Connections:** View live paired Bluetooth hosts reported by the earbuds, toggle **Dual-device connection**, and Connect, Disconnect, or Forget devices.
- **System Tray & Appearance:** Follows Windows Light/Dark mode and accent color (with manual Auto/Dark/Light override), includes a themed system tray flyout for quick ANC switching, and supports **Start with Windows**.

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

## Build Standalone Executable & Installer

```powershell
pip install pyinstaller
python -m PyInstaller --noconfirm "Realme Buds Air 7.spec"
python -m PyInstaller --noconfirm "Realme Buds Air 7 Setup.spec"
```

- App executable: `dist/Realme Buds Air 7.exe`
- Windows installer wizard: `dist/Realme Buds Air 7 Setup.exe`
