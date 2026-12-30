#!/usr/bin/env python3
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

from tv_publish import GitHub, LocalReleases, latest_url, publish, verify_public
from tv_release import (
    APK, ASSETS, OUTPUT, ROOT, SIGNING, Build, ReleaseError, check_backup, init_key, prepare, private_dir, require,
    signing_inputs, validate_pair,
)


def main():
    os.umask(0o077)
    parser = argparse.ArgumentParser(description="Build and verify Android TV releases.")
    command = parser.add_mutually_exclusive_group()
    command.add_argument("--init-key", action="store_true", help="Create the first identity, independent backup and public pin")
    command.add_argument("--check-backup", action="store_true", help="Check the backup certificate and private key offline")
    command.add_argument("--dry-run", action="store_true", help="Exercise local release and verification (default)")
    command.add_argument("--publish", action="store_true", help="Publish the exact local pair reviewed after --dry-run")
    command.add_argument("--resume-draft", type=int, help="Re-verify an existing draft before promotion")
    command.add_argument("--verify-live", action="store_true", help="Recheck both public URLs anonymously, no changes")
    parser.add_argument("--confirm-repository", help="Exact, approved owner/repository for a live operation")
    parser.add_argument("--publisher", help="Approved GitHub login, verified against gh before writing")
    parser.add_argument("--notes", default=ROOT / "docs/release-notes.json", type=Path)
    args = parser.parse_args()
    if args.init_key:
        init_key()
        return
    build = Build.production()
    if args.check_backup:
        check_backup(build.pin)
        return
    live = args.publish or args.resume_draft is not None or args.verify_live
    build.validate(publishing=live)
    if live:
        require(args.confirm_repository == build.repository, "Confirm the approved distribution repository")
    folder = private_dir(OUTPUT) / build.tag
    notes = json.loads(args.notes.read_text())
    if args.verify_live:
        validate_pair(folder, build, notes)

        verify_public(folder, build, notes)
    elif args.publish or args.resume_draft is not None:
        require(args.resume_draft is None or args.resume_draft > 0, "Invalid draft id")

        signing_inputs(build, SIGNING)
        validate_pair(folder, build, notes)
        backend = GitHub(build, args.confirm_repository, args.publisher)
        publish(backend, folder, build, notes, draft_id=args.resume_draft)
    else:
        subprocess.run([sys.executable, "-m", "unittest", "discover", "-s", "scripts/tests"], cwd=ROOT, check=True)
        prepare(build, SIGNING, folder, notes)
        with tempfile.TemporaryDirectory() as tmp:
            publish(LocalReleases(Path(tmp)), folder, build, notes)
        print("DRY RUN complete. No remote release or Downloader code created.")
        if not build.repository:
            print("No distribution repository configured. In-app discovery is inactive in this local ARM build.")
        return
    print("Verified both public downloads without signing in:")
    for name in ASSETS:
        print(latest_url(build.repository, name))
    print("Check the existing Downloader code on TV now. Only the first approved release needs a new mapping.")
    print("Permanent APK destination:", latest_url(build.repository, APK))


if __name__ == "__main__":
    try:
        main()
    except (ReleaseError, KeyError, ValueError, OSError, subprocess.CalledProcessError) as exc:

        print("Release stopped:", str(exc) if isinstance(exc, ReleaseError) else type(exc).__name__, file=sys.stderr)
        sys.exit(1)
