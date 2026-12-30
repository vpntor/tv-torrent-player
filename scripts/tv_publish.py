import json
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

from tv_release import APK, ASSETS, MAX_APK, MAX_META, METADATA, ReleaseError, require, run, sha256, validate_pair


def latest_url(repo, name):
    require(name in ASSETS, "Unexpected release asset")
    return f"https://github.com/{repo}/releases/latest/download/{name}"


class ReleaseRedirects(HTTPRedirectHandler):
    def __init__(self, repo, tag, name):
        self.tagged = f"https://github.com/{repo}/releases/download/{tag}/{name}"

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        url = urlsplit(newurl)
        require(url.scheme == "https" and url.port in (None, 443) and url.username is None
                and url.password is None and not url.fragment, "Unsafe release redirect")
        require(newurl == self.tagged or url.hostname in {
            "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com",
        }, "Unexpected host, tag or asset")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def fetch_public(build, name, destination):

    opener = build_opener(ProxyHandler({}), ReleaseRedirects(build.repository, build.tag, name))
    request = Request(latest_url(build.repository, name), headers={"Cache-Control": "no-cache", "Accept-Encoding": "identity"})
    limit = MAX_META if name == METADATA else MAX_APK
    with opener.open(request, timeout=45) as response, destination.open("wb") as output:
        require(response.status == 200, "Public asset unavailable")
        total = 0
        while chunk := response.read(128 * 1024):
            total += len(chunk)
            require(total <= limit, "Oversized public asset")
            output.write(chunk)
        require(int(response.headers.get("Content-Length", total)) == total, "Truncated public asset")


def verify_public(folder, build, notes):
    def download(dest):
        for name in (METADATA, APK):
            fetch_public(build, name, dest / name)
    verify_copy(folder, build, notes, download)


def validate_history(releases, build, *, draft_id=None):
    for release in releases:
        tag = release["tag_name"]
        if tag == build.tag:
            require(draft_id is not None and release["id"] == draft_id and release["draft"]
                    and not release["prerelease"], "Release tag already used")
        if release["draft"] or release["prerelease"]:
            continue
        require(re.fullmatch("v[1-9][0-9]*", tag), "Cannot establish previous stable version from its tag")
        require(int(tag[1:]) < build.code, "Stable release already at this or a newer version")


class GitHub:
    def __init__(self, build, confirmed_repo, publisher):
        build.validate(publishing=True)
        require(confirmed_repo == build.repository and publisher, "Explicit repository and publisher required")
        self.repo = build.repository
        self.path = f"repos/{self.repo}"
        self.publisher = publisher
        self.check_identity()

    def api(self, path, data=None, method="GET", paginate=False):
        args = ["gh", "api", "--hostname", "github.com", "--method", method, path]
        if paginate:
            args += ["--paginate", "--slurp"]
        if data is not None:
            args += ["--input", "-"]
        return json.loads(run(*args, input=json.dumps(data).encode() if data is not None else None))

    def check_identity(self):
        require(self.api("user")["login"] == self.publisher, "Unexpected GitHub publisher")
        info = self.api(self.path)
        require(info["full_name"] == self.repo and info["visibility"] == "public" and not info["archived"]
                and info["permissions"]["push"], "Expected a writable public distribution repository")

    def history(self):
        pages = self.api(f"{self.path}/releases?per_page=100", paginate=True)
        return [item for page in pages for item in page]

    def stage(self, build, folder, notes):
        self.check_identity()
        release = self.api(f"{self.path}/releases", {
            "tag_name": build.tag, "name": f"TV Torrent Player {build.name} ({build.code})",
            "draft": True, "prerelease": False, "body": notes["en"] if isinstance(notes, dict) else notes,
        }, method="POST")
        require(release["draft"] and not release["prerelease"] and release["tag_name"] == build.tag
                and release["author"]["login"] == self.publisher, "GitHub did not create the expected draft")
        print("Draft ID:", release["id"], flush=True)
        run("gh", "release", "upload", build.tag, *(folder / name for name in ASSETS),
            "--repo", f"github.com/{self.repo}")
        return release["id"]

    def fetch_draft(self, build, draft_id, folder):
        release = self.api(f"{self.path}/releases/{draft_id}")
        require(release["draft"] and not release["prerelease"] and release["tag_name"] == build.tag
                and release["author"]["login"] == self.publisher, "Unexpected draft")
        assets = release["assets"]
        require(sorted(a["name"] for a in assets) == sorted(ASSETS), "Draft must contain exactly the APK and update.json")
        for asset in assets:
            max_bytes = MAX_APK if asset["name"] == APK else MAX_META
            require(asset["state"] == "uploaded" and 0 < asset["size"] <= max_bytes
                    and asset["uploader"]["login"] == self.publisher, "Incomplete or unexpected draft upload")
            output = folder / asset["name"]
            with output.open("wb") as stream:
                status = subprocess.run(["gh", "api", "--hostname", "github.com", "-H", "Accept: application/octet-stream",
                                         f"{self.path}/releases/assets/{asset['id']}"], stdout=stream, stderr=subprocess.PIPE)
            require(status.returncode == 0 and output.stat().st_size == asset["size"], "Draft asset fetch failed")

    def promote(self, build, draft_id):
        self.check_identity()
        release = self.api(f"{self.path}/releases/{draft_id}", {
            "draft": False, "prerelease": False, "make_latest": "true",
        }, method="PATCH")
        require(not release["draft"] and not release["prerelease"] and release["tag_name"] == build.tag,
                "Unexpected promotion response")

    def fetch_latest(self, build, folder):
        for name in (METADATA, APK):
            fetch_public(build, name, folder / name)


