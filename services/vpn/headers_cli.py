#!/usr/bin/env python3
from __future__ import annotations

import json
import sys
from pathlib import Path

VPN_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(VPN_DIR.parent))


def _cmd_merge_headers() -> int:
    from vpn.rt_session import INDEX_URL, request_headers_for_rutracker_url

    headers = request_headers_for_rutracker_url(INDEX_URL)
    if not headers:
        print(json.dumps({"user_agent": None, "cookie": None}))
        return 0
    print(
        json.dumps(
            {
                "user_agent": headers.get("User-Agent"),
                "cookie": headers.get("Cookie"),
            }
        )
    )
    return 0


def _cmd_probe_logged_in() -> int:
    from vpn.rt_session import probe_session_valid

    print("true" if probe_session_valid() else "false")
    return 0


def _cmd_probe_rutracker() -> int:
    from vpn.cf_session import is_cloudflare_challenge
    from vpn.rt_session import INDEX_URL, _sync_get, request_headers_for_rutracker_url, soup_has_login_form

    headers = request_headers_for_rutracker_url(INDEX_URL)
    if not headers:
        print(
            json.dumps(
                {
                    "logged_in": False,
                    "cf_challenge": False,
                    "login_form": False,
                    "headers_available": False,
                }
            )
        )
        return 0
    r = _sync_get(INDEX_URL, headers)
    enc = "cp1251" if "1251" in (r.headers.get("content-type") or "") else "utf-8"
    html = r.content.decode(enc, "replace")
    logged = "logged-in-username" in html
    cf = is_cloudflare_challenge(html, r.status_code)
    login_form = soup_has_login_form(html)
    print(
        json.dumps(
            {
                "logged_in": logged,
                "cf_challenge": bool(cf and not logged),
                "login_form": bool(login_form and not logged),
                "headers_available": True,
            }
        )
    )
    return 0


def main(argv: list[str] | None = None) -> int:
    argv = argv if argv is not None else sys.argv[1:]
    if not argv:
        print("usage: headers_cli.py merge-headers|probe-logged-in|probe-rutracker", file=sys.stderr)
        return 2
    cmd = argv[0]
    if cmd == "merge-headers":
        return _cmd_merge_headers()
    if cmd == "probe-logged-in":
        return _cmd_probe_logged_in()
    if cmd == "probe-rutracker":
        return _cmd_probe_rutracker()
    print("usage: headers_cli.py merge-headers|probe-logged-in|probe-rutracker", file=sys.stderr)
    return 2


if __name__ == "__main__":
    raise SystemExit(main())
