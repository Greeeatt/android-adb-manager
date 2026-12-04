# Android ADB Manager

Android package manager and device toolkit for Android 8.0+ (ADB Wireless debugging requires Android 11+).

## Connection model

The app uses **one connection path only**: Android Wireless debugging pairing followed by an authenticated ADB TLS connection. It discovers the pairing and connect services through Android NSD/mDNS and keeps its ADB identity in the app-private `filesDir/adb/` directory.

The design borrows the wireless-debugging authorization flow used by Shizuku, but this app is independent:
- No Shizuku application, SDK, API, or server is installed or required.
- No legacy ADB TCP/5555, USB mode, root, or alternate connection fallback exists.
- Pairing uses the six-digit code shown by Android. The TLS connect port is a separate, dynamic port.
- The authenticated ADB shell runs with Android's shell identity (UID 2000); the permissions available to it depend on Android version and OEM firmware.

**Scope note:** Shizuku's complete architecture additionally starts its own `app_process` daemon and exposes privileged system-service calls through Binder. This project reuses the Wireless debugging pairing/TLS connection principle only; it does not claim Shizuku-compatible Binder APIs. Device operations are issued over this app's own ADB shell connection.

## Features

- Installed-app inventory with user/system/disabled filters, search and sorting.
- Single and bulk package actions: disable/enable, clear data, uninstall for user 0, restore with `cmd package install-existing`, and extract APKs.
- Conservative debloat guidance: core Android components are protected, vendor groups receive caution, and unknown packages are not declared safe.
- Wireless debugging discovery, six-digit pairing, and TLS connection on Android 11+.
- Install local APK, APKS and XAPK files over the active ADB TLS connection.
- ADB shell console with command history and output copy.
- Display-size/DPI changes with a 15-second confirmation and automatic rollback.
- Reboot, Recovery and Bootloader commands where supported by the device.

## Connect a device

1. On the target device, enable Developer options and **Wireless debugging**.
2. Open **Pair device with pairing code** in the Wireless debugging screen.
3. In this app, open the ADB tab and tap **Find device**. Select the Pairing service, enter the six-digit code shown by Android, and tap **Pair device**.
4. Select the discovered TLS connect service. Its port is different from the pairing port and can change; tap **Connect over TLS**.
5. Keep Wireless debugging enabled while using the connection. Android may require a new connection after reboot or after Wireless debugging is toggled off/on. Pair again only if the saved trust is revoked.

Android 8–10 can install and run the app, but those versions do not provide the Android 11 Wireless debugging pairing flow. As the project deliberately has no TCP/5555 or USB fallback, ADB remote actions are unavailable there.

## Safety and limitations

- The app does not obtain root or silently enable ADB.
- ADB shell permissions vary by Android release and manufacturer. Not every system package can be changed.
- Clearing app data and uninstalling for user 0 are destructive operations; verify the selected packages.
- The shell tab runs commands as UID 2000. Only run commands you understand and only on devices you are authorized to administer.
- APK installation uses Android's system file picker; the app does not open an unauthenticated HTTP upload server on the local network.

## Build

Run `./gradlew assembleDebug`. Debug output: `app/build/outputs/apk/debug/app-debug.apk`.

The workflow also builds a development-signed release APK using the Android debug signing config. It is suitable for testing and direct installation, not Google Play distribution.

## GitHub Actions

Pushes to `main` build debug and release APKs. Concurrent builds for the same ref cancel the older run to avoid wasting Actions minutes. Download the ZIP from the latest successful run under **Artifacts → android-adb-manager-apks**. Tags matching `v*` also attach the APKs to a GitHub Release.
