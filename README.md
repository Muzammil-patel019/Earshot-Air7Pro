# Earshot Pro for Android

Earshot Pro is an unofficial Android companion for Bluetooth earbuds. This fork adds a Racing Green realme Buds Air 7 Pro view and hardware profiles for seven models. It also offers media controls for other Bluetooth audio devices exposed by Android.

**3.1.0-test6** · Android 9 or newer · Application ID `io.github.muzammilpatel.air7pro`

<p align="center">
  <img width="23%" alt="Air 7 Pro battery screen" src="docs/pro-home.png">
  <img width="23%" alt="Connected and paired Bluetooth devices" src="docs/devices.png">
  <img width="23%" alt="Racing Green earbuds and case in the colour picker" src="docs/pro-colour.png">
  <img width="23%" alt="Standard Bluetooth media controls" src="docs/bluetooth-audio.png">
</p>

These previews use simulated data. The 3D display adapts Earshot's existing meshes using product photos as a guide. The dimensions and finishes are estimates. Racing Green is the default. Metallic Grey, Glory Beige and Fiery Red are also available.

## What's new in test6

With the earbuds connected, open **Settings → Bluetooth check → Test**. When the results appear, tap **Bluetooth report → Copy** just below them. The report includes the verified profile code, the latest check on this connection, available firmware versions for the left bud, right bud and case, and recent connection events. A time in milliseconds means a response decoded successfully. A missing response, a refusal and an empty reply are listed separately.

Copying alone does not run a check. If you only need the connection history, Copy still works when Android audio is the only available option. After disconnecting, run Test again on the new connection. Only numeric versions separated by dots appear in the copied report. For other formats, see **Settings → About Earshot Pro**. No firmware is installed or changed.

## Connection handling in test5

- A separate Bluetooth Low Energy disconnect no longer closes the classic earbud control socket. Earshot keeps that socket when Android assigns a different media port to the same visible Bluetooth address. A different or hidden address still requires a fresh connection when the route changes.
- Repeated short control connections back off between retries, up to one minute. Standard Android media controls remain available when Android has an audio route.
- If Home keeps switching between **Connected** and **Android audio**, open **Settings → Bluetooth report → Copy** during that session. The last 32 connection events include elapsed time, retry delays and the last command number on disconnect. The report excludes packet contents, Bluetooth addresses and names.
- If the app exits, reopen **Settings → Earshot stopped unexpectedly → Copy**. A captured Java exception includes the build, exception classes, frames and recent connection events. Android may only supply exit history for some crashes. Copying leaves the report in place until you tap **Clear**. Earshot sends neither report automatically.

## Launch and design changes in test4

- Android draws the launch screen first. Earshot waits for its first screen to render before enabling 3D, then loads a model only when its view is visible. If the graphics driver rejects WebGL, static artwork keeps the controls usable. Older WebViews can skip unsupported text animations.
- A stalled page or a lost renderer gets one automatic retry without 3D. If the WebView still cannot open, Earshot shows **Retry** and **Bluetooth settings**. Check that Android System WebView is enabled and up to date. There is no need to clear Earshot data to retry.
- The original round Home button and icon dock are back, with translucent surfaces and fine borders in both themes. Hold an icon to see its name. Home has a device picker next to Settings, and the pencil renames the buds.

See the [Android handout](HANDOUT.md) for the launch report and verification notes.

## Managing audio devices

- **My devices** on Home or in Settings shows connected media outputs and paired Bluetooth audio devices. Use **+** to pair in Android. Allow Nearby devices to see saved pairs. The refresh icon reloads the list.
- **Select** chooses a connected device for Earshot to monitor. Tap its name for Home. The selected card shows reported charge levels and quick noise controls when available. On compatible models, open **Controls** in the dock to customise gestures and automatic playback.
- **Connect** opens Android Bluetooth settings. Tap the saved device there and enable media audio. Earshot remembers that choice for the running session and monitors it when Android exposes the output. For example, if only the iQOO TWS 1e is connected, a paired Air 7 Pro can still appear under **Paired devices**.
- **Switch audio output** opens the system media picker on supported Android 14+ phones and falls back to Bluetooth settings. Android controls playback routing separately from the device Earshot monitors.
- **Sound** on a standard Bluetooth device gives access to volume, stereo checks, EQ and the hearing profile.

## Earlier changes in test2

