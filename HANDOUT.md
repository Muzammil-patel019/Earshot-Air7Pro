# Earshot Pro Android handout

## Starting point for 3.1.0-test4

The owner reports that 3.1.0-test3 (version code 16, commit `4482475`) fails to launch on the iQOO 15. The previous checks exercised the browser UI and simulated Bluetooth callbacks, but did not start the Android application and launcher activity together. No phone crash log was supplied. Keep the existing app data, package ID and signing identity for an in-place update.

## Work requested before changing the app

1. Investigate cold start, including first run without Nearby devices permission, a returning user and a connected Bluetooth output. Check the native startup path and the bundled WebView. Record what can be reproduced and any limits of the test environment.
2. Restore the original Earshot Android layout and controls. Use the supplied screenshot for the translucent glass treatment. Keep device selection easy to reach when only one media output is connected.
3. Preserve the Racing Green model, model-specific Bluetooth controls, standard Android audio tools and paired-device list. Keep device addresses and signing keys out of the repository.
4. Run startup, protocol, device selection and UI checks. Build and verify the APK. Record results here and commit the source changes separately.

## Phone checks

Install the new APK over test3. With Bluetooth disabled, open the app and confirm that Home and Settings respond. Enable Bluetooth and allow Nearby devices. Check the Air 7 Pro and iQOO TWS 1e in the device list. Reopen the app while connected. Confirm that playback follows the Android media output and noise controls appear only for a verified profile.
