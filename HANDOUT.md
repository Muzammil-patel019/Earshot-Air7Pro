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
