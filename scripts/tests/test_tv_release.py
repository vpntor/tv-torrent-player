import json
import io
import zipfile
from dataclasses import replace
from pathlib import Path
import shutil
import sys
import tempfile
import unittest
from unittest.mock import patch
from urllib.request import Request

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import tv_release as release
import tv_publish as channel


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.channel = channel.LocalReleases(self.root / "distribution")
        self.channel.root.mkdir()
        self.build = release.Build(165, "0.5.0", "example/releases", "a" * 64, 164)
        self.notes = "A stable release."

        stub = patch.object(release, "inspect_apk", side_effect=self.inspect)
        stub.start()
        self.addCleanup(stub.stop)

    @staticmethod
    def inspect(apk, build):
        return dict(applicationId=build.package, versionCode=build.code, versionName=build.name,
                    minSdk=30, sizeBytes=apk.stat().st_size, sha256=release.sha256(apk))

    def test_package_rejects_private_files(self):
        for name in (".env", "assets/.env.local", "assets/export.log", "res/raw/signing.p12", "../state"):
            with self.subTest(name=name), self.assertRaises(release.ReleaseError):
                self.check_file(name, b"example")

    def test_package_rejects_local_paths(self):
        for encoding in ("utf-8", "utf-16le"):
            with self.subTest(encoding=encoding), self.assertRaises(release.ReleaseError):
                self.check_file("lib/arm64-v8a/library.so", "/test/operator/build".encode(encoding))

    def test_package_accepts_public_certificate(self):
        self.check_file("res/raw/root.pem", b"-----BEGIN CERTIFICATE-----")

    @staticmethod
    def check_file(name, content):
        data = io.BytesIO()
        with zipfile.ZipFile(data, "w") as archive:
            archive.writestr(name, content)
        with zipfile.ZipFile(data) as archive:
            release.check_payload(archive, home="/test/operator")

    def pair(self, build):
        folder = self.root / build.tag
        folder.mkdir()
        (folder / release.APK).write_bytes(b"fixture" + build.tag.encode())
        data = release.metadata(folder / release.APK, build, self.notes)
        (folder / release.METADATA).write_bytes(release.render(data))
        return folder

    def test_same_route_tracks_promotions_and_skips_later_beta(self):
        second = replace(self.build, code=166, name="0.5.1", previous=165)
        fixed = channel.latest_url(self.build.repository, release.APK)
        for build in [self.build, second]:
            pair = self.pair(build)
            channel.publish(self.channel, pair, build, self.notes)
            self.assertEqual(self.channel.latest, build.tag)
            self.assertEqual(channel.latest_url(build.repository, release.APK), fixed)
        self.channel.versions.append(dict(id=167, tag_name="v167-beta", prerelease=True, draft=False))
        channel.verify_latest(self.channel, pair, second, self.notes)
        self.assertEqual(self.channel.latest, second.tag)
        self.assertEqual(fixed, "https://github.com/example/releases/releases/latest/download/tv-torrent-player.apk")

    def test_metadata_and_missing_asset_fail_closed(self):
        folder = self.pair(self.build)
        path = folder / release.METADATA
        data = json.loads(path.read_bytes())
        for key in data:
            with self.subTest(key=key):
                path.write_bytes(release.render({**data, key: "modified"}))
                with self.assertRaises(release.ReleaseError):
                    channel.publish(self.channel, folder, self.build, self.notes)
        path.unlink()
        with self.assertRaises(release.ReleaseError):
            release.validate_pair(folder, self.build, self.notes)
        self.assertFalse(self.channel.versions)

    def test_draft_is_verified_before_promotion_and_can_be_resumed(self):
        folder = self.pair(self.build)
        key = self.channel.stage(self.build, folder, self.notes)
        draft = self.channel.root / self.build.tag / release.APK
        draft.write_bytes(b"corrupt")
        with self.assertRaises(release.ReleaseError):
            channel.publish(self.channel, folder, self.build, self.notes, draft_id=key)
        self.assertTrue(self.channel.versions[0]["draft"])
        self.assertFalse(hasattr(self.channel, "latest"))
        shutil.copyfile(folder / release.APK, draft)
        channel.publish(self.channel, folder, self.build, self.notes, draft_id=key)
        self.assertEqual(self.channel.latest, "v165")

    def test_corrupt_latest_is_not_success(self):
        folder = self.pair(self.build)
        channel.publish(self.channel, folder, self.build, self.notes)
        (self.channel.root / self.build.tag / release.METADATA).unlink()
        with self.assertRaises(FileNotFoundError):
            channel.verify_latest(self.channel, folder, self.build, self.notes)

    def test_tag_race_before_promotion_is_rejected(self):
        folder = self.pair(self.build)
        real = self.channel.fetch_draft

        def race(*args):
            real(*args)
            self.channel.versions.append(dict(id=166, tag_name="v166", draft=False, prerelease=False))

        self.channel.fetch_draft = race
        with self.assertRaises(release.ReleaseError):
            channel.publish(self.channel, folder, self.build, self.notes)
        self.assertTrue(self.channel.versions[0]["draft"])

    def test_duplicate_downgrade_or_unknown_stable_tag_is_rejected(self):
        for tag in ("v165", "v166", "not-versioned"):
            with self.subTest(tag=tag), self.assertRaises(release.ReleaseError):
                channel.validate_history([dict(tag_name=tag, id=13, draft=False, prerelease=False)], self.build)

    def test_invalid_or_test_configuration_cannot_publish(self):
        for change in [dict(code=0), dict(previous=165), dict(previous=10), dict(name="0.5.0-beta"),
                       dict(pin=""), dict(repository=""), dict(repository="OWNER/REPO"), dict(qa=True),
                       dict(repository=release.QA_REPO), dict(repository="example/release?secret=1")]:
            with self.subTest(change=change), self.assertRaises(release.ReleaseError):
                replace(self.build, **change).validate(publishing=True)

    def test_plain_and_translated_notes_match_android_limits(self):
        folder = self.pair(self.build)
        apk = folder / release.APK
        translations = {"en": self.notes, "ru": "Обновление", "uk": "Оновлення"}
        data = release.metadata(apk, self.build, translations)
        self.assertEqual(data["notes"], self.notes)
        self.assertEqual(data["localizedNotes"], {"ru": "Обновление", "uk": "Оновлення"})
        for invalid in ({}, {"ru": "Нет текста на английском"}, {"en": "", "uk": "abc"},
                        {"en": "hello", "ru": "a" * 301}, {"en": "bad\tindent"}, {"en": "hello", "fr": "abc"}):
            with self.subTest(invalid=invalid), self.assertRaises(release.ReleaseError):
                release.metadata(apk, self.build, invalid)

    def test_symlink_cannot_replace_a_signed_release(self):
        folder = self.pair(self.build)
        path = folder / release.APK
        saved = self.root / "saved.apk"
        path.rename(saved)
        path.symlink_to(saved)
        with self.assertRaises(release.ReleaseError):
            channel.publish(self.channel, folder, self.build, self.notes)
        self.assertFalse(self.channel.versions)

    def test_live_staging_and_promotion_use_explicit_stable_flags(self):
        folder = self.pair(self.build)
        publisher = {"login": "tester"}
        repository = {"full_name": self.build.repository, "visibility": "public", "archived": False,
                      "permissions": {"push": True}}
        draft = dict(id=777, tag_name=self.build.tag, draft=True, prerelease=False, author=publisher)
        with patch.object(channel.GitHub, "api", side_effect=[
            publisher, repository, publisher, repository, draft, publisher, repository, dict(draft, draft=False),
        ]) as api, patch.object(channel, "run") as command, patch("builtins.print"):
            backend = channel.GitHub(self.build, self.build.repository, "tester")
            draft_id = backend.stage(self.build, folder, {"en": self.notes})
            self.assertEqual(draft_id, 777)
            created = api.call_args.args[1]
            self.assertTrue(created["draft"])
            self.assertFalse(created["prerelease"])
            self.assertEqual(created["body"], self.notes)
            command.assert_called_once_with("gh", "release", "upload", self.build.tag, folder / release.APK,
                                            folder / release.METADATA, "--repo", "github.com/example/releases")
            backend.promote(self.build, draft_id)
            api.assert_called_with("repos/example/releases/releases/777",
                                   {"draft": False, "prerelease": False, "make_latest": "true"}, method="PATCH")

    def test_wrong_publisher_or_private_repository_cannot_stage(self):
        with patch.object(channel.GitHub, "api", return_value={"login": "other"}) as api:
            with self.assertRaises(release.ReleaseError):
                channel.GitHub(self.build, "wrong/repo", "tester")
            api.assert_not_called()
            with self.assertRaises(release.ReleaseError):
                channel.GitHub(self.build, self.build.repository, "tester")
            api.assert_called_once_with("user")
        with patch.object(channel.GitHub, "api", side_effect=[
            {"login": "tester"}, {"full_name": self.build.repository, "visibility": "private"},
        ]), self.assertRaises(release.ReleaseError):
            channel.GitHub(self.build, self.build.repository, "tester")

    def test_redirects_cannot_change_tag_host_or_protocol(self):
        check = channel.ReleaseRedirects(self.build.repository, self.build.tag, release.APK)
        req = Request(channel.latest_url(self.build.repository, release.APK))
        for target in ("http://github.com/invalid", "https://github.com/example/releases/releases/download/v166/tv-torrent-player.apk",
                       "https://release-assets.githubusercontent.com.evil.invalid/a", "https://me@objects.githubusercontent.com/a",
                       "https://example.invalid/a", "https://objects.githubusercontent.com:555/a"):
            with self.subTest(target=target), self.assertRaises(release.ReleaseError):
                check.redirect_request(req, None, 302, "", {}, target)
        good = "https://release-assets.githubusercontent.com/github-production-release-asset/fixture"
        self.assertEqual(check.redirect_request(req, None, 302, "", {}, good).full_url, good)

    def test_missing_signing_inputs_are_rejected_before_gradle(self):
        with patch.object(release, "gradle") as gradle, self.assertRaises(release.ReleaseError):
            release.prepare(self.build, self.root / "absent", self.root / "out", self.notes)
        gradle.assert_not_called()

    def test_secrets_under_project_or_world_readable_are_rejected(self):
        with self.assertRaises(release.ReleaseError):
            release.private_dir(release.ROOT / "keys")
        unsafe = self.root / "password"
        unsafe.write_text("test")
        unsafe.chmod(0o644)
        with self.assertRaises(release.ReleaseError):
            release.private_file(unsafe)


if __name__ == "__main__":
    unittest.main()
