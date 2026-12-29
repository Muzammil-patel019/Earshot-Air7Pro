# Earshot Pro Android handout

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
