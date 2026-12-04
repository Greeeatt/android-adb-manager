# Android ADB Manager

On-device Android application for ADB package management, shell commands, wireless debugging and system tools.

## Stack

- Kotlin 2.1.20, Jetpack Compose Material 3
- minSdk 26 (Android 8.0), targetSdk 35, compileSdk 35
- Gradle 8.10.2, Android Gradle Plugin 8.7.3, JDK 17
- adb-kt for ADB TCP/TLS, NanoHTTPD for local APK upload, ZXing for QR codes

## Connection requirements

The app does not obtain root or silently enable adbd. On Android 11+, enable Developer options → Wireless debugging and use the system “Pair device with pairing code” screen. ADB pairing and connect services use separate dynamic ports published via mDNS. On Android 8–10 or TV devices, TCP port 5555 must already be enabled by an authorized method. A normal app cannot enable this privileged adbd mode on its own.

The ADB key is stored inside the app-private filesDir/adb directory. Never share that private key.

## APK builds

GitHub Actions builds debug and release APKs on pushes to main, manual runs and tags named v*. The release build uses the Android debug signing configuration to make the CI APK directly installable; this is a development signature, not a Play Store signing key.

To download: open Actions → Build Android APK → latest successful run → Artifacts → android-adb-manager-apks. Download the ZIP and install the debug APK or the development-signed release APK. Version tags also attach APKs to a GitHub Release.

Local build: run ./gradlew assembleDebug.
