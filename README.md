# AZAuto

**Created by Adham Elzamel**

AZAuto is an Android Auto projection app for watching IPTV, official YouTube videos, and videos saved on your phone from the car screen. The phone acts as the media source and remote control.

## Features

- Android Auto custom projection with a shared car screen.
- IPTV M3U playlists and Xtream Codes sources.
- Live TV, movies, series, episodes, favourites, and authorized downloads.
- Official YouTube IFrame playback without stream ripping or unofficial downloading.
- Phone video library playback.
- Phone playback controls and car-side source menus.
- Country-specific news headlines and phone-location weather.
- Arabic, English, and German interface with an in-app language selector.
- Verified AZAuto installation and updates through the companion Az installer.

## Install

1. Install the Az installer APK on your Android phone.
2. Open Az installer and choose **Install AZAuto**.
3. Confirm the installation in Android’s package installer.
4. Connect the phone to the car with Android Auto and choose AZAuto.

AZAuto requires Android 10 or newer. Custom projection support depends on the car head unit and Android Auto version.
Installing through Az installer does not change Android Auto's trusted-store requirements or guarantee that AZAuto appears on a car display.

## Install and update AZAuto

Open Az installer and tap **Check for AZAuto updates**. When an update is available, choose **Download and update**, then confirm the installation in Android’s package installer.

No GitHub account is required. Az installer verifies the GitHub release checksum, package name, version, and signing certificate before installation. The standard option opens Android’s installer. The optional Shizuku route requires Shizuku authorization and an additional in-app confirmation; it does not spoof installer-source attribution or change Android Auto’s trusted-store status.

## Media and privacy

- IPTV credentials are entered inside the app and stored with Android KeyStore.
- Phone videos stay in the phone gallery and are not copied or uploaded.
- YouTube uses the official YouTube player. AZAuto does not download or rip YouTube streams.
- News uses Google News RSS search feeds.
- Weather uses Open-Meteo with the phone location. No background location is used.
- The app can use Wi-Fi or mobile data normally.

## Build

The project uses Java 17, Android Gradle Plugin 8.9.3, Gradle 8.14.3, compile SDK 36, and minimum SDK 30.

The `third_party/maven` directory contains the legacy Android Auto SDK and small AndroidX compatibility builds required to keep the working `android.support.v4` car stack while using Media3. Release signing keys are intentionally not included in the repository.

```bash
./gradlew :app:assembleRelease :app:testReleaseUnitTest :manager:assembleDebug
```

The companion manager can be installed from `manager/build/outputs/apk/debug/manager-debug.apk` for testing. Sign a manager release with your own release key before distributing it.

## Credits

Created by **Adham Elzamel**.
