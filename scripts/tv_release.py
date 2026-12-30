import hashlib
import json
import os
from dataclasses import dataclass
from pathlib import Path
import re
import secrets
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "android-tv"
CONFIG = ANDROID / "distribution.properties"
SDK = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path.home() / "Android/Sdk")
TOOLS = SDK / "build-tools" / "35.0.0"
PACKAGE = "org.tvtorrentplayer.tv"
APK = "tv-torrent-player.apk"
METADATA = "update.json"
ASSETS = (APK, METADATA)
MAX_APK = 160 * 1024 * 1024
MAX_META = 16 * 1024
ALIAS = "tvtp"
QA_REPO = "tvtp-fixture/updates"
SIGNING = Path(os.getenv("TVTP_SIGNING_DIR", Path.home() / ".config/tvtp-release"))
BACKUP = Path(os.getenv("TVTP_BACKUP_DIR", Path.home() / ".local/share/tvtp-key-backup"))
RECOVERY = Path(os.getenv("TVTP_RECOVERY_DIR", Path.home() / ".local/state/tvtp-recovery"))
OUTPUT = Path(os.getenv("TVTP_OUTPUT_DIR", Path.home() / ".local/share/tvtp-releases"))


class ReleaseError(Exception):
    pass


def require(condition, message):
    if not condition:
        raise ReleaseError(message)


def run(*args, binary=False, **kwargs):

    result = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.PIPE, **kwargs)
    require(result.returncode == 0, f"{Path(args[0]).name} failed (exit {result.returncode})")
    return result.stdout if binary else result.stdout.decode()


def private_dir(path):
    require(path.is_absolute() and not path.resolve().is_relative_to(ROOT), "Choose an absolute directory outside the source tree")
    path.mkdir(mode=0o700, parents=True, exist_ok=True)
    require(not path.is_symlink() and path.stat().st_uid == os.getuid() and path.stat().st_mode & 0o077 == 0,
            f"Expected a private directory (mode 700): {path}")
    return path


def private_file(path):
    require(path.is_file() and not path.is_symlink() and path.stat().st_uid == os.getuid()
            and path.stat().st_mode & 0o077 == 0, f"Missing or unsafe signing input: {path}")
    return path


def password(path):
    with path.open("x") as file:
        file.write(secrets.token_hex(32) + "\n")


def fingerprint(store, secret):
    public = run("keytool", "-exportcert", "-alias", ALIAS, "-keystore", private_file(store),
                 "-storepass:file", private_file(secret), binary=True)
    return hashlib.sha256(public).hexdigest()


def new_key(directory, *, qa):
    private_dir(directory)
    store, secret = directory / "signing.p12", directory / "signing.pass"
    require(not store.exists() and not secret.exists(), "Refusing to replace an existing signing identity")
    password(secret)
    run("keytool", "-genkeypair", "-alias", ALIAS, "-keystore", store, "-storetype", "PKCS12",
        "-storepass:file", secret, "-keyalg", "RSA", "-keysize", "3072", "-sigalg", "SHA256withRSA",
        "-validity", "30" if qa else "15000", "-dname", "CN=TVTP QA only" if qa else "CN=TV Torrent Player")
    return fingerprint(store, secret)


def init_key():
    raw = CONFIG.read_text()
    require(re.search(r"^certificateSha256=$", raw, re.M), "Certificate already pinned. Restore the existing key.")
    private_dir(BACKUP)
    private_dir(RECOVERY)
    require(len({p.resolve() for p in (SIGNING, BACKUP, RECOVERY)}) == 3, "Keep backup and recovery password separate")
    copy, recovery = BACKUP / "signing.p12", RECOVERY / "recovery.pass"
    require(not copy.exists() and not recovery.exists(), "Refusing to overwrite a backup")
    pin = new_key(SIGNING, qa=False)
    password(recovery)
    run("keytool", "-importkeystore", "-noprompt", "-srcstoretype", "PKCS12", "-deststoretype", "PKCS12",
        "-srckeystore", SIGNING / "signing.p12", "-srcstorepass:file", SIGNING / "signing.pass",
        "-destkeystore", copy, "-deststorepass:file", recovery)
    require(fingerprint(copy, recovery) == pin, "Backup certificate mismatch")
    CONFIG.write_text(re.sub(r"^certificateSha256=$", "certificateSha256=" + pin, raw, flags=re.M))
    print("Encrypted signing key and separately encrypted backup verified. Public SHA-256:", pin)


