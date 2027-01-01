# TV Torrent Player

BitTorrent playback on Android TV. The player supports remote navigation, search, downloads, bookmarks, audio and subtitle selection, and playback resume. To [search from a phone](INSTALL.md#search-from-a-phone), select **Phone · QR** on the TV keyboard and scan the code. A separate computer is optional.

## Downloads

| Platform | File | Purpose |
| --- | --- | --- |
| Android TV 11 or later, ARM 32-bit and ARM 64-bit | [tv-torrent-player.apk](https://github.com/vpntor/tv-torrent-player/releases/latest/download/tv-torrent-player.apk) | TV player with both native architectures |
| Ubuntu-compatible Linux x86-64 | [Release files](https://github.com/vpntor/tv-torrent-player/releases) | Optional download service and desktop controls |

[Installation and updates](INSTALL.md) · [Releases](https://github.com/vpntor/tv-torrent-player/releases)

The television selects `armeabi-v7a` or `arm64-v8a` at installation. The player checks [update metadata](https://github.com/vpntor/tv-torrent-player/releases/latest/download/update.json) and verifies the downloaded package before requesting installation.

BitTorrent connections disclose the device's network address to peers. Use content that can be downloaded and shared legally.

## Build

The Android build uses JDK 21, Android SDK 35, Build Tools 35.0.0, NDK 27.2.12479018 and CMake 3.22.1. Set `ANDROID_HOME` to the SDK directory.

```sh
cd android-tv
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease
```

The release output is unsigned. Android requires a matching signature for upgrades. The debug build uses a development certificate and does not check for public updates.

The optional Linux service uses JDK 21 and the x86-64 native torrent engine. Build the desktop package on an x86-64 Linux host with `dpkg-deb`, Python 3 and Pillow installed.

```sh
(cd services/node && ./gradlew test installDist)
(cd desktop && ./gradlew test packageDeb)
```

The package contains the desktop application, server and Java runtime. Start the service in the application. Network access is off by default. Enabling it exposes download controls without authentication. Use only on a trusted network. Tracker sign-in and optional model-based parsing require additional configuration.

## Components

- `android-tv/app` contains the TV client, playback engine and updater.
- `android-tv/decoder-ffmpeg` provides software DTS decoding. Run `scripts/build-decoder.sh` to rebuild the native libraries.
- `desktop` contains the desktop controls and Linux packaging.
- `services/node` provides the optional HTTP service. `services/searchparse`, `services/normalizer` and `services/vpn` contain parsing and session support.
- `scripts` contains Android release checks. Signing material is external to the source tree.

See [third-party notices](NOTICE.md).
