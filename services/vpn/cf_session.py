from __future__ import annotations

import fcntl
import json
import os
import subprocess
import sys
import time
from pathlib import Path
from typing import Any

VPN_DIR = Path(__file__).resolve().parent
SESSION_PATH = VPN_DIR / "cf_clearance"
LOCK_PATH = VPN_DIR / ".cf_refresh.lock"
REFRESH_SCRIPT = VPN_DIR / "cf_clearance.sh"
DEFAULT_TOPIC = "https://rutracker.org/forum/"
CHALLENGE_MARKERS = ("<title>just a moment", "cf-chl", "challenge-platform")


class SessionError(Exception):
    pass


def is_rutracker_topic_url(url: str) -> bool:
    u = url.lower()
    return "rutracker" in u and "viewtopic.php" in u


def is_cloudflare_challenge(html: str, status_code: int | None = None) -> bool:
    sample = (html or "")[:20000].lower()
    if any(m in sample for m in CHALLENGE_MARKERS):
        return True
    if status_code == 403:
        if not sample.strip() or len(sample) < 500:
            return True
        if any(m in sample for m in CHALLENGE_MARKERS):
            return True
    return False


def is_cloudflare_challenge_for_url(html: str, status_code: int | None, url: str) -> bool:
    if is_cloudflare_challenge(html, status_code):
        return True
    if status_code == 403 and is_rutracker_topic_url(url):
        low = (html or "")[:20000].lower()
        if not low.strip() or len(low) < 500 or any(m in low for m in CHALLENGE_MARKERS):
            return True
    return False


def load_session() -> dict[str, Any] | None:
    if not SESSION_PATH.is_file():
        return None
    try:
        data = json.loads(SESSION_PATH.read_text(encoding="utf-8"))
    except (json.JSONDecodeError, OSError) as e:
        raise SessionError("cf_clearance session file is missing or corrupt") from e
    if not isinstance(data, dict) or not data.get("user_agent") or not data.get("cookies"):
        raise SessionError("cf_clearance session file is invalid")
    return data


def _cookie_header(cookies: list[dict]) -> str:
    parts = []
    for c in cookies:
        name, value = c.get("name"), c.get("value")
        if name and value is not None:
            parts.append(f"{name}={value}")
    return "; ".join(parts)


def curl_headers_from_session(session: dict[str, Any]) -> dict[str, str]:
    return {
        "User-Agent": session["user_agent"],
        "Cookie": _cookie_header(session.get("cookies") or []),
    }


def save_session(data: dict[str, Any]) -> None:
    VPN_DIR.mkdir(parents=True, exist_ok=True)
    tmp = SESSION_PATH.with_suffix(".tmp")
    body = json.dumps(data, ensure_ascii=False, indent=1)
    fd = os.open(str(tmp), os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            f.write(body)
    except Exception:
        os.close(fd)
        raise
    tmp.replace(SESSION_PATH)
    try:
        os.chmod(SESSION_PATH, 0o600)
    except OSError:
        pass


def _acquire_refresh_lock(blocking: bool = True) -> int | None:
    LOCK_PATH.parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(str(LOCK_PATH), os.O_RDWR | os.O_CREAT, 0o600)
    flags = fcntl.LOCK_EX
    if not blocking:
        flags |= fcntl.LOCK_NB
    try:
        fcntl.flock(fd, flags)
    except BlockingIOError:
        os.close(fd)
        return None
    return fd


def _release_refresh_lock(fd: int | None) -> None:
    if fd is None:
        return
    try:
        fcntl.flock(fd, fcntl.LOCK_UN)
    finally:
        os.close(fd)


def refresh_session_subprocess(url: str = DEFAULT_TOPIC, timeout: float = 180.0) -> bool:
    if not REFRESH_SCRIPT.is_file():
        return False
    fd = _acquire_refresh_lock(blocking=False)
    if fd is None:

        fd = _acquire_refresh_lock(blocking=True)
        _release_refresh_lock(fd)
        try:
            load_session()
            return True
        except SessionError:
            return False
    try:
        proc = subprocess.run(
            [str(REFRESH_SCRIPT), "refresh", url],
            capture_output=True,
            text=True,
            timeout=timeout,
            cwd=str(VPN_DIR),
        )
        if proc.returncode != 0:
            err = (proc.stderr or proc.stdout or "").strip()
            if err and "cookie" not in err.lower():
                print(err, file=sys.stderr)
            return False
        try:
            load_session()
        except SessionError:
            return False
        return True
    except (subprocess.TimeoutExpired, OSError):
        return False
    finally:
        _release_refresh_lock(fd)


def session_status_line() -> str:
    if not SESSION_PATH.is_file():
        return "session: missing"
    try:
        data = json.loads(SESSION_PATH.read_text(encoding="utf-8"))
        return f"session: ok obtained_at={data.get('obtained_at', '?')}"
    except Exception:
        return "session: corrupt"


def ensure_sys_path_for_vpn() -> None:
    services = VPN_DIR.parent
    s = str(services)
    if s not in sys.path:
        sys.path.insert(0, s)