def check_backup(pin):
    store, secret = BACKUP / "signing.p12", RECOVERY / "recovery.pass"
    require(fingerprint(store, secret) == pin, "Backup does not match the pinned certificate")


    run("keytool", "-certreq", "-alias", ALIAS, "-keystore", store, "-storepass:file", secret, binary=True)
    print("Verified backup private key and public SHA-256:", pin)


@dataclass(frozen=True)
class Build:
    code: int
    name: str
    repository: str
    pin: str
    previous: int
    qa: bool = False

    @property
    def tag(self):
        return f"v{self.code}"

    @property
    def package(self):
        return PACKAGE + (".updateqa" if self.qa else "")

    @property
    def variant(self):
        return "updateQa" if self.qa else "release"

    def validate(self, publishing=False):
        require(164 < self.code <= 2_100_000_000 and self.previous >= 164 and self.code > self.previous,
                "versionCode must exceed all distributed builds")
        require(re.fullmatch(r"[0-9]{1,8}\.[0-9]{1,8}\.[0-9]{1,8}", self.name), "Stable versionName must be numeric x.y.z")
        require(re.fullmatch("[0-9a-f]{64}", self.pin), "Missing or invalid pinned SHA-256 certificate")
        if publishing or self.repository:
            require(re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9-]{0,38}/[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}", self.repository)
                    and self.repository.lower() != "owner/repo", "Set the approved owner/repository first")
        if publishing:
            require(not self.qa and self.repository.lower() != QA_REPO, "Test builds cannot be published")

    @classmethod
    def production(cls):
        data = dict(line.split("=", 1) for line in CONFIG.read_text().splitlines() if line and not line.startswith("#"))
        return cls(int(data["versionCode"]), data["versionName"], data["repository"], data["certificateSha256"],
                   int(data["previousVersionCode"]))


