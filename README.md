# Android Update Control

Minimal Java Android app for controlling three update-related settings on Samsung devices through Shizuku (ADB backend; no root required).

## Controls

- FOTA Agent: enable/disable `com.wssyncmldm` for Android user 0.
- Software Update Agent: enable/disable `com.sec.android.soagent` for Android user 0.
- Automatic OTA scheduling: set `global ota_disable_automatic_update` to `1` (blocked) or `0` (allowed).

Each switch is independent. The app reads the actual state from the device and verifies writes after applying them. The Shizuku UserService only accepts the two package names above; it does not expose arbitrary shell execution.

## Build

Requirements: JDK 17, Android SDK Platform 35, and Gradle 8.9.

```bash
gradle :app:assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

On Windows PowerShell or CMD, run the same Gradle task from the repository directory. If Gradle is not installed, open the project in Android Studio and run the `assembleDebug` task from the Gradle tool window.

## Device setup

1. Install and start Shizuku.
2. On non-rooted devices, start Shizuku using Wireless debugging or ADB.
3. Open Update Control and grant its Shizuku permission.
4. Use the three independent switches.

Shizuku's ADB-backed service must be started again after a device reboot. The Android package states and global setting changed by this app are persistent and are not reset merely by rebooting.

## Important

Disabling OTA agents prevents the normal update components from running for user 0; it does not delete a previously downloaded OTA package or prove that a previously staged installation has been cancelled. Re-enable the agents and set the OTA flag to `0` to restore these three controls to their enabled/automatic values.
