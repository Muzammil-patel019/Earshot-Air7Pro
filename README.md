# Earshot Pro for Android

Earshot Pro is an unofficial Android companion for Bluetooth earbuds. This fork adds a Racing Green realme Buds Air 7 Pro view and hardware profiles for seven models. It also offers media controls for other Bluetooth audio devices exposed by Android.

**4.0.1 Final** · Android 9 or newer · Application ID `io.github.muzammilpatel.air7pro.test7`

<p align="center">
  <img width="23%" alt="Air 7 Pro battery screen" src="docs/pro-home.png">
  <img width="23%" alt="Connected and paired Bluetooth devices" src="docs/devices.png">
  <img width="23%" alt="Racing Green earbuds and case in the colour picker" src="docs/pro-colour.png">
  <img width="23%" alt="Standard Bluetooth media controls" src="docs/bluetooth-audio.png">
</p>

These previews use simulated data. The 3D display adapts Earshot's existing meshes using product photos as a guide. The dimensions and finishes are estimates. Air 7 Pro keeps its previous colour or Racing Green. Other Buds Air models start in Pearl White. The picker also offers Black, Sky Blue, Metallic Grey, Glory Beige and Fiery Red.

## 4.0.1 Final

[Get the signed Android APK from the final release](https://github.com/Muzammil-patel019/Earshot-Air7Pro/releases/tag/v4.0.1). Use the APK link at the top of the release notes. The ZIP and tar archives contain source code.

**Updating from 4.0.0, Beta 1 or Test27** — Download the APK directly and tap **Update**. Do not uninstall or clear storage. Android checks the higher version code (43), unchanged application ID and matching signing certificate. To keep a separate copy of your history, use **Stats → Back up**. Store exported files privately.

This is a maintenance release. The design, Bluetooth protocol, permissions and storage formats are unchanged. Development is complete.

- Portable exports now work after a low-case alert. Earshot validates the backup before opening a file for writing.
- Automatic backups and **Stats → Recover local** combine valid local recovery points, preserving older rows if the current history is incomplete. Recovery still needs confirmation before changing live Stats.
- Scheduled noise control respects manual changes even when the earbuds already had the scheduled setting or the control socket briefly reconnects. Wireless 3 avoids repeated commands for its single ANC level.
- MindFlow closes its playback service after Android delivers the start request, including when audio focus is denied immediately.

### Getting started

1. In **Sound → Listening tools → MindFlow**, choose Rain, Surf, Deep noise, Waterfall or Wind. Blend a second layer using the slider. Start at low volume. For screen-off playback turn on Background playback before pressing Play. Use Stop in the media notification or the sleep timer. Route or focus loss, removing the task or terminating the process stops the session.
2. Expand **Translate** in Sound, choose two languages and tap **Download languages** while on Wi-Fi. Then enter a phrase and tap **Translate offline**. The translation is performed on device by Google ML Kit. The separate external option sends text to another app when selected. Conversation mode requires a compatible external app. Models are managed by ML Kit and can require downloading again.
3. Under **Sound → Automation → Daily profiles**, set up to three windows for the selected output. Choose a preset or capture the current ten phone EQ bands. Select an optional noise mode. Time is local, windows repeat daily, overnight windows are supported and the first matching slot wins. A schedule takes precedence over automatic phone EQ. Android can block effects.
4. Enable **Stay connected** for scheduled operation away from the app. Earshot evaluates schedules while running, not as exact wake-up alarms. A verified control connection and a reported mode are required for ANC. Earshot attempts to restore the previous mode while still connected. Manual changes override automatic ANC for the window. After a disconnect or forced stop, check the hardware setting.
5. **Stats → Battery insights** shows separate drain rates for the left and right buds, grouped by noise control on or off. Each sample requires at least a ten-point fall and 15 minutes of observation. Until then remaining time uses rated figures. Charging estimates need at least a five-point rise over two minutes on a charging component. Closing the case often stops reporting. The estimate assumes constant charge speed and can be optimistic near full.
6. After six qualified discharge samples, the runtime trend compares the smoothed rate with the first three observations for that ear and mode. Changes can reflect volume, codec, calls, temperature or aging. This is an indirect trend, not measured cell health.
7. In **Settings → App → Portable backup**, export a private plain text file or restore one. It includes app preferences, per-output settings, EQ curves, hearing profile, schedules, charge charts, learned rates, device identifiers and local listening history. Restore checks format and checksum, asks for confirmation and merges listening history. Matching settings and charts are replaced. Keep files private and use only your own exports. System permissions, live hardware state, translation models, location records, sync credentials and file grants remain separate. Automatic backups in Stats still cover listening history.
8. The translucent widget dials open Stats (left), My devices (right) and Sound (case). Verified ANC shortcuts remain available. If discovery fails twice after the same command, the next attempt adds a settling delay before that query. The diagnostic report records the interruption without assuming the command caused it. The retry limit remains in place.

## Test27 motion, listening tools and connection recovery

Install over Test26 without clearing data. The package and signer are unchanged.

- **Settings → App → Disconnected animation** lets you choose Silk Loop (default) or Sound Wave. Both are drawn locally in a canvas. Reduced motion holds one frame. The animation stops when you leave Home or the earbuds appear.
- **Sound → Listening tools → MindFlow** generates Rain, Surf or Deep noise offline on the phone for Bluetooth outputs. Pause other audio and start at low volume. The player checks routing with silence before starting and stops on route loss, audio focus loss, an activity pause or sleep timer expiry. It does not write to earbud firmware.
- **Sound → Listening tools → Translate** sends a phrase only on request to an installed translator. With no phrase, the shortcut opens Google Translate for conversation mode if installed. Translation availability, network use and privacy depend on that app.
- Both Android widget sizes replace unavailable ANC controls with a status strip. Tap it or the case label to open Sound. Tap elsewhere on the widget background to open Earshot.
- Control discovery waits between queries and increases the spacing after short failures. The stability window begins after discovery completes. Waking the app no longer resets a long retry delay. After three short verified failures, use **My devices → Retry**. Android audio can stay connected separately.

## Test26 Home and connection states

Install over Test25 without clearing data. **Home** keeps the battery display in place. If the control connection drops while Android audio stays connected, the meters dim and show the last reading. On a full disconnect, the right, left and case meters unwind in sequence before the new Racing Green sphere appears. Reduced motion skips the animation.

- Open **My devices** beside Settings for connection details, retry, setup and paired devices.
- Open **Sound** for playback, volume and the standard Bluetooth battery check. Android chooses the playback destination.
- Rebuild the offline artwork with Blender 4.x using `blender -b -t 4 -P android/tools/render_orb.py`. The app animates the rendered image.

## Test25 automation

Install over Test24. Open **Sound → Automation** with Bluetooth audio connected. All automations start off. Profiles and break intervals are saved per monitored output. Use **Settings → Stay connected** for background profiles and reminders. Android may restrict the background service.

- **Sleep timer** runs for 5, 15, 30, 45, 60, 90 or 120 minutes. The final 30 seconds use the phone audio effect to fade when available. Earshot sends a pause key to Android media at expiry if playback is active outside calls and tests. Android chooses the player. Some players ignore pause. Changing the monitored route or losing the app process cancels the timer. A wake-up more than a minute late skips pause. The system volume setting stays unchanged.
- **Automatic sound** temporarily replaces the ten-band phone adjustment using Android game, movie, speech or music tags. Earshot restores the saved adjustment without editing it. Games have a 12-second grace period for quiet scenes. Android or the player may omit tags or deny phone effects. No usage access is requested.
- **Automatic game mode** uses the earbud latency switch only after a verified device reports it. It reads the setting back and only turns it off if Earshot enabled it during this session. Changing Game mode manually disables its automation. Check the hardware setting after a disconnect, forced stop or failed readback because restoration requires a working control link.
- **Listening breaks** sends a notification after 30, 45, 60, 90 or 120 minutes of estimated playback. A five-minute pause resets progress. Allow notifications and the alerts channel. Progress resets on device change, process restart or extended sampling gaps.

## Test24 dock, automatic backups and sound

Install over Test23. Tap a tab or drag across the glass dock. The lens follows your finger and release opens the previewed tab. Drag away vertically to cancel. Motion uses the Android WebView with the supplied recording and [Apple’s Liquid Glass navigation guidance](https://developer.apple.com/documentation/TechnologyOverviews/adopting-liquid-glass) as references.

**Stats** keeps automatic listening backups in three rotating local slots. Changed history is checked on launch, on leaving the activity and at listening saves roughly 15 minutes apart. **Recover local** offers a merge of all readable local copies as of 4.0.1. Clearing storage or uninstalling deletes local copies. To keep an independent copy, tap **Choose auto file** once and create a private document. Android must grant continuing access. Earshot updates that file when it saves a changed snapshot. Stop file updates leaves the file in place. Restore it through **Restore**. Backups contain listening history only, in the Test23 format.

**Equalizer → 10-band phone EQ** offers Flat, Music, Movies, Gaming and Podcast plus individual half-decibel adjustments. This layer is off by default and saved per device. It adds to phone EQ within ±6 dB before hearing correction. When the buds handle six-band EQ, the phone layer still processes the signal separately. After enabling a hearing profile, set each ear’s correction strength from 0 to 100%. Hearing tests bypass phone adjustments. Android may block effects on some routes and players. Start at low volume.

## Test23 listening history

Update directly over Test22 without clearing data. Stats shows wear time for the selected day and a separate total for the past 7 or 30 days. Tap a day or drag horizontally to inspect it. **Playback on this phone** counts sound only. Lifetime starts with saved local playback still available at upgrade. The monitored device’s playback starts in Test23. Earlier records have no pair ID. The graph still combines outputs. Identically named devices can share an estimate when Android hides addresses.

With **Stay connected** on, Earshot can continue estimating playback while the earbud control link is down and an Android audio output is available. Android may limit background activity. The estimate uses phone media activity and the monitored device, which can differ from actual playback routing. Android-only time uses the existing noise control off category.

Choose **Stats → Back up** to save a local listening file using Android's file picker. Keep this plain text file private. It includes wear intervals, playback, coded pair identifiers and battery usage aggregates. Settings, PC logs and battery chart readings are separate. **Restore** validates the file and asks before merging. For overlapping dates the higher playback time per mode wins and wear intervals are combined. This avoids counting a repeated backup twice. Missing data from before the earliest retained record cannot be reconstructed.

## Test22 navigation and device cards

Install over Test21. Home, Stats, Sound, Equalizer and supported device Controls share one translucent dock. My devices now shows separate meters for reported left, right and case battery levels. Low levels up to 15% use the warning colour. Standard Bluetooth readings remain unassigned.

The Air 7 Pro render uses a shallower case and straighter floating stems. Racing Green uses a softer green shell and darker tray and tips. These are visual estimates from the reference, using the existing meshes. Test21 Bluetooth behaviour is unchanged.

## Test21 device dashboard

Install over Test20. Home shows Android audio and earbud controls separately. Tap the status row to open My devices. Swipe the row of other devices to find more. **Monitor** selects a connected output for Earshot. **Connect** opens Android Bluetooth settings for a paired device. Android still controls playback routing. The last explicit monitoring preference stays on this phone when a Bluetooth address can be resolved. If the preferred device is absent, Earshot monitors an available output.

A brief media port removal no longer cancels the retry delay or pause when the same visible Bluetooth address returns within five seconds. Losing only the control socket no longer records a last-seen location or schedules an away alert.

## Test20 Bluetooth recovery

Install Test20 directly over Test19. Android can keep playing audio when the separate earbud control socket closes. Home keeps media controls visible while Earshot retries. After a short verified connection drops, Earshot waits eight seconds after verification on the next attempt before requesting settings at a slower pace. After three short verified drops, automatic retries pause. Use Retry on Home to try again.

## Test19 signing change

Test19 (version code 32) retains Test18's features and uses a new signing certificate. Save any settings and history you need before uninstalling the old app. Android removes local data when you uninstall. Install Test19 once, then use the same signing key, package ID and higher version codes for future updates.

The public certificate SHA-256 is `c149eb914ff0bb202a64d41c7549419ce8fc88b09b0093d49285ece887d19cb6`. Keep the encrypted PKCS12 keystore and password file outside this repository. Build with Gradle's `:app:assembleRelease` task. With Android build tools and the JDK on PATH, sign the aligned release APK locally using the alias `earshot-release`.

```sh
apksigner sign --ks /private/Earshot-release.p12 --ks-type PKCS12 \
  --ks-key-alias earshot-release --ks-pass file:/private/Earshot-keystore-password.txt \
  --out Earshot.apk android/app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose --print-certs Earshot.apk
```

Compare the signer digest with the public fingerprint above before distributing an update. A debug APK signed with Android Studio's default key cannot update this release.

## Test18

The separately signed Test18 APK uses application ID `io.github.muzammilpatel.air7pro.test7` and version code 31, matching the Test7 through Test17 installation series. The Test18 Gradle project used a different application ID by default. To update an existing installation you must match its package and signing key.

- **Stats → Last 24 hours** shows battery reports for the connected, verified pair. Move the slider to inspect readings. The app keeps the last report in each 15-minute interval on this phone, up to 96 samples. Missing readings appear as dashes. The existing monthly listening estimates still combine devices.
- **Settings → Alerts** adds two per-pair options, both off by default. Low case battery warns at or below 15% when unplugged and resets at 25%. Buds ready requires a charging report below 90% followed by both buds at 90% or above on the same connection. Allow notifications. For background monitoring enable Stay connected. Closing the case can disconnect Bluetooth before a report arrives.
- Both widget layouts mark charging components with ⚡ and use the selected earbud warning level. The case ring switches at 15%.
- On Home, the right battery bar drains as the right bud returns, followed by the left. The case bar drains as the lid shuts. This visual effect leaves reported percentages and battery history unchanged. Reduced motion skips the sequence.
- In Colour, drag across the 3D model to turn the case and tap **Front view** to reset it. Air 7 and Air8 use approximate proportions from the shared Air 7 Pro meshes.
- In Equalizer, **Sound profiles** holds three six-band curves per output. Choose Music, Voice or Travel, then save your current curve. Applying a memory uses Custom and respects **Keep it on your buds**. Changing outputs or hiding Earshot closes the hearing test.
- Under Settings, choose a first low-battery alert of 20%, 30% or 40% for the pair. The second alert remains at 10%. Listening shows the current left/right gap alongside shared battery history. The widget caches case readings per pair, the noise tile shows the lower bud level and the notification indicates charging.
- After an Air pair disconnects, Home keeps its name and finish for the current app session and shows reconnect guidance. A new device session cancels unfinished case motion. The offline label and artwork do not enable device controls.
- Home hides partial battery data while checking the Bluetooth profile. The connection notice fits in the title area so the device and settings buttons stay usable. If WebGL is unavailable, static earbud images use approximate colour filters.
- Connect through Android Bluetooth and tap **Set up** in My devices. Choose a finish, then **Next · Sound & controls**. Test left and right at low volume. Open the equalizer or the verified ANC and gesture controls. Reopen the profile from **My devices**.
- The phone EQ preset, gains, custom curve and last ANC strength start from the previous shared preferences. Changes are now saved per monitored output. Listening history and the hearing profile remain shared. When enabled, sync applies incoming EQ changes to the selected output.
- A verified Air pair remembers ANC and gesture changes accepted through Earshot. If reported values differ, review the list and tap **Restore saved controls**. This sends the changes individually and stops if an operation fails. Startup and reconnection do not trigger a bulk restore.
- The animated in-app connection popup shows available battery readings for 3.8 seconds. The profile lets you disable the popup and turn off colour-matched accents independently for each pair. No overlay permission is required.
- Duplicate wake events preserve an existing Bluetooth retry. On a retry, discovery allows extra time for firmware notifications and skips a redundant initial battery poll if a report has already arrived.
- Each pair's finish stays on this phone. When Android hides the address and no unique paired match exists, the Bluetooth name serves as the key. Identically named pairs can then share a finish.
- Air 7, Air 7 Pro and Air 8 share the 3D case and battery animation. On standard Android audio routes whose names start with realme Buds Air, the player shows the same artwork. Only labeled earbud reports drive the meters. Android battery readings remain in the player.
- On disconnect the camera pulls back, the earbuds settle into their slots and the lid shuts before search resumes. The first battery reading appears directly, with rolling digits reserved for later changes.
- Home shows the selected animation while searching. When the profile connects, the lid opens, each battery bar fills as its earbud lifts (left first, right 520 ms later) and the case fades. New battery reports can update the final pose during the animation. Reduced motion skips the delays.
- **Settings → Air 7 Pro controls** lists ten switches on a verified 064C12 connection. A missing value shows **No report**. The count measures how many states the earbuds reported, including switches that are off.
- **Refresh** runs the Bluetooth check. On Air 7 Pro it also reads the noise cycle, active EQ, wear sensors and device list. A partial switch response prompts one read for omitted switches. This extra traffic occurs only during the manual check. Use **Settings → Bluetooth report → Copy** for the results.
- Firmware installation, Golden Sound and translation remain in realme Link. Android negotiates the audio codec.

Run `node android/tools/check_motion.cjs` for case timing and `node android/tools/check_profile.cjs` for popup timing and route changes. Run `python android/tools/check_startup.py path/to/app.apk` with Chromium and Playwright for the simulated bridge tests.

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
| Other Bluetooth media outputs | Android audio | Play/pause, previous/next, media volume, optional battery query, phone EQ, hearing profile and estimated listening time |

Earshot uses Android's A2DP, LE Audio and hearing aid outputs. It also lists identifiable paired audio accessories using their Bluetooth class, advertised services and names. Devices with incomplete metadata may appear only once connected. Known watches and fitness bands are excluded. The app does not scan unpaired devices. Android handles pairing. A connected media output is required for controls.

All five realme models in the referenced BudsLink OPO profiles have dedicated controls. Other realme audio models and other brands use Android audio where available. The stereo check also works on standard outputs. A name alone never enables proprietary settings. Firmware responses determine which controls are available. A standard battery check requires a bonded device exposing the Bluetooth LE Battery Service to the phone. Multiple readable services appear in service order without guessing the identity of each battery. If the address is hidden, Earshot requires a unique paired name or alias match. Phone EQ depends on Android allowing the DynamicsProcessing audio effect. Playback, volume and phone EQ affect Android media output. The main listening graph and hearing profile are shared across outputs.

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

To check saved history and preference compatibility, use the same source directory and an Android SDK jar.

```sh
api="$ANDROID_HOME/platforms/android-34/android.jar"
javac -cp "$api:/tmp/earshot-tests" -d /tmp/earshot-tests "$src/ListeningLog.java" "$src/SavedSettings.java" android/tools/UpgradeChecks.java
java -ea -cp "/tmp/earshot-tests:$api" io.github.samiifound.earshot.UpgradeChecks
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
