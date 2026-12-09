# AZAuto

**Created by Adham Elzamel**

AZAuto is an Android Auto projection app for watching IPTV, official YouTube videos, and videos saved on your phone from the car screen. The phone acts as the media source and remote control.

## Features

- Android Auto custom projection with a shared car screen.
- IPTV M3U playlists and Xtream Codes sources.
- Live TV, movies, series, episodes, favourites, and authorized downloads.
- Official YouTube IFrame playback without stream ripping or unofficial downloading.
- Phone video library playback, including a chosen phone folder that is remembered and shared with the car screen.
- Phone playback controls and car-side source menus.
- Country-specific news headlines and phone-location weather, with 15, 30, or 60-minute refresh.
- English, Arabic, and German interface.
- AZAuto launch screen.
- In-app updates from public GitHub Releases.
- Optional Shizuku installation for updates, with Android's normal installer as fallback.

## Install

1. Open the [latest release](https://github.com/adhamelzamel1-hash/AZAuto/releases/latest).
2. Download `AZAuto-<version>.apk`.
3. Open the APK on your Android phone and allow installation from this source if Android asks.
4. Connect the phone to the car with Android Auto and choose AZAuto.

AZAuto requires Android 10 or newer. Custom projection support depends on the car head unit and Android Auto version.

## Update inside the app

1. Open AZAuto on the phone.
2. Tap **Updates**.
3. Tap **Check for updates**.
4. If a newer version is available, tap **Download and install**.

No GitHub account is required. AZAuto verifies the downloaded APK checksum, package version, and signing certificate before opening the Android installer.

If Shizuku is installed, running, and authorized for AZAuto, the update can be installed directly through Shizuku. Otherwise AZAuto opens Android's normal package installer.

## Media and privacy

- IPTV credentials are entered inside the app and stored with Android KeyStore.
- Phone videos stay on the phone and are not copied or uploaded. When you choose a folder, Android grants the app access to that folder and its subfolders until you change it.
- YouTube uses the official YouTube player. AZAuto does not download or rip YouTube streams.
- News uses Google News RSS search feeds.
- Weather uses Open-Meteo with the phone location. No background location is used.
- The app can use Wi-Fi or mobile data normally.

## Build

The project uses Java 17, Android Gradle Plugin 8.9.3, Gradle 8.14.3, compile SDK 36, and minimum SDK 30.

The `third_party/maven` directory contains the legacy Android Auto SDK and small AndroidX compatibility builds required to keep the working `android.support.v4` car stack while using Media3. Release signing keys are intentionally not included in the repository.

```bash
./gradlew :app:assembleRelease :app:testReleaseUnitTest
```

## Credits

Created by **Adham Elzamel**.