def sha256(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def match(pattern, text):
    item = re.search(pattern, text, re.MULTILINE)
    require(item, "Missing APK property: " + pattern)
    return item[1]


def check_payload(archive, *, home=None):
    home = Path.home() if home is None else Path(home)
    forbidden = [f"-----BEGIN {kind}-----".encode() for kind in (
        "PRIVATE KEY", "RSA PRIVATE KEY", "EC PRIVATE KEY", "OPENSSH PRIVATE KEY", "ENCRYPTED PRIVATE KEY",
    )]
    if len(home.parts) >= 3:
        prefix = home.as_posix().rstrip("/") + "/"
        forbidden.extend([prefix.encode(), prefix.encode("utf-16le")])
    for entry in archive.infolist():
        name = entry.filename
        parts = Path(name).parts
        require(parts and not name.startswith("/") and ".." not in parts, "Invalid archive path")
        require(not any(p in {".env", ".git", "local.properties"} or p.startswith(".env.") for p in parts)
                and not name.lower().endswith((".p12", ".jks", ".keystore", ".log", ".ovpn", ".pass")),
                "Unexpected private file in package")
        if entry.is_dir():
            continue
        require(entry.file_size <= MAX_APK, "Unexpected archive entry size")
        data = archive.read(entry)
        require(not any(fragment in data or fragment in name.encode() for fragment in forbidden),
                "Private path or signing data in package")


def inspect_apk(path, build):
    require(path.is_file() and 0 < path.stat().st_size <= MAX_APK, "Missing or oversized APK")
    run(TOOLS / "zipalign", "-c", "-P", "16", "4", path)
    cert = run(TOOLS / "apksigner", "verify", "--verbose", "--print-certs", path)
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", cert, re.M)
    require(signers == [build.pin], "Unexpected signing certificate")
    require("Android Debug" not in cert and ("TVTP QA only" in cert) == build.qa, "Wrong signing identity type")
    badging = run(TOOLS / "aapt", "dump", "badging", path)
    package = match(r"^package: name='([^']+)'", badging)
    version = int(match(r" versionCode='([0-9]+)'", badging))
    name = match(r" versionName='([^']+)'", badging)
    sdk = int(match(r"^sdkVersion:'([0-9]+)'", badging))
    target = int(match(r"^targetSdkVersion:'([0-9]+)'", badging))
    require((package, version, name) == (build.package, build.code, build.name), "Wrong APK package or version")
    require(sdk == 30 and target >= 35 and "application-debuggable" not in badging, "Unsafe or incompatible APK")
    for permission in ("REQUEST_INSTALL_PACKAGES", "UPDATE_PACKAGES_WITHOUT_USER_ACTION"):
        require(f"name='android.permission.{permission}'" in badging, f"Missing {permission}")
    abis = {"x86"} if build.qa else {"arm64-v8a", "armeabi-v7a"}
    require(set(re.findall(r"'([^']+)'", match(r"^native-code:(.*)$", badging))) == abis, "Wrong native architectures")
    with zipfile.ZipFile(path) as archive:
        check_payload(archive)
        for abi in abis:
            libraries = ["libjlibtorrent.so"]
            if not build.qa:
                libraries += ["libffmpegJNI.so", "libpunch.so", "libhev-socks5-tunnel.so"]
            for library in libraries:
                require(f"lib/{abi}/{library}" in archive.namelist(), f"Missing {library} for {abi}")
    resources = run(TOOLS / "aapt2", "dump", "resources", path)
    repo = match(r'string/update_repository\s*\n\s*\(\) "([^"]*)"', resources)
    require(repo == build.repository, "Unexpected update repository embedded in the APK")
    return {"applicationId": package, "versionCode": version, "versionName": name, "minSdk": sdk,
            "sizeBytes": path.stat().st_size, "sha256": sha256(path)}


def metadata(apk, build, notes):
    if isinstance(notes, str):
        notes = {"en": notes}
    require(isinstance(notes, dict) and "en" in notes and set(notes) <= {"en", "ru", "uk"},
            "Expected release notes in English and optional Russian and Ukrainian")
    for note in notes.values():
        require(isinstance(note, str) and note.strip() and len(note.encode("utf-16-le")) <= 600 and all(
            c == "\n" or (ord(c) >= 32 and not 127 <= ord(c) <= 159) for c in note), "Use short, plain release notes")
    result = {"schemaVersion": 1, **inspect_apk(apk, build), "tag": build.tag, "notes": notes["en"], "prerelease": False}
    if len(notes) > 1:
        result["localizedNotes"] = {lang: notes[lang] for lang in ("ru", "uk") if lang in notes}
    return result


def validate_pair(folder, build, notes):
    build.validate()
    require(not folder.is_symlink() and all(not (folder / name).is_symlink() for name in ASSETS),
            "Expected local release files, not symbolic links")
    record = folder / METADATA
    require(record.is_file() and 0 < record.stat().st_size <= MAX_META, "Missing or oversized metadata")
    expected = metadata(folder / APK, build, notes)
    require(record.read_bytes() == render(expected), "Metadata does not match the signed APK and release notes")
    return expected


def render(record):
    return (json.dumps(record, ensure_ascii=False, indent=2) + "\n").encode()


def gradle(*tasks):
    print("Gradle", *tasks, flush=True)
    result = subprocess.run(["./gradlew", "--console=plain", "--max-workers=4", *tasks], cwd=ANDROID)
    require(result.returncode == 0, "Gradle build or tests failed")


def signing_inputs(build, keys):
    private_dir(keys)
    store, secret = keys / "signing.p12", keys / "signing.pass"
    require(fingerprint(store, secret) == build.pin, "Signing key differs from the pinned certificate")
    return store, secret


def prepare(build, keys, folder, notes):
    build.validate()
    store, secret = signing_inputs(build, keys)
    private_dir(folder)
    variant = build.variant
    if build.qa:
        gradle(f"-PupdateQaCode={build.code}", ":app:assembleUpdateQa")
    else:
        gradle(":app:testDebugUnitTest", ":app:testReleaseUnitTest", ":app:assembleDebug", ":app:assembleRelease")
    app = ANDROID / "app/build"
    config = (app / f"generated/source/buildConfig/{variant}/org/tvtorrentplayer/tv/BuildConfig.java").read_text()
    for field in ('DEFAULT_HOME_NODE = "";', "DEFAULT_SEARCH_VIA_HOME_NODE = false;", "DEFAULT_OFFICIAL_PROXY = true;"):
        require(field in config, "Unsafe network defaults")
    unsigned = app / f"outputs/apk/{variant}/app-{variant}-unsigned.apk"
    require(unsigned.is_file(), "Missing unsigned build output")


    with tempfile.TemporaryDirectory(prefix=".staging-", dir=folder.parent) as temp:
        staging = Path(temp)
        run(TOOLS / "apksigner", "sign", "--ks", store, "--ks-key-alias", ALIAS, "--ks-pass", f"file:{secret}",
            "--v4-signing-enabled", "false", "--out", staging / APK, unsigned)
        data = metadata(staging / APK, build, notes)
        (staging / METADATA).write_bytes(render(data))
        validate_pair(staging, build, notes)
        for name in ASSETS:
            (staging / name).replace(folder / name)
    print(f"Verified {build.package} {build.name} ({build.code}), {data['sizeBytes']} bytes, SHA-256 {data['sha256']}")
    print("Signer SHA-256:", build.pin)
    print("Local release files:", folder)