- **Settings → Bluetooth check** sends read requests for battery, ANC, switches, gestures, saved EQ and firmware on a verified Air 7 Pro. Each result shows the round-trip time for a decoded reply, a refusal, an empty result or a timeout. These times measure the control connection, not audio latency. No addresses or audio are uploaded.
- **Settings → Stereo check** plays a quiet half-second tone on the chosen side. Pause music first, start at low volume and check that the selected Bluetooth device is the media output. Earshot checks the route before playing each block. Android mono audio, hearing effects and the earbuds’ own processing can mix channels.
- **Settings → Earbud sensors** shows per-ear wear reports and the most recent supported tap or hold when firmware sends them. Unknown wear states stay unknown.
- **Equalizer → Saved on earbuds** lets you add, select, replace, rename and delete named six-band presets. The list appears after a successful device reply. Selecting or saving a curve resets phone EQ to flat to avoid applying it twice. Choose an inactive preset and confirm twice to delete it. The separate **Keep it on your buds** switch still manages the reserved `EarshotPro` curve.
- **Settings → Colour** switches between raised, docked and closed views. The Racing Green model has a crowned stem with a bevel, darker tray, rolled lid, revised lamp and a printed lid mark.

## First connection

1. Pair the earbuds in Android Bluetooth settings and connect them for media audio. Close other earbud control apps while testing.
2. Open Earshot Pro. Allow Nearby devices on Android 12 or newer. Notifications support the background connection.
3. Open **My devices** beside Settings on Home and select the pair to monitor. Use **Switch audio output** to choose where music plays.
4. Look for **Verified · 064C12** under Earbuds for the Air 7 Pro. This means the hardware ID matched. Open the charging case to check its level. If the Android audio screen remains, try **Settings → Device controls → Retry** when available.
5. Run **Bluetooth check** and change ANC once. Check that switching modes on a stem updates the screen. For the fit test, pause playback and wear both buds. Remove both earbuds before trying the loud Find my buds sound.

## Compatibility

| Device | Product ID | Main controls implemented |
| --- | --- | --- |
| realme Buds Air 7 Pro | `064C12` | Fullest profile, detailed below |
| realme Buds Air 7 | `064812` | Noise modes, gestures, fit, EQ and supported switches |
| realme Buds Air 8 | `066812` | Noise modes, gestures, fit and EQ with a 62 Hz first band on the device |
| realme Buds Wireless 5 ANC | `051412` | Noise modes, sound presets, fit and supported switches |
| realme Buds Wireless 3 | `200005` | Basic ANC, transparency, sound presets, bass level, game and spatial modes |
| OnePlus Buds 4 | `065414` | Noise levels, fit, multipoint, Original/Serenade/Bass, custom EQ, bass level and supported switches |
| OPPO Enco Air3 Pro | `065C10` | Noise levels, game mode and multipoint |
| Other Bluetooth media outputs | Android audio | Play/pause, previous/next, media volume, optional battery query, phone EQ, hearing profile and estimated foreground listening time |

Earshot uses Android's A2DP, LE Audio and hearing aid outputs. It also lists identifiable paired audio accessories using their Bluetooth class, advertised services and names. Devices with incomplete metadata may appear only once connected. Known watches and fitness bands are excluded. The app does not scan unpaired devices. Android handles pairing. A connected media output is required for controls.

All five realme models in the referenced BudsLink OPO profiles have dedicated controls. Other realme audio models and other brands use Android audio where available. The stereo check also works on standard outputs. A name alone never enables proprietary settings. Firmware responses determine which controls are available. A standard battery check requires a bonded device exposing the Bluetooth LE Battery Service to the phone. Multiple readable services appear in service order without guessing the identity of each battery. If the address is hidden, Earshot requires a unique paired name or alias match. Phone EQ depends on Android allowing the DynamicsProcessing audio effect. Playback, volume and phone EQ affect Android media output. Listening history and phone settings are shared across outputs.

## Air 7 Pro

- Left, right and case charge, charging state, battery estimates, reminders and firmware information.
- Off, transparency and noise cancelling with Smart, Mild, Moderate and Max levels. Wind noise reduction and a configurable noise mode cycle.
- Original, Deep Bass, Serenade and Clear Bass presets. Six custom bands at 50, 250, 1000, 4000, 8000 and 16000 Hz with up to 6 dB of gain or reduction. Save a curve to the buds when supported.
- Dynamic Bass, volume enhancement, spatial audio, game mode and high-definition audio. Codec negotiation also depends on Android.
- Double tap, triple tap and hold assignments for each ear, touch lock, in-ear detection and auto-answer. The slide gesture is described in the app.
- Dual-device controls, ear tip fit test, Find my phone firmware switch and Find my buds. Phone ringing may also require companion software.
- Earshot listening stats, hearing profile, widget, Quick Settings tile and optional last-seen location. Last seen records the phone location at disconnection.
- Open realme Link from Settings for firmware installation, Golden Sound calibration and AI translation where available. Those services are outside this build.

