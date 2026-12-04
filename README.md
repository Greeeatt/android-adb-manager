# Android ADB Manager

Android package manager and device toolkit for Android 8.0+ (ADB Wireless debugging requires Android 11+).

## Connection model

The app uses **one connection path only**: the device's own Android Wireless debugging pairing service, followed by an authenticated ADB TLS connection to the local ADB daemon. It discovers local ADB services through Android NSD/mDNS and stores its ADB identity in the app-private `filesDir/adb/` directory.

The pairing user experience follows the Wireless debugging notification flow used by Shizuku:
1. Start pairing in Android ADB Manager.
2. The app starts a foreground service and discovers the local `_adb-tls-pairing._tcp` service.
3. When the service is found, the app posts a high-priority notification with an inline RemoteInput action labelled **Enter connection code**.
4. Enter the six-digit code shown by Android directly in that notification. The pairing request is sent to the local ADB daemon at `127.0.0.1`.
5. After pairing, discover the local `_adb-tls-connect._tcp` service and connect over TLS.

This app is independent of Shizuku:
- No Shizuku application, SDK, API, or server is installed or required.
- No legacy ADB TCP/5555, USB mode, root, or alternate connection fallback exists.
- Pairing uses the six-digit code shown by Android. The TLS connect port is a separate, dynamic port.
- The authenticated ADB shell runs with Android's shell identity (UID 2000); the permissions available to it depend on Android version and OEM firmware.

**Scope note:** Shizuku's complete architecture additionally starts its own `app_process` daemon and exposes privileged system-service calls through Binder. This project reuses the notification-based Wireless debugging pairing pattern only; it does not claim Shizuku-compatible Binder APIs. Device operations are issued over this app's own ADB shell connection.

## Features

- Installed-app inventory with user/system/disabled filters, search and sorting.
- Single and bulk package actions: disable/enable, clear data, uninstall for user 0, restore with `cmd package install-existing`, and extract APKs.
- Conservative debloat guidance: core Android components are protected, vendor groups receive caution, and unknown packages are not declared safe.
- Foreground pairing service, local mDNS discovery, notification inline code entry, and TLS connection on Android 11+.
- Install local APK, APKS and XAPK files over the active ADB TLS connection.
- ADB shell console with command history and output copy.
- Display-size/DPI changes with a 15-second confirmation and automatic rollback.
- Reboot, Recovery and Bootloader commands where supported by the device.

## Connect a device

1. On the target device, enable Developer options and **Wireless debugging**.
2. In Android ADB Manager, tap **Start pairing**. The app opens Developer options and starts looking for the local pairing service.
3. In Android Wireless debugging, tap **Pair device with pairing code**.
4. Pull down notifications. When **Service found** appears, expand it, tap **Enter connection code**, type the six digits and send.
5. Return to Android ADB Manager. Tap **Find TLS service**, then select the local connect service or enter its port and tap **Connect over TLS**.
6. Keep Wireless debugging enabled. Android may require a new TLS connection after reboot or after Wireless debugging is toggled off/on; pair again only if trust is revoked.

Android 8–10 can install and run the app, but those versions do not provide the Android 11 Wireless debugging pairing flow. As the project deliberately has no TCP/5555 or USB fallback, ADB remote actions are unavailable there.

## Safety and limitations

- The app does not obtain root or silently enable ADB.
- ADB shell permissions vary by Android release and manufacturer. Not every system package can be changed.
- Clearing app data and uninstalling for user 0 are destructive operations; verify the selected packages.
- The shell tab runs commands as UID 2000. Only run commands you understand and only on devices you are authorized to administer.
- Notification permission is required on Android 13+ because the pairing code is entered directly in the app's notification.
- The app connects only to the local device's ADB daemon. It does not expose an unauthenticated network upload server.

## Build

Run `./gradlew assembleDebug`. Debug output: `app/build/outputs/apk/debug/app-debug.apk`.

The workflow also builds a development-signed release APK using the Android debug signing config. It is suitable for testing and direct installation, not Google Play distribution.

## GitHub Actions

Pushes to `main` build debug and release APKs. Concurrent builds for the same ref cancel the older run to avoid wasting Actions minutes. Download the ZIP from the latest successful run under **Artifacts → android-adb-manager-apks**. Tags matching `v*` also attach the APKs to a GitHub Release.
