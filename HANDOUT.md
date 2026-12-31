# Earshot Pro Android handout

## 4.0.1 Final — development complete

[Signed APK](https://raw.githubusercontent.com/Muzammil-patel019/Earshot-Air7Pro/fa85e39cbd22dff97385ffaa75b0b8c078e772ec/Earshot-Pro-4.0.1.apk) · [Release](https://github.com/Muzammil-patel019/Earshot-Air7Pro/releases/tag/v4.0.1) · branch `earshot-4-final` · version code 43 · package `io.github.muzammilpatel.air7pro.test7`.

Use the direct APK and Android **Update** over the owner-tested 4.0.0. Preserve app data. The direct download and checksum are in `downloads/earshot-4-final`. The in-app checker only sees APK assets attached to releases, so use the link above. No new features or further development planned. The prior 4.0.0 release remains available. Android will normally prevent a downgrade in place.

- Fixed portable export after a low-case alert by omitting the temporary alert latch. Validate exports before opening the destination. Combine valid local snapshots before rotating backups and when offering recovery, without changing live statistics until confirmed.
- Respect manual ANC changes within a schedule, including control-only reconnects. Compare the actual supported ANC mode for Wireless 3. MindFlow waits for a delivered foreground start before stopping its service.
- The four initial regression tests failed on 4.0.0 and passed with these fixes. All 24 Robolectric tests, 17 simulated UI scenarios and 331 synthetic protocol checks passed, along with standalone upgrade, history, battery, EQ, audio, timer and motion checks. Full release lint reported zero errors and the same 22 warnings as 4.0.0, including platform compatibility, portrait orientation, layout and resource advice.
- Compared the signed APK against 4.0.0. All 37 WebView assets, native libraries and permissions are unchanged. Verified APK alignment, signing and version, then downloaded and verified the public file and checksum. No direct physical device or radio test of 4.0.1 was performed here.
- APK SHA-256 `0b91d04fbafc78e62a1bb3c2e2b45aaf74b95b2770d5a0c5ae77e755021edbf1`. Signing certificate SHA-256 `c149eb914ff0bb202a64d41c7549419ce8fc88b09b0093d49285ece887d19cb6`.

## Final maintenance pass

The owner confirmed 4.0.0 works on the iQOO 15. This is the final check of the existing feature set. Limit changes to verified defects and regression tests. Preserve the package, signing key, storage, controls and interface. Leave 4.0.0 available. Publish a patch only if fixes warrant a new APK.

## 4.0.0 Stable

[Signed Earshot-Pro-4.0.0.apk](https://raw.githubusercontent.com/Muzammil-patel019/Earshot-Air7Pro/12383f1785040883d984c8999c1dc083a1bdcbf2/Earshot-Pro-4.0.0.apk) · [GitHub release](https://github.com/Muzammil-patel019/Earshot-Air7Pro/releases/tag/v4.0.0) · version code 42 · package `io.github.muzammilpatel.air7pro.test7`.

The owner reported that Beta 1 worked. The stable APK retains all Beta 1 executable code and assets. Only the version, launcher and widget label (Earshot Pro), and signature metadata changed. No permission, storage, migration or protocol changes. Use the APK link in the release description to update Beta 1 in place. Do not uninstall. Back up privately with Settings → App → Portable backup.

- APK SHA-256 `684d7f131e9255e34f9e8bf2cce4dc66c7e26898ec90d686a7ac83116b9618c8`
- Signing certificate SHA-256 `c149eb914ff0bb202a64d41c7549419ce8fc88b09b0093d49285ece887d19cb6`, same as Beta 1. Keep signing files outside Git.
- Source branch `earshot-4-stable`. The download branch `downloads/earshot-4-stable` contains only the APK and checksum. The direct link was tested without authentication and the downloaded signature and checksum verified.
- Passed Gradle release lint, 17 Robolectric tests, 17 simulated packaged UI scenarios, 331 synthetic protocol checks, saved history, backup, EQ, session, audio, battery and motion tests. Verified alignment, native library offsets and identity of DEX files, native libraries and all 37 WebView assets against Beta 1. The manifest differs only in version.
- No direct physical device tests of this upgrade here. Confirm retained Stats after updating on Android 17. The Beta 1 limitations below still apply.

## 4.0 Stable intake before build

The owner confirmed that the GitHub download and Beta 1 app worked on the iQOO 15. Promote f6e064c to 4.0.0, code 42, retaining the app ID, signing certificate, behavior and storage format. Compare the signed APK with Beta 1, rerun checks and verify a durable GitHub download. Install using Android Update because Beta 1 compares only the first three version components.

## 4.0 Beta 1 release

Earshot-Pro-4.0-Beta1.apk is 4.0.0-beta1, version code 41, package `io.github.muzammilpatel.air7pro.test7`. Install over Test27 without clearing storage. The signing certificate matches Test27. APK SHA-256 is `baeb3cc5d42a532644609c8a3e6675194cf8fd4e72b781440285fd964a62cbf9`. Keystore material remains outside Git.

This combined update supersedes the separate Test28–31 plan. Read the 4.0 section of README for controls, thresholds and restore behavior.

- TimeLeft maintains three independent windows per monitored output. Fresh charge reports drive ETA. The runtime comparison is a usage proxy. No hardware capacity reading. BatteryHistory still retains 96 quarter-hour slots.
- Link keeps the existing control verification, three-drop pause and manual Retry. Two interrupted discoveries after the same command add 1.2 seconds before that command. Check the Bluetooth report on the iQOO if interruptions persist. Coincidence with a command does not prove causation.
- AmbientPlayer supports five generated sounds and a second layer. MindFlowService is a mediaPlayback foreground service with Stop. Explicit background opt-in is separate from Stay connected.
- OfflineTranslation uses ML Kit Translate 17.0.3. Models are acquired explicitly over Wi-Fi. Phrase translation is local. External conversation mode still depends on an installed app. The four native ABIs account for most of the APK size.
- DailyProfile stores three local time slots per monitored pair. Scheduled ANC needs a reported mode and verified profile. Restoration is best-effort. Use Stay connected to continue while backgrounded. A killed process cannot run schedules.
- PortableBackup validates a versioned CRC and typed preferences before a confirmed import. Files contain identifiers and personal records. They are not encrypted. Do not commit backups. Existing automatic backups cover listening data only.
- Both widget sizes have tinted translucent surfaces and dial shortcuts. The animation mesh is allocated on first draw and projection uses a lower frame budget.

Verification included 17 Robolectric tests, 331 protocol checks, standalone battery, ambient, timer, recovery and upgrade checks, JavaScript motion and popup checks, and all 37 packaged WebView assets. Checked package identity, APK signing, alignment and 16 KB native library offsets.

All 17 packaged UI scenarios passed across runs. Corrected an incomplete simulated hearing state and reran after Chromium navigation timeouts. The new beta scenario passed separately with screenshots and a simulated Android bridge. Tests do not exercise ML Kit model downloads or real audio hardware.

Physical checks outstanding on vivo I2501 Android 17 with the Air 7 Pro include installing over Test27, retaining Stats, observing automatic recovery across LHDC changes, background output and Stop, language download and airplane-mode translation, scheduled ANC restoration, and launcher widget taps. Use low media volume during audio tests.

## 4.0 Beta 1 intake before implementation

One update over Test27. Preserve its signing identity, data and controls. Combine independent battery estimates, Bluetooth recovery, background ambient mixing, offline translation models, scheduled profiles, portable settings and history backup, widgets and motion optimizations. Verify the combined APK and distinguish simulated checks from on-device tests.

## Test27 build and verification

Earshot-Pro-Test27.apk is version 3.1.0-test27, code 40, package `io.github.muzammilpatel.air7pro.test7`. SHA-256 is `5697f4b609195eb829c98a593271f79deeda7bc9d771ed9794e39e91b4ecc1a5`. Signature, same signer as Test26, package and alignment verified. Install over Test26 without clearing data.

Settings → App → Disconnected animation uses global waveMotion, default false for Silk Loop. Sound Wave is the alternative. Both pause off Home and respect reduced motion. The previous sphere remains a static canvas fallback. The stage and battery lanes stay mounted through control loss.

Sound → Listening tools includes phone-generated offline Rain, Surf and Deep noise. MindFlow uses a routed AudioTrack with silent lead-in, low gain and focus handling. Playback is foreground only. Translation passes explicitly submitted text to Android or Google Translate, and the empty action opens Google Translate. No built-in live interpreter or firmware changes. Both widget layouts show status when controls are unavailable and link to Sound via the case label or status strip.

Discovery query spacing is 120, 400 or 700 ms according to previous short drops. Stability requires 20 seconds after discovery, so the quiet handshake cannot erase the failure budget. Retain the three-drop pause and manual Retry under My devices.

13 Robolectric tests passed including both widget layouts, 16 packaged Chromium scenarios passed with simulated bridge data, and 331 synthetic protocol checks passed. Standalone Test27Checks, session, upgrade, motion and profile checks passed. Reviewed screenshots from the signed build. Physical iQOO 15 and Air 7 Pro tests still needed for RFCOMM reliability, media routing, sound quality, launcher and translator behavior. Start at low volume, verify route removal stops playback, and copy a Bluetooth report if the link drops again.

## Test27 intake before implementation

Roadmap clarification adds translation and enhanced widgets alongside MindFlow.

Implement Silk Loop and Sound Wave with a persistent choice, offline ambient sounds and control link recovery. Preserve the Test26 signer, package, saved data and disconnect sequence.

## Test26 build and verification

Earshot-Pro-Test26.apk is 3.1.0-test26, code 39, package `io.github.muzammilpatel.air7pro.test7`. SHA-256 is `1fc94d2a252f849478c6f7a319e58cd373fd0148ff731342d0ef809041a46cac`. Install directly over Test25. Signature and alignment verified, certificate matches Test25. No storage or Bluetooth protocol changes.

Home keeps the model and battery tracks mounted. If the control socket closes first, the last reading is labelled and dimmed until the audio route disconnects or fresh data arrives. The drain uses the visible tracks only. My devices holds connection status, setup, retry and the device list. Sound holds playback and volume. The sphere uses a transparent Blender render from android/tools/render_orb.py and lightweight CSS motion.

All 15 check_startup.py scenarios passed against the signed APK in Chromium with WebGL disabled and simulated bridge events. The new handoff test covers a personalized Air 7 Pro name and control loss followed by route removal. Node motion and profile checks passed. Reviewed separate software WebGL previews. Physical verification on the iQOO 15 is still needed. With motion enabled, start from visible levels, close the case and watch the right, left and case bars. Reopen during the animation and confirm live levels resume. A Bluetooth report is useful if the control socket still drops.

## Test26 intake before implementation

Prioritize the reported Home regression. Keep the hero and battery animation mounted while Android switches between the verified and media-only states. Move status and paired choices to My devices and transport to Sound. Create a new Blender sphere, keep reduced motion and preserve Test25 automation and backups.

## Test25 build and verification

Earshot-Pro-Test25.apk is version 3.1.0-test25, code 38, package `io.github.muzammilpatel.air7pro.test7`. SHA-256 is `99019466a50bd83c34046a83138b567b57b16a2fecd31162c684df58ca3f1e8d`. The certificate matches Test24. Install over it without clearing data.

Sound → Automation adds per-output auto_sound, auto_game and break_minutes preferences. The timer uses elapsed time, an in-process alarm and a foreground notification. It expires once, skips stale delivery and cancels on output replacement or process death. The final fade uses DynamicsProcessing input gain. It never adjusts Android volume. The pause key targets the Android media session.

Android playback categories drive temporary 10-band profiles and the opt-in verified gameMode switch. No package monitoring. Preserve the six-band hardware protocol, readback checks and manual override. The session only restores Game mode it enabled. Lost control or a killed process may leave hardware Game mode enabled. Notifications and Stay connected are needed for background break reminders.

The initial packaged simulation passed 13 scenarios with one pairing timeout. Pairing passed in isolation on the final signed APK, as did automation, standard audio and reconnect. APK alignment, signature and packaged assets verified.

SessionChecks exercises countdown, fade, cancellation, stale expiry, break reset, game grace and device change. Regression checks cover 331 protocol assertions, EQ, upgrade, history, battery, animations and popup behaviour. No physical iQOO or earbuds attached. Test tagged game playback, exit the game for 15 seconds, check earbud readback and try the five-minute timer with screen off. Verify alerts and manual control after interruption.

## Test25 intake before implementation

Add opt-in audio automation, temporary gaming profiles, a sleep timer and listening break reminders. Preserve the dock, backups and manual controls. Use Android playback categories where available, avoid collecting app usage history, and keep the Test24 signer.

## Test24 build and verification

Earshot-Pro-Test24.apk is 3.1.0-test24, code 37, package `io.github.muzammilpatel.air7pro.test7`. SHA-256 is `1c98805fcca05a3ace207239decda632cd040851f62bc788fb07e94e704df0b5`. Signer matches Test23. Update directly without clearing storage.

The dock follows the screen recording with an expanding glass highlight and release-to-select gesture in Android WebView. Its translation is independent of scale. Support tap and reduced motion. No iOS runtime is involved.

HistoryBackup stores validated Test23 listening snapshots in three rotating private slots. It checks changed history at listening saves about 15 minutes apart and flushes on app stop. The latest valid local copy can be merged on request. An independent document needs a one-time Android picker grant through Stats → Choose auto file. Do not commit real listening files. Manual export and restore remain available.

Per-profile phone tuning adds 10 gains at 31 Hz to 16 kHz with ±6 dB bounds, four listening presets and Flat. Existing hardware EQ retains six bands. Hearing strength per ear scales the existing correction from 0 to 100%. All phone effects are bypassed during testing. Android can refuse global effects.

Signature, alignment, packaged assets, 331 protocol checks, EQ interpolation, history, upgrade, battery and motion checks passed. The initial build passed 13 simulated UI scenarios. Rechecked dock alignment, dashboard, history and standard audio on the final signed revision. Automatic save throttling, local recovery, document writing and opt-out were tested using simulated Android I/O. Verify touch tracking, persisted file access across restart and audio effects on the physical iQOO.

## Test24 intake before implementation

Use the supplied dock recording as a motion reference. Add automatic listening backups while preserving manual export and merge. Extend phone EQ, presets and hearing calibration without changing the six-band earbud protocol. Retain package, signing key and Test23 listening format.

## Test23 build and verification

Earshot-Pro-Test23.apk is version 3.1.0-test23, code 36. The package `io.github.muzammilpatel.air7pro.test7` and Test22 signing certificate match. SHA-256 is `0d0e9edad441e6f15d828c6aac25965e7899c3a6daeba57a6102e58cbff506a6`. Install over Test22 without clearing storage.

The listening preference keeps its old rows. Added played and pair lines for lifetime and per-profile playback. Lifetime starts with retained phone playback. Device totals begin with Test23. Stats still distinguishes wear from sound and uses 7 and 30 day windows. Only intentional taps, horizontal drags and keyboard input select days. Back up and Restore use Android documents and validated, checksummed plain text. No settings or PC logs are exported. Never share real backups in Git.

Saves after ten accumulated seconds of playback at the next sample, each changed minute of wear and on leaving the activity. Android-only sampling runs every five seconds on screen or fifteen seconds in the background with Stay connected enabled. Android may suspend sampling. Monitored output and Android media activity are estimates. Standard playback retains the prior OFF category. No new earbud commands.

HistoryChecks covers legacy input, restarting the store, separate pairs, lifetime retention, duplicate imports and bad backups. Packaged UI tests reproduce 0 minutes on Monday and 2 for the week. Physical Android 17 validation remains pending. Compare Stats before and after installing, test Back up and Restore in a private folder, then compare totals after playback with the screen off and the earbud control link unavailable.

## Test23 intake before implementation

Prioritize the Stats report. Keep the existing listening store and signer. Improve save frequency, distinguish selected day from week totals, track playback during control interruptions where Android permits, and add local per-pair playback, lifetime totals and user-directed backup and restore. Existing records have no earbud identity. Never retroactively assign them.

## Test22 build and verification

Earshot-Pro-Test22.apk is 3.1.0-test22, code 35, package `io.github.muzammilpatel.air7pro.test7`. Certificate matches Test21. APK SHA-256 is `7db4de1d00388c9e6cd2e806b874f765a811f4353ac1a470ce2e3fe337d08afd`.

A single labelled dock adapts to four or five tabs. Home belongs inside nav-pill so the glide index counts Home. The Air 7 Pro product ID 064C12 gets its own render proportions. The green finish palette applies to all profiles using Racing Green. No new meshes or measured product dimensions. My devices shows per-component meters only for labelled vendor readings. No changes to Android Bluetooth code.

APK alignment and signature passed. Compact dashboard checks cover four and five tabs, navigation highlight position, zero and missing battery levels. Checked WebGL Home, My devices and Colour visually using simulated readings. Test on an actual iQOO for WebView blur and GPU performance. Preserve the previous connection test procedure.

## Test22 intake before implementation

Preserve Test21 Bluetooth behaviour and signing identity. Bring the bottom navigation together into one translucent labelled dock, refine the Racing Green render against the supplied reference, and improve device cards without inventing battery values. Check compact layouts and reduced motion.

## Test21 build and verification

Earshot-Pro-Test21.apk is version 3.1.0-test21, code 34, package `io.github.muzammilpatel.air7pro.test7`. The signer matches Test20. APK SHA-256 is `0b74256fb76f2006758ae758c0b454d8870d75096bbc6413597e11bddbb92ee3`. Install in place.

Home shows separate audio and control status. Tap the row for My devices. Monitor changes which connected output Earshot watches. Connect remembers a paired device and opens Bluetooth settings. Only a resolved address is retained in private Android preferences. Android manages media routing.

A returning visible address within five seconds keeps the previous retry deadline and pause. A control loss on its own no longer updates last-seen location or schedules an away reminder. The socket still closes immediately on media removal. No new vendor commands were added.

Passing checks include APK alignment and signature, 331 protocol checks, upgrade and battery history, motion and popup checks, simulated packaged dashboard and reconnect tests, and a synthetic socket test with a route gap after each of three drops followed by manual recovery. No physical phone was attached. On the iQOO, play music for a minute with competing apps closed. If controls drop, copy Settings → Bluetooth report before Retry. Check the monitored pair after reopening with two devices available.

## Test21 intake before implementation

Keep the Test20 signer and recovery pacing. Separate Android audio and control status on Home, surface paired and connected outputs, remember explicit monitor selection and preserve retry limits through brief same-address route gaps. Check for false separation alerts. No physical Test20 report is available yet.

## Test20 build and verification

Earshot-Pro-Test20.apk is version 3.1.0-test20, code 33. Package `io.github.muzammilpatel.air7pro.test7` and signer match Test19. Install over Test19 without clearing data. APK SHA-256 is `b9415820eb8eab830f86837583a578f09a3eed42a04571f7d6712bf1109ffbd6`.

Home retains Android media controls during recovery. After a verified socket fails within 20 seconds, the next verified connection waits eight seconds before paced discovery. Recovery skips automatic colour lookup. Three short verified drops pause retries until manual retry or a new session. The report records the transport, quiet interval and last response.

APK signing and alignment, 331 protocol checks, upgrade and battery checks, motion and popup checks, packaged UI simulations and a synthetic socket test with three drops and manual recovery passed. Physical stability on Android 17 remains unverified. Close competing control apps, leave Bluetooth on and play audio for 45 seconds. If it drops, copy Settings → Bluetooth report before tapping Retry and record whether playback continued. A failure during quiet recovery would narrow the investigation to events before settings discovery.

## Test20 intake before implementation

The Test19 Android 17 log contains three failed secure opens followed by successful fallback connections and verified profiles. Socket reads then fail after 3–4 seconds. Last commands were colour twice and noise once. The 3, 6 and 12 second retry schedule worked. The log cannot identify the party closing the socket or prove a particular command caused the failure.

Keep normal discovery and the Test19 signing identity. On repeated drops, isolate profile verification from discovery, log whether the socket survives without more requests, and limit automatic retries while retaining Android media controls and manual retry. Never simulate battery or listening data.

## Test19 build and verification

Earshot-Pro-Test19.apk is version 3.1.0-test19, code 32, package `io.github.muzammilpatel.air7pro.test7`. This is a signing change only. Preserve this package and signer for subsequent builds. Test18 cannot be upgraded in place. Save anything important before uninstalling the old package.

- APK SHA-256 `e7bea4479baf4e4a759ad8e8a53be8970d860d149ede858abeb6a15c95694f64`
- Public signer SHA-256 `c149eb914ff0bb202a64d41c7549419ce8fc88b09b0093d49285ece887d19cb6`
- PKCS12 alias `earshot-release`. Separate private backups are required. See README for offline signing instructions.
- The downloaded keystore copy signed the release successfully. APK signature, alignment, launcher, package ID, version and 34 web assets verified. Three simulated UI checks passed for fallback startup, standard audio and battery history. Physical installation and radio operation remain unverified.

## Test19 signing change before implementation

The owner approved creating a new signing key and reinstalling because the Test18 private key is unavailable. Keep the Test18 package ID and features. Build Test19 as version code 32. A one-time uninstall is required, which removes local app data. Keep the new signing backup and password outside Git. Future updates must use the same package and new key with an increasing version code.

## Test18 build and verification

Earshot-Pro-Test18.apk is version 3.1.0-test18, code 31. The Test17 signing certificate and package `io.github.muzammilpatel.air7pro.test7` match. APK SHA-256 is `612835fc5966a2e64eec2f18cce7a0a730ef92cf8e1f6442af7a29b652ab680e`. The cumulative local patch starts at 94f6db1. No remote release was made.

- Stats displays a per-output 24-hour history, keeping the last verified battery sample per 15-minute interval. The app filters expired samples on read and prunes on new reports. It does not poll more frequently. Missing values are encoded as -1. A new output clears pending early reports. Android Bluetooth name fallback can group identical names when no address is available.
- Both widget layouts show charging and honour the selected low-bud threshold. Case rings turn low at 15%. In Settings, two optional per-pair notifications cover a low case and charging to 90%. The case warning resets at 25%. The ready alert requires an observed charging session and both levels on the same connection.
- All 331 protocol checks, saved-data upgrade checks, battery history and alert logic checks, animation and popup tests passed. Eleven packaged simulations passed with fallback graphics. The history scenario also passed with WebGL enabled. Signing and alignment verified.
- On Android 17, update over Test17 without clearing data. Verify both widget layouts, switch pairs, check Stats after several reports and try the opt-in alerts with notification permission. Physical Bluetooth, audio, widget rendering and notification delivery remain unverified. Some cases turn off the Bluetooth connection while charging.

## Test17 build and verification

The previous local APK was Earshot-Pro-Test17.apk, version 3.1.0-test17, code 30. Its SHA-256 digest is `49139b662212806c1bcef707f072e301cefac760807fc26bf5dd55726a62581e`. The Test16 package and signing certificate match. The source patch is cumulative from 94f6db1. No remote release was made.

- Home drains the visible meter tracks in reverse order on disconnect. Right and left are 520 ms apart when both are raised. The case drains at lid close. The renderer uses its motion clock and cancels pending steps on a device change. The numeric readings are never simulated.
- Colour supports a full horizontal turn with a front reset. Air8 and Air 7 use approximate proportions of the existing meshes. WebGL is required for rotation.
- Music, Voice and Travel are user-saved EQ slots per output. Applying a slot uses the regular Custom path. Hearing calibration shows the frequency and stops if the app hides or changes output. The saved hearing curve remains shared.
- Listening adds live battery imbalance. The case widget cache and first alert threshold are per pair. The noise tile adds battery level and the notification indicates charging. Existing charge reminders and listening history remain shared.
- Upgrade checks, 331 protocol checks, popup timing, reverse motion, partial reports, reconnect interruption, pointer capture and full rotation passed. All ten packaged UI scenarios passed with simulated Android callbacks and fallback rendering. The packaged WebGL preview changed after dragging and returned to an identical front screenshot. Android signing and alignment checks passed.

### Device verification still needed

Install over Test16 without clearing data. Check one-bud charging, both return sequences and an Air8 to Air 7 Pro switch during closing. Confirm saved curves after restarting the app, alert delivery, tile actions, case cache and notification behaviour on the physical phone. Browser simulations use a mock Android bridge. They cannot verify Bluetooth stability, audio output or vendor firmware behaviour.

## Test17 intake before implementation

The baseline for this work was Test16 (3.1.0-test16, code 29). The Git base is Test6 at 94f6db1. Preserve the cumulative local changes. Test7 through Test16 use the separately signed package `io.github.muzammilpatel.air7pro.test7`. Match the installed certificate and package for upgrades. Never clear the user's app data or commit signing material. The Gradle default package differs.

Test7–13 added saved-data recovery, connection sequencing, verified model controls, opening and closing motion and staggered meters. Test15 added per-device preferences, setup and connection notices. Test16 retained the Air8 name and finish on disconnect, hid incomplete readings during verification and reset motion on a device switch. Test16 passed 331 protocol checks, upgrade checks, nine simulated WebView scenarios and motion and popup checks. Physical stability on Android 17 vivo I2501 remains unconfirmed.

The next build should reverse the opening sequence on disconnect. Drain right then left as the buds return and finish with the case. Keep animation separate from actual battery readings. Check interrupted motion, reduced motion, single-bud reports and Air8 to Air 7 Pro switching. Review the roadmap for case interaction, model artwork, sound profiles, hearing, battery analytics and Android controls. Use verified reports for hardware actions.

## Historical notes

## Starting point for 3.1.0-test4

The owner reports that 3.1.0-test3 (version code 16, commit `4482475`) stays on a blank screen or the splash screen on the iQOO 15. The previous checks exercised the browser UI and simulated Bluetooth callbacks, but did not start the Android application and launcher activity together. No phone crash log was supplied. Keep the existing app data, package ID and signing identity for an in-place update.

## Work requested before changing the app

1. Investigate cold start, including first run without Nearby devices permission, a returning user and a connected Bluetooth output. Check the native startup path and the bundled WebView. Record what can be reproduced and any limits of the test environment.
2. Restore the original Earshot Android layout and controls. Use the supplied screenshot for the translucent glass treatment. Keep device selection easy to reach when only one media output is connected.
3. Preserve the Racing Green model, model-specific Bluetooth controls, standard Android audio tools and paired-device list. Keep device addresses and signing keys out of the repository.
4. Run startup, protocol, device selection and UI checks. Build and verify the APK. Record results here and commit the source changes separately.

## Phone checks

Install the new APK over test3. With Bluetooth disabled, open the app and confirm that Home and Settings respond. Enable Bluetooth and allow Nearby devices. Check the Air 7 Pro and iQOO TWS 1e in the device list. Reopen the app while connected. Confirm that playback follows the Android media output and noise controls appear only for a verified profile.

## Test4 results

The test3 APK assets reproduced two startup failures in Chromium with simulated WebView limitations. An exception while creating a WebGL context prevented the JavaScript update handler from registering. A missing `Element.checkVisibility` method interrupted the first state update during a text animation. Either can prevent startup from finishing. The exact condition on the iQOO 15 remains unconfirmed.

Test4 (version code 17) loads the controls before requesting graphics contexts. The native launch screen checks for a completed state update and a WebView frame. While the app is in the foreground, a 15-second timeout or a lost renderer prompts one automatic restart without 3D. If the second attempt fails, the screen offers Retry and Bluetooth settings. The timer pauses during permission dialogs.

Home and the icon dock use the original arrangement. Open the device picker beside Settings for connected and paired devices. The pencil opens Rename. Translucency applies within Earshot in both themes. The app requests no overlay permission.

### Checks completed

- All four Android 14 Robolectric tests passed for first launch with permission denied, bounded retry, pausing for permission and replacing a lost renderer. Robolectric simulates the Android lifecycle and does not draw a real WebView.
- All five packaged WebView checks passed for a missing visibility API, failing graphics, static artwork, Bluetooth off and a standard audio device. The UI suite also checked the original dock, device picker, narrow layout and 3D case views.
- All 289 standalone protocol and device selection checks passed. Simulated RFCOMM and Android output callbacks also passed.
- APK signature, alignment, launcher, embedded UI assets and matching test3 signing certificate verified. The SHA-256 digest is `ae62f51d247c6f109bfc98de5e8e57fc472c7b0722df64cfd3a2c40701cf0d8c`.

The iQOO 15 and physical earbuds were unavailable. The phone checks above remain necessary to confirm the reported symptom and real Bluetooth operation.

## Test5 intake before implementation

The Android 17 report copied from test4 includes repeated reason 4 exits, some labelled JavaCrash. The list has no exception class, message, stack frame or per-exit version. The header in test4 identifies the reporting build. Some entries may refer to an earlier build or another process. Keep the original layout and settings. Investigate the native launch, Bluetooth and notification paths. Improve local crash capture and distinguish historical exits from trace evidence before attributing a cause. Verify the upgrade signature and regression tests.

The follow-up screenshots show a successful Air 7 Pro battery read and alternation between the verified controls and Android A2DP. Prioritize transport-specific disconnects, stable device selection across route changes, short-session retries and a copyable connection history. A change in the controls alone does not establish a Java crash or a loss of media audio.

## Test5 results

3.1.0-test5 is version code 18. Install it over test4 to retain preferences. The original translucent design, Racing Green model and device selector remain in place.

- Earshot now distinguishes Bluetooth Low Energy disconnect broadcasts from classic Bluetooth. When Android omits the transport, the app relies on the control socket and audio route callbacks for disconnects. A new media port with the same visible Bluetooth address keeps its control session. A different device still goes through identification.
- Socket read and write failures share a retry schedule. Short sessions back off from 3 to 60 seconds. A session lasting at least 30 seconds resets the delay. An old reader cannot close a replacement socket. The foreground notification service avoids duplicate starts while active.
- Settings includes a Bluetooth report even in Android audio mode. It records up to 32 recent events in memory and excludes packet contents, addresses and names. A Java crash handler installed during application attachment writes the exception classes, code locations, last recorded stage and recent Bluetooth history to private storage excluded from backup. Android exit history is listed separately. Untagged exits may predate the installed build. Copy leaves the crash report available until Clear.
- Nine Android 14 Robolectric tests passed. These covered startup and recovery, transport-specific disconnects, media port replacement, backoff, the notification with 100% battery readings and no case reading, and private crash capture. All 289 protocol and selection checks, simulated RFCOMM exchange and audio inventory simulation passed. Six packaged browser scenarios passed, including the transition from advanced controls to Android audio and back, plus the separate UI suite.
- Verified APK signature, matching test4 certificate, alignment, launcher and all 32 packaged web assets. APK SHA-256 is `27b08cd1ec7467f5e19070f1b49dcc509dc208229e6f7ea40f3673f32938e757`.

### On the iQOO 15

Keep the Air 7 Pro connected, open Earshot and play audio. Check whether the controls persist when audio stops and resumes. If the view switches back to Android audio, use **Settings → Bluetooth report → Copy** before restarting. If Earshot exits, reopen it and use **Settings → Earshot stopped unexpectedly → Copy**. Review reports before sharing. No physical phone or earbuds were available during development. The precise cause of the Android 17 Java exits and connection stability on this hardware remain unconfirmed.

## Test6 intake before implementation

The owner supplied the same test5 session twice. Count this as one observation. The socket opened in 134 ms and the hardware profile was verified 2.594 seconds later. Android reassigned the media port at 110.428 seconds and Earshot recognized the same Bluetooth address. No close or retry appears in that history. The report cannot confirm uninterrupted playback, individual control responses or installed firmware.

Test5 keeps Bluetooth check results onscreen and copies only the event history. Include the current check results and available firmware versions in the copied report. Distinguish an unrun check from a timeout, keep Copy passive, and prevent results from a previous device appearing as current. Preserve the existing UI and transport behavior.

## Test6 diagnostics

3.1.0-test6 (version code 19) uses the same package ID and signing certificate as test5. This update adds a firmware query to the existing read-only test and leaves automatic discovery, connection handling and the dock unchanged.

1. Install over test5. Connect the Air 7 Pro and wait for the verified controls. Keep the charging case open if you want to check whether its firmware is available.
2. Open **Settings → Bluetooth check → Test**. Wait for the six Air 7 Pro results. Reply times are for control commands. They do not measure playback latency.
3. Tap **Bluetooth report → Copy**. Review the report before sharing. It includes recent connection events, the verified profile code, test results and numeric firmware versions received during this connection. Other version formats can be viewed under **About Earshot Pro**. A missing case version can mean the case has not reported one.
4. Copy does not contact the earbuds. After a disconnect the previous test results are cleared. If controls are unavailable, Copy still provides the event history. Crash reports remain separate.

The owner’s test5 log contains no firmware versions. The earlier realme Link screenshot shows 1.1.0.85. Test fixtures use synthetic replies and do not establish what is installed now.

### Test6 verification

All 11 Android 14 Robolectric tests and 295 protocol and device selection checks passed. Simulated RFCOMM and audio callbacks, six packaged browser scenarios and the UI suite passed. These cover an empty firmware reply, distinct left and right versions, cleared device results, the Test and Copy buttons and Android audio fallback. Checked alignment, signing certificate, launcher and 32 web assets. APK SHA-256 is `12393d228aa9b9639053e77566fdf1ce85dc70f9c5a2a841f982f1f6176db8ec`. Physical testing on Android 17 with the Air 7 Pro is still needed.
