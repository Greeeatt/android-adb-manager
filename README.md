# Android ADB Manager

An on-device Android ADB manager for Android 8.0+.

## Stack

- Kotlin 2.4.10 and Jetpack Compose Material 3
- minSdk 26, targetSdk 35, compileSdk 35
- Android Gradle Plugin 8.7.3, Gradle 8.10.2, JDK 17
- adb-kt for ADB TCP/TLS and SPAKE2 pairing
- NanoHTTPD for local APK upload, ZXing for QR codes

## Features

- Installed apps from PackageManager, user/system/disabled filters, search and sorting.
- Single and bulk actions: disable/enable, clear data, uninstall for user 0, restore with pm install-existing, extract base APK.
- Conservative debloat advice: protected Android components, caution categories and unknown packages. No third-party package is universally labelled safe.
- Android 11+ Wireless debugging pairing over ADB TLS with discovery of _adb-tls-pairing._tcp and _adb-tls-connect._tcp.
- Classic TCP/IP ADB connection for already-enabled ports.
- Local HTTP upload server on port 8080, token URL, QR code, drag-and-drop APK/APKS/XAPK upload and ADB installation.
- ADB shell command console with history, common commands and output copy.
- Display size and density changes with a 15-second confirmation/rollback countdown.
- Device reboot, Recovery and Bootloader commands.

## Connection requirements

The application does not acquire root and cannot silently turn on adbd. On Android 11+, enable Developer options → Wireless debugging and start the system “Pair device with pairing code” screen. Pairing and TLS connect use separate dynamic ports; mDNS discovery finds them. On Android 8–10 or TV devices, TCP port 5555 must already be enabled through an authorized method. A normal app cannot enable this privileged service by itself.

The ADB RSA key is kept in app-private storage under filesDir/adb/. Use the HTTP upload server only on a trusted local network.

## Build locally

Run ./gradlew assembleDebug. Debug output is app/build/outputs/apk/debug/app-debug.apk.

The workflow also builds a development-signed release APK using the Android debug signing config. This is installable but is not a Play Store signing key.

## Download the APK from GitHub

Open Actions → Build Android APK → latest successful run → Artifacts → android-adb-manager-apks and download the ZIP. Install the contained debug APK. When a v* tag is pushed, the workflow also attaches APKs to a GitHub Release.