class LocalReleases:
    def __init__(self, root):
        self.root = root
        self.versions = []

    def history(self):
        return self.versions

    def stage(self, build, folder, notes):
        draft = self.root / build.tag
        draft.mkdir()
        for name in ASSETS:
            shutil.copyfile(folder / name, draft / name)
        self.versions.append(dict(tag_name=build.tag, id=build.code, draft=True, prerelease=False))
        return build.code

    def fetch_draft(self, build, draft_id, folder):
        require(draft_id == build.code, "Draft ID mismatch")
        for name in ASSETS:
            shutil.copyfile(self.root / build.tag / name, folder / name)

    def promote(self, build, draft_id):
        require(draft_id == build.code, "Draft ID mismatch")
        next(item for item in self.versions if item["id"] == draft_id)["draft"] = False
        self.latest = build.tag

    def fetch_latest(self, build, folder):
        for name in ASSETS:
            shutil.copyfile(self.root / self.latest / name, folder / name)


def verify_copy(folder, build, notes, download):
    with tempfile.TemporaryDirectory() as tmp:
        copy = Path(tmp)
        download(copy)
        for asset in ASSETS:
            require((copy / asset).is_file() and sha256(copy / asset) == sha256(folder / asset),
                    f"Downloaded {asset} differs from the signed local release")
        validate_pair(copy, build, notes)


def verify_latest(backend, folder, build, notes, attempts=1):
    for attempt in range(attempts):
        try:
            verify_copy(folder, build, notes, lambda dest: backend.fetch_latest(build, dest))
            return
        except (OSError, ReleaseError):
            if attempt + 1 == attempts:
                raise
            time.sleep(2 ** (attempt + 1))


def publish(backend, folder, build, notes, *, draft_id=None):
    validate_pair(folder, build, notes)
    validate_history(backend.history(), build, draft_id=draft_id)
    if draft_id is None:
        draft_id = backend.stage(build, folder, notes)
    verify_copy(folder, build, notes, lambda dest: backend.fetch_draft(build, draft_id, dest))
    validate_history(backend.history(), build, draft_id=draft_id)
    backend.promote(build, draft_id)
    if isinstance(backend, GitHub):
        print("Promoted", build.tag, "— verifying both Latest assets", flush=True)
    verify_latest(backend, folder, build, notes, attempts=5 if isinstance(backend, GitHub) else 1)
