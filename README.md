# Earshot Pro for Android

Earshot Pro is an unofficial Android companion for Bluetooth earbuds. This fork adds a Racing Green realme Buds Air 7 Pro view and hardware profiles for seven models. It also offers media controls for other Bluetooth audio devices exposed by Android.

**3.1.0-test1** · Android 9 or newer · Application ID `io.github.muzammilpatel.air7pro`

<p align="center">
  <img width="30%" alt="Air 7 Pro battery screen" src="docs/pro-home.png">
  <img width="30%" alt="Racing Green earbuds and case in the colour picker" src="docs/pro-colour.png">
  <img width="30%" alt="Standard Bluetooth media controls" src="docs/bluetooth-audio.png">
</p>

These previews use simulated data. The 3D display adapts Earshot's existing meshes using product photos as a guide. The dimensions and finishes are estimates. Racing Green is the default. Metallic Grey, Glory Beige and Fiery Red are also available.

## First connection

1. Pair the earbuds in Android Bluetooth settings and connect them for media audio. Close other earbud control apps while testing.
2. Open Earshot Pro. Allow Nearby devices on Android 12 or newer. Notifications support the background connection.
3. Check **Settings → Bluetooth audio**. If multiple outputs are listed, select the pair to monitor. Android still controls where music plays.
4. Look for **Verified · 064C12** under Earbuds for the Air 7 Pro. This means the hardware ID matched. Open the charging case to check its level. If the Android audio screen remains, try **Settings → Device controls → Retry** when available.
5. Start with a battery check and an ANC mode change. For the fit test, pause playback and wear both buds. Remove both earbuds before trying the loud Find my buds sound.

## Compatibility

| Device | Product ID | Main controls implemented |
| --- | --- | --- |
| realme Buds Air 7 Pro | `064C12` | Fullest profile, detailed below |
| realme Buds Air 7 | `064812` | Noise modes, gestures, fit, EQ and supported switches |
| realme Buds Air 8 | `066812` | Noise modes, gestures, fit and EQ with a 62 Hz first band on the device |
| realme Buds Wireless 5 ANC | `051412` | Noise modes, sound presets, fit and supported switches |
| realme Buds Wireless 3 | `200005` | Basic ANC, transparency, sound presets, game and spatial modes |
| OnePlus Buds 4 | `065414` | Noise levels, fit, multipoint and supported switches |
| OPPO Enco Air3 Pro | `065C10` | Noise levels, game mode and multipoint |
| Other Bluetooth media outputs | Android audio | Play/pause, previous/next, media volume, optional battery query, phone EQ, hearing profile and estimated foreground listening time |

The app uses Android's A2DP and Bluetooth LE audio output list. An output must be connected. A name alone never enables proprietary settings. Firmware responses determine which controls are available. A standard battery check requires a bonded device exposing the Bluetooth LE Battery Service to the phone. Phone EQ depends on Android allowing the DynamicsProcessing audio effect. Playback, volume and phone EQ affect Android media output. Listening history and phone settings are shared across outputs.

## Air 7 Pro

- Left, right and case charge, charging state, battery estimates, reminders and firmware information.
- Off, transparency and noise cancelling with Smart, Mild, Moderate and Max levels. Wind noise reduction and a configurable noise mode cycle.
- Original, Deep Bass, Serenade and Clear Bass presets. Six custom bands at 50, 250, 1000, 4000, 8000 and 16000 Hz with up to 6 dB of gain or reduction. Save a curve to the buds when supported.
- Dynamic Bass, volume enhancement, spatial audio, game mode and high-definition audio. Codec negotiation also depends on Android.
- Double tap, triple tap and hold assignments for each ear, touch lock, in-ear detection and auto-answer. The slide gesture is described in the app.
- Dual-device controls, ear tip fit test, Find my phone firmware switch and Find my buds. Phone ringing may also require companion software.
- Earshot listening stats, hearing profile, widget, Quick Settings tile and optional last-seen location. Last seen records the phone location at disconnection.
- Open realme Link from Settings for firmware installation, Golden Sound calibration and AI translation where available. Those services are outside this build.

## Build and checks

Open `android` in Android Studio with Android SDK 34, Gradle 8.9 and JDK 17, or use an installed Gradle from the repository root.

```sh
gradle -p android :app:assembleDebug
```

The test build has a separate application ID from upstream Earshot. Installing a locally signed build over an existing test APK requires the same signing key. Back up settings before uninstalling. Signing keys are excluded from this repository.

Run the standalone checks with a JDK from the repository root.

```sh
mkdir -p /tmp/earshot-tests
src=android/app/src/main/java/io/github/samiifound/earshot
javac -d /tmp/earshot-tests "$src/Models.java" "$src/Protocol.java" "$src/Battery.java" android/tools/ProChecks.java
java -cp /tmp/earshot-tests io.github.samiifound.earshot.ProChecks
```

The tests feed synthetic fragmented frames through the parser. They check model selection, command restrictions, battery, ANC, presets, EQ and fit results. The web UI has also been exercised with simulated bridge responses. Installation, radio communication, firmware compatibility and audio output still need physical device testing.

To rebuild the display meshes from a full clone, run `python3 android/tools/pro_mesh.py` with NumPy installed. The script reads the original meshes from commit `e212018de46be034b85af2302de45274d892320d`. An upstream web assets directory can also be passed as the first argument.

## Permissions and credits

Nearby devices allows the app to contact paired earbuds. Optional last-seen tracking uses location. PC pairing can use the camera for a QR code. The app checks this fork's GitHub releases for updates and supports optional local Wi-Fi sync. Android prompts before installing an update.

Based on [Earshot by samiifound](https://github.com/samiifound/Earshot) under the [MIT license](LICENSE). The Windows client is unchanged. See the [original documentation](https://github.com/samiifound/Earshot/blob/e212018de46be034b85af2302de45274d892320d/README.md) for Windows instructions.

The [BudsLink OPO implementation and profiles](https://github.com/maniacx/BudsLink/tree/663e7d1428be3d7daaa96fd602c6c38a269cc2eb/src/lib/devices/opoBuds) by maniacx and contributors were used as a protocol reference for model identifiers, feature codes, gesture assignments and report formats. This project is independent of the device manufacturers.