### Hardware and iQOO 15

The [Air 7 Pro hardware review and reference photos](https://www.gadgets360.com/audio/reviews/realme-buds-air-7-pro-review-8709029/amp) describe 11 mm and 6 mm drivers, dual DACs, six microphones, Bluetooth 5.4, SBC, AAC and LHDC. Firmware handles the crossover, microphones, ANC, transparency and wind processing. The [BudsLink Air 7 Pro profile](https://github.com/maniacx/BudsLink/blob/663e7d1428be3d7daaa96fd602c6c38a269cc2eb/src/lib/devices/opoBuds/deviceConfigs/RealmeBudsAir7Pro.js) exposes a Dynamic Bass switch and six EQ bands. It does not expose independent DACs, individual microphone streams, configurable swipes or a separate bass level for this model. Earshot follows BudsLink's volume mapping for switch `0x09` on the Pro.

The [iQOO 15 specifications](https://www.iqoo.com/in/products/param/iqoo15) do not establish LHDC availability on every software build. The high-definition switch allows the earbuds to offer the codec. Check **Developer options → Bluetooth audio codec** during playback on your phone to see what Android negotiated. If background controls stop after locking the phone, check Nearby devices, notification access and the app's battery restrictions.

## Build and checks

Open `android` in Android Studio with Android SDK 34, Gradle 8.9 and JDK 17, or use an installed Gradle from the repository root.

```sh
gradle -p android :app:assembleDebug :app:testDebugUnitTest
```

StartupTest and ConnectionTest use Robolectric with Android 14 for activity startup, renderer recovery, Bluetooth disconnects, notifications, retries and local crash reports. Test dependencies are excluded from the APK.

The test build has a separate application ID from upstream Earshot. Installing a locally signed build over an existing test APK requires the same signing key. Back up settings before uninstalling. Signing keys are excluded from this repository.

Run the standalone checks with a JDK from the repository root.

```sh
mkdir -p /tmp/earshot-tests
src=android/app/src/main/java/io/github/samiifound/earshot
javac -d /tmp/earshot-tests "$src/Models.java" "$src/Protocol.java" "$src/Battery.java" "$src/AudioCatalog.java" android/tools/ProChecks.java
java -cp /tmp/earshot-tests io.github.samiifound.earshot.ProChecks
```

The tests feed synthetic fragmented, concatenated, malformed and long frames through the parser. They cover sequence matching, wear and touch events, multi-device updates and the signed bass range. They check model selection, command restrictions, battery, ANC, presets, EQ and fit results. The device list checks include hidden addresses, duplicate names, aliases, fallback selection and reconnection. The web UI can be exercised with simulated bridge responses, Python Playwright and Chromium. This writes screenshots in the working directory.

```sh
python3 android/tools/check_startup.py android/app/build/outputs/apk/debug/app-debug.apk
mkdir -p android/build/ui
(cd android/build/ui && python3 ../../tools/check_ui.py)
```

The startup test reads the packaged assets directly from the APK and uses a simulated Android bridge. Radio communication, firmware compatibility and audio output still need physical device testing.

To rebuild the display meshes from a full clone, run `python3 android/tools/pro_mesh.py` with NumPy installed. The script reads the original meshes from commit `e212018de46be034b85af2302de45274d892320d`. An upstream web assets directory can also be passed as the first argument.

## Permissions and credits

Nearby devices allows the app to contact paired earbuds. Optional last-seen tracking uses location. PC pairing can use the camera for a QR code. The app checks this fork's GitHub releases for updates and supports optional local Wi-Fi sync. Android prompts before installing an update.

Based on [Earshot by samiifound](https://github.com/samiifound/Earshot) under the [MIT license](LICENSE). The Windows client is unchanged. See the [original documentation](https://github.com/samiifound/Earshot/blob/e212018de46be034b85af2302de45274d892320d/README.md) for Windows instructions.

The [BudsLink OPO implementation and profiles](https://github.com/maniacx/BudsLink/tree/663e7d1428be3d7daaa96fd602c6c38a269cc2eb/src/lib/devices/opoBuds) by maniacx and contributors were used as a protocol reference for model identifiers, feature codes, gesture assignments and report formats. This project is independent of the device manufacturers.
