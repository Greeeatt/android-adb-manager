# Android ADB Manager

On-device Android application for ADB package management, shell commands, wireless debugging and system tools.

## Stack

- Kotlin 2.1.20, Jetpack Compose Material 3
- minSdk 26 (Android 8.0), targetSdk 35, compileSdk 35
- Gradle 8.10.2, Android Gradle Plugin 8.7.3, JDK 17
- adb-kt for ADB TCP/TLS, NanoHTTPD for local APK upload, ZXing for QR codes

## Implemented modules

- Package inventory from PackageManager, user/system/disabled filters, search and sorting.
- Single and bulk package operations: disable/enable, clear data, uninstall for user 0, restore with install-existing, extract base APK.
- Conservative debloat hints: protected system packages, caution groups and unknowns. No package is universally marked safe because OEM firmware dependencies vary.
- Android 11+ Wireless debugging pairing over SPAKE2/TLS and dynamic mDNS discovery of pairing/connect service ports.
- Classic ADB TCP/IP connection for an already-enabled TCP port.
- Local HTTP upload server on port 8080, tokenized URL, QR code, drag-and-drop APK/APKS/XAPK upload and ADB install.
- Shell command console, quick commands, history and copy output.
- Display size and density changes with a 15-second confirmation countdown and automatic rollback.
- Device reboot, Recovery and Bootloader commands.

## Connection requirements

The app does not obtain root or silently enable adbd. On Android 11+, enable Developer options → Wireless debugging and start the system “Pair device with pairing code” screen. ADB pairing and connect services use separate dynamic ports published via mDNS. On Android 8–10 or TV devices, TCP port 5555 must already be enabled by an authorized method. A normal app cannot enable this privileged adbd mode on its own.

The ADB RSA key is stored under the app-private filesDir/adb directory. Uploaded files are processed by the connected ADB client; use the local upload server only on a trusted network.

## APK builds

GitHub Actions builds debug and development-signed release APKs on pushes to main, manual runs and tags named v*. The release build uses the Android debug signing configuration to make CI output installable; this is not a Play Store signing key.

To download: open Actions → Build Android APK → latest successful run → Artifacts → android-adb-manager-apks. Download the ZIP and install the debug APK or the development-signed release APK. Version tags also attach APKs to a GitHub Release.

Local build: run ./gradlew assembleDebug.
