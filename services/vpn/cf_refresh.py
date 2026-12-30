#!/usr/bin/env python3
from __future__ import annotations

import argparse
import os
import sys
import time
from pathlib import Path
from urllib.parse import urlparse

VPN_DIR = Path(__file__).resolve().parent
DEFAULT_TOPIC = "https://rutracker.org/forum/"
NAV_TIMEOUT_MS = 120_000


def _sanitize_tmp_env() -> None:
    for key in ("TMP", "TMPDIR", "TEMP"):
        val = os.environ.get(key)
        if val and not os.path.isdir(val):
            os.environ.pop(key, None)


def _sync_playwright():
    try:
        from patchright.sync_api import sync_playwright

        return sync_playwright, "patchright"
    except ImportError:
        from playwright.sync_api import sync_playwright

        return sync_playwright, "playwright"


def _default_headless(engine: str) -> bool:
    if os.environ.get("CF_PLAYWRIGHT_HEADLESS") == "1":
        return True
    if os.environ.get("CF_PLAYWRIGHT_HEADLESS") == "0":
        return False

    return engine != "patchright"


def _success_predicate(page) -> bool:
    try:
        title = (page.title() or "").lower()
        if "just a moment" in title:
            return False
        return page.locator(".post_body").count() > 0
    except Exception:
        return False


def refresh_playwright(url: str) -> dict:
    _sanitize_tmp_env()
    services = VPN_DIR.parent
    if str(services) not in sys.path:
        sys.path.insert(0, str(services))
    sync_playwright, engine = _sync_playwright()
    from vpn.cf_session import save_session

    headless = _default_headless(engine)
    deadline = time.monotonic() + 100.0
    with sync_playwright() as p:
        launch_kw: dict = {
            "headless": headless,
            "args": ["--disable-blink-features=AutomationControlled"],
            "channel": "chromium",
        }
        if engine == "playwright":
            launch_kw["ignore_default_args"] = ["--enable-automation"]
        browser = p.chromium.launch(**launch_kw)
        try:
            context = browser.new_context(viewport={"width": 1280, "height": 720})
            if engine == "playwright":
                context.add_init_script(
                    "Object.defineProperty(navigator, 'webdriver', { get: () => undefined });"
                )
            page = context.new_page()
            page.goto(url, wait_until="domcontentloaded", timeout=90_000)
            while time.monotonic() < deadline:
                if _success_predicate(page):
                    break
                page.wait_for_timeout(2000)
            else:
                print("challenge timeout", file=sys.stderr)
                raise SystemExit(1)
            ua = page.evaluate("() => navigator.userAgent")
            cookies = context.cookies()
            host = urlparse(url).hostname or "rutracker.org"
            scoped = [
                c
                for c in cookies
                if host in (c.get("domain") or "").lstrip(".")
                or (c.get("domain") or "").lstrip(".").endswith("rutracker.org")
            ]
            if not any(c.get("name") == "cf_clearance" for c in scoped):
                print("cf_clearance not obtained", file=sys.stderr)
                raise SystemExit(1)
            payload = {
                "user_agent": ua,
                "cookies": [
                    {
                        "name": c["name"],
                        "value": c["value"],
                        "domain": c.get("domain", ""),
                        "path": c.get("path", "/"),
                    }
                    for c in scoped
                ],
                "obtained_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
                "source_url": url,
            }
            save_session(payload)
            print("saved session")
            return payload
        finally:
            browser.close()


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Refresh RuTracker cf_clearance session")
    parser.add_argument(
        "url",
        nargs="?",
        default=DEFAULT_TOPIC,
        help="Topic URL used to pass Cloudflare (default: test topic)",
    )
    args = parser.parse_args(argv)
    refresh_playwright(args.url)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
