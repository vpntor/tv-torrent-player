#!/usr/bin/env python3
from __future__ import annotations

import base64
import json
import os
import sys
import tempfile
from pathlib import Path

VPN_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(VPN_DIR.parent))


def _read_request() -> dict:
    try:
        data = json.load(sys.stdin)
    except json.JSONDecodeError:
        return {}
    return data if isinstance(data, dict) else {}


def main() -> int:
    req = _read_request()
    username = (req.get("username") or "").strip()
    password = req.get("password") or ""
    if not username or not password:
        print(json.dumps({"http_status": 400, "code": "BAD_REQUEST", "message": "username and password required", "retryable": False}))
        return 0

    from vpn.rt_session import (
        CaptchaRequired,
        LoginFailure,
        LoginSuccess,
        WrongCredentials,
        attempt_login,
        download_captcha_image,
        persist_login_success,
    )

    cap = req.get("captcha")
    if isinstance(cap, dict) and cap.get("sid") and cap.get("code"):
        code_field = cap.get("code_field") or cap.get("field") or f"cap_code_{cap['sid']}"
        result = attempt_login(username, password, str(cap["sid"]), str(code_field), str(cap["code"]))
    else:
        result = attempt_login(username, password)

    if isinstance(result, LoginSuccess):
        persist_login_success(result)
        print(json.dumps({"http_status": 200, "status": "ok", "logged_in_as": result.logged_in_as}))
        return 0

    if isinstance(result, WrongCredentials):
        print(json.dumps({"http_status": 401, "code": "RUTRACKER_LOGIN_FAILED", "message": "Wrong username or password", "retryable": False}))
        return 0

    if isinstance(result, CaptchaRequired):
        try:
            with tempfile.NamedTemporaryFile(suffix=".jpg", delete=False) as tmp:
                dest = Path(tmp.name)
            download_captcha_image(result.captcha, dest)
            raw = dest.read_bytes()
            dest.unlink(missing_ok=True)
            mime = "image/jpeg"
            print(
                json.dumps(
                    {
                        "http_status": 428,
                        "code": "CAPTCHA_REQUIRED",
                        "message": "RuTracker requires a captcha",
                        "retryable": True,
                        "captcha": {
                            "sid": result.captcha.sid,
                            "code_field": result.captcha.code_field,
                            "image_base64": base64.standard_b64encode(raw).decode("ascii"),
                            "mime": mime,
                        },
                    }
                )
            )
            return 0
        except Exception:
            print(json.dumps({"http_status": 502, "code": "RUTRACKER_UNAVAILABLE", "message": "Could not fetch captcha image", "retryable": True}))
            return 0

    if isinstance(result, LoginFailure):
        msg = result.message or "login failed"
        low = msg.lower()
        if "cloudflare" in low or "cf" in low or "challenge" in low:
            print(json.dumps({"http_status": 502, "code": "RUTRACKER_UNAVAILABLE", "message": "RuTracker temporarily unavailable", "retryable": True}))
            return 0
        print(json.dumps({"http_status": 401, "code": "RUTRACKER_LOGIN_FAILED", "message": "Login failed", "retryable": False}))
        return 0

    print(json.dumps({"http_status": 500, "code": "INTERNAL", "message": "Unexpected login outcome", "retryable": True}))
    return 0


if __name__ == "__main__":
    try:
        os.umask(0o077)
    except AttributeError:
        pass
    raise SystemExit(main())
