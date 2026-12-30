#!/usr/bin/env python3
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import argparse
import os
import re
import subprocess
import time
from zipfile import ZipFile

from tv_release import (
    ALIAS, APK, ASSETS, METADATA, QA_REPO, SDK, TOOLS, Build, fingerprint, new_key, prepare,
    private_dir, render, run, sha256, validate_pair,
)

BASE = Path.home() / ".cache/tvtp-qa"
KEYS = BASE / "test-keys"
NOTES = {"en": "Playback and update improvements.", "ru": "Улучшили воспроизведение и обновления.",
         "uk": "Поліпшили відтворення й оновлення."}
ROUTE = f"/{QA_REPO}/releases"
VERSIONS = (165, 166)
FAULTS = ("signer", "package", "digest", "missing", "truncated", "beta", "incompatible", "timeout")


def build_for(code):
    pin = fingerprint(KEYS / "signing.p12", KEYS / "signing.pass")
    return Build(code, f"0.5.{code}", QA_REPO, pin, code - 1, True)


def promote(code):
    tag = f"v{code}"
    validate_pair(BASE / tag, build_for(code), NOTES)
    pending = BASE / "latest.tmp"
    pending.write_text(tag)
    pending.replace(BASE / "latest")
    print("Fixture latest:", tag)


def test_failure(fault):
    checked = validate_pair(BASE / "v166", build_for(166), NOTES)
    directory = private_dir(BASE / "faults" / fault)
    if fault in ("signer", "package"):
        source = BASE / "v166" / APK
        if fault == "package":

            keys = KEYS
            manifest = directory / "AndroidManifest.xml"
            manifest.write_text("""<manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="org.tvtorrentplayer.tv.unrelated" android:versionCode="166" android:versionName="0.5.166">
                <uses-sdk android:minSdkVersion="30" android:targetSdkVersion="35"/>
                <application android:hasCode="false"/></manifest>""")
            unsigned = directory / "unsigned.apk"
            run(TOOLS / "aapt2", "link", "-o", unsigned, "-I", SDK / "platforms/android-35/android.jar",
                "--manifest", manifest)
            lib = "lib/x86/libjlibtorrent.so"
            with ZipFile(source) as original, ZipFile(unsigned, "a") as apk_zip:
                apk_zip.writestr(lib, original.read(lib))
            source = directory / "aligned.apk"
            run(TOOLS / "zipalign", "-f", "4", unsigned, source)
        else:
            keys = BASE / "untrusted-test-key"
            if not keys.exists():
                new_key(keys, qa=True)
            assert fingerprint(keys / "signing.p12", keys / "signing.pass") != build_for(166).pin
        apk = directory / APK
        run(TOOLS / "apksigner", "sign", "--ks", keys / "signing.p12", "--ks-key-alias", ALIAS,
            "--ks-pass", f"file:{keys / 'signing.pass'}", "--v4-signing-enabled", "false",
            "--out", apk, source)
        run(TOOLS / "apksigner", "verify", apk)
        checked.update(sizeBytes=apk.stat().st_size, sha256=sha256(apk))
    elif fault == "digest":
        checked["sha256"] = "0" * 64
    elif fault == "beta":
        checked.update(prerelease=True, tag="v166-beta")
    elif fault == "incompatible":
        checked["minSdk"] = 100
    (directory / METADATA).write_bytes(render(checked))
    return directory


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def do_GET(self):
        path = self.path
        if path == "/fixture-code":

            return self.redirect(f"{ROUTE}/latest/download/{APK}")
        if path == "/playback.mp4":
            return self.file(BASE / "playback.mp4", "video/mp4")
        name = path.split("/")[-1]
        if name not in ASSETS:
            return self.send_error(404)
        if path == f"{ROUTE}/latest/download/{name}":
            tag = (BASE / "latest").read_text().strip()
            return self.redirect(f"{ROUTE}/download/{tag}/{name}")
        version = re.fullmatch(rf"{ROUTE}/download/(v165|v166)/{re.escape(name)}", path)
        if not version:
            return self.send_error(404)
        file = BASE / version[1] / name
        fault = self.server.fault if version[1] == "v166" else None
        if fault:
            if name == METADATA and fault == "timeout":
                time.sleep(25)
                self.close_connection = True
                return
            if name == METADATA or fault in ("signer", "package"):
                file = self.server.alternate / name
            elif fault == "missing":
                return self.send_error(404)
        if name == APK:
            return self.file(file, "application/vnd.android.package-archive", fault == "truncated")
        return self.file(file, "application/json")

    def file(self, file, mime, truncate=False):
        if not file.is_file():
            return self.send_error(404)
        size = file.stat().st_size - int(truncate)
        self.send_response(200)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(size))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        try:
            with file.open("rb") as source:
                while size and (chunk := source.read(min(size, 128 * 1024))):
                    self.wfile.write(chunk)
                    size -= len(chunk)
                    if file.name == APK and self.server.throttle:
                        time.sleep(self.server.throttle)
        except (ConnectionResetError, BrokenPipeError):
            pass

    def redirect(self, target):
        self.send_response(302)
        self.send_header("Location", target)
        self.send_header("Content-Length", "0")
        self.end_headers()


def main():
    os.umask(0o077)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("build", "serve", "clip", "promote-a", "promote-b"))
    parser.add_argument("--throttle", type=float, default=0, help="Seconds per 128 KiB for cancellation tests")
    parser.add_argument("--fault", choices=FAULTS, help="Simulate one fault in version B only")
    args = parser.parse_args()
    private_dir(BASE)
    if args.command == "build":
        if not KEYS.exists():
            new_key(KEYS, qa=True)
        for code in VERSIONS:
            build = build_for(code)
            prepare(build, KEYS, BASE / build.tag, NOTES)
        promote(VERSIONS[0])
    elif args.command == "clip":
        subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-f", "lavfi", "-i",
                        "testsrc2=size=640x360:rate=24", "-t", "25", "-an", "-c:v", "libx264", "-preset", "veryfast",
                        "-pix_fmt", "yuv420p", BASE / "playback.mp4"], check=True)
    elif args.command == "serve":
        with ThreadingHTTPServer(("127.0.0.1", 18765), Handler) as server:
            server.throttle = args.throttle
            server.fault = args.fault
            server.alternate = test_failure(args.fault) if args.fault else None
            server.serve_forever()
    else:
        promote(VERSIONS[0 if args.command == "promote-a" else 1])


if __name__ == "__main__":
    main()
