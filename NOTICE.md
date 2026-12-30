# Third-party components

- The Android parser and optional service use the [Flow network adapter](services/node/vendor/flow/NOTICE). See the [MIT license](services/node/vendor/flow/LICENSE) and [Android notice](android-tv/app/src/main/assets/flow_license_notice.txt).
- The decoder adapts AndroidX Media3 1.5.1 audio playback and JNI code under the [Apache License 2.0](android-tv/app/src/main/assets/third_party_notices/Apache-2.0.txt). Changes cover DTS selection, channel conversion and Android builds.
- The decoder links unmodified [FFmpeg 6.0 source](https://ffmpeg.org/releases/ffmpeg-6.0.tar.xz) under the [GNU LGPL 2.1 or later](android-tv/app/src/main/assets/third_party_notices/FFmpeg-LGPL-2.1.txt). The [build script](scripts/build-decoder.sh) reproduces the archives. To relink, replace the libraries under `android-tv/decoder-ffmpeg/src/main/jni/ffmpeg-prebuilt` and rebuild the application.
- [hev-socks5-tunnel and dependencies](android-tv/app/src/main/assets/third_party_notices/hev-socks5-tunnel-LICENSES.txt) and [@noble/ciphers](android-tv/app/src/main/assets/third_party_notices/noble-ciphers.txt) retain their respective license notices.
- The torrent engine uses [jlibtorrent](https://github.com/frostwire/frostwire-jlibtorrent) and [libtorrent](https://www.libtorrent.org/). Runtime and library notices are included with the corresponding dependencies.
