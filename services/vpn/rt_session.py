from __future__ import annotations

import json
import os
import re
import sys
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import quote, urljoin, urlparse

VPN_DIR = Path(__file__).resolve().parent
SESSION_PATH = VPN_DIR / "rutracker_session"
BASE_FORUM = "https://rutracker.org/forum/"
LOGIN_URL = urljoin(BASE_FORUM, "login.php")
INDEX_URL = urljoin(BASE_FORUM, "index.php")
WRONG_PASSWORD_MARKER = "неверный пароль"


class RtSessionError(Exception):
    pass


@dataclass
class CaptchaInfo:
    sid: str
    code_field: str
    image_url: str


@dataclass
class LoginSuccess:
    logged_in_as: str
    user_id: str | None
    cookie_header: str
    extra_cookies: list[dict[str, str]]


@dataclass
class CaptchaRequired:
    captcha: CaptchaInfo
    html: str


@dataclass
class WrongCredentials:
    captcha: CaptchaInfo | None


@dataclass
class LoginFailure:
    message: str


LoginResult = LoginSuccess | CaptchaRequired | WrongCredentials | LoginFailure


def is_rutracker_forum_url(url: str) -> bool:
    return "rutracker" in url.lower()


def load_session() -> dict[str, Any] | None:
    if not SESSION_PATH.is_file():
        return None
    try:
        data = json.loads(SESSION_PATH.read_text(encoding="utf-8"))
    except (json.JSONDecodeError, OSError) as e:
        raise RtSessionError("rutracker session file is missing or corrupt") from e
    if not isinstance(data, dict) or not data.get("cookie_header") or not data.get("logged_in_as"):
        raise RtSessionError("rutracker session file is invalid")
    return data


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


def delete_session() -> None:
    if SESSION_PATH.is_file():
        SESSION_PATH.unlink()


def load_cookie_header() -> str | None:
    try:
        data = load_session()
    except RtSessionError:
        return None
    if not data:
        return None
    return data.get("cookie_header")


def _safe_load_session() -> dict[str, Any] | None:
    try:
        return load_session()
    except RtSessionError:
        return None


def _merge_cookie_parts(*segments: str) -> str:
    seen: dict[str, str] = {}
    for seg in segments:
        for part in (seg or "").split(";"):
            part = part.strip()
            if not part or "=" not in part:
                continue
            name, value = part.split("=", 1)
            name = name.strip()
            if name:
                seen[name] = value.strip()
    return "; ".join(f"{k}={v}" for k, v in seen.items())


def merged_cookie_header(cf_sess: dict[str, Any] | None, rt_sess: dict[str, Any] | None) -> str:
    parts: list[str] = []
    if cf_sess:
        from vpn.cf_session import _cookie_header

        parts.append(_cookie_header(cf_sess.get("cookies") or []))
    if rt_sess:
        parts.append(rt_sess.get("cookie_header") or "")
        for ec in rt_sess.get("extra_cookies") or []:
            if isinstance(ec, dict):
                n, v = ec.get("name"), ec.get("value")
                if n and v is not None:
                    parts.append(f"{n}={v}")
    return _merge_cookie_parts(*parts)


def request_headers_for_rutracker_url(url: str, *, include_rt_session: bool = True) -> dict[str, str] | None:
    if not is_rutracker_forum_url(url):
        return None
    from vpn.cf_session import SessionError as CfSessionError
    from vpn.cf_session import load_session as load_cf_session

    cf_sess: dict[str, Any] | None = None
    try:
        cf_sess = load_cf_session()
    except CfSessionError:
        cf_sess = None
    rt_sess = _safe_load_session() if include_rt_session else None
    cookie = merged_cookie_header(cf_sess, rt_sess)
    ua = (cf_sess or {}).get("user_agent")
    if not cookie and not ua:
        return None
    headers: dict[str, str] = {}
    if ua:
        headers["User-Agent"] = ua
    if cookie:
        headers["Cookie"] = cookie
    return headers or None


def _encode_form_cp1251(fields: dict[str, str]) -> bytes:
    pairs: list[str] = []
    for key, value in fields.items():
        k = quote(key.encode("cp1251"), safe="")
        v = quote(str(value).encode("cp1251"), safe="")
        pairs.append(f"{k}={v}")
    return "&".join(pairs).encode("ascii")


def _set_cookie_headers(response) -> list[str]:
    headers = response.headers
    if hasattr(headers, "get_list"):
        return list(headers.get_list("set-cookie"))
    out: list[str] = []
    for name, value in headers.items():
        if name.lower() == "set-cookie":
            out.append(value)
    return out


def _parse_set_cookies(raw_headers: list[str]) -> tuple[str | None, list[dict[str, str]]]:
    token: str | None = None
    extras: list[dict[str, str]] = []
    for header in raw_headers:
        low = header.lower()
        if "max-age=0" in low or "expires=thu, 01 jan 1970" in low:
            continue
        first = header.split(";", 1)[0].strip()
        if "=" not in first:
            continue
        name, value = first.split("=", 1)
        name, value = name.strip(), value.strip()
        if not value or value == "deleted":
            continue
        if name == "bb_session":
            token = f"{name}={value}"
        elif name.startswith("bb_"):
            extras.append({"name": name, "value": value})
    return token, extras


def _sync_get(url: str, headers: dict[str, str] | None) -> object:
    from curl_cffi import requests

    kw: dict[str, Any] = {"timeout": 60, "allow_redirects": True}
    if headers:
        kw["headers"] = headers
    return requests.get(url, **kw)


def _sync_post_login(url: str, body: bytes, headers: dict[str, str] | None) -> object:
    from curl_cffi import requests

    hdrs = dict(headers or {})
    hdrs.setdefault("Content-Type", "application/x-www-form-urlencoded")
    return requests.post(
        url,
        data=body,
        headers=hdrs,
        timeout=60,
        allow_redirects=False,
    )


def _request_headers_for_login() -> dict[str, str]:

    headers = request_headers_for_rutracker_url(LOGIN_URL, include_rt_session=False) or {}
    headers.setdefault(
        "User-Agent",
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
    )
    return headers


def _cf_missing_message() -> str:
    return (
        "Cloudflare session missing — run services/vpn/cf_clearance.sh refresh"
    )


def _cf_blocked_login_message() -> str:
    return (
        "Cloudflare blocked login — run services/vpn/cf_clearance.sh refresh"
    )


def login_cloudflare_preflight() -> str | None:
    headers = _request_headers_for_login()
    r = _sync_get(LOGIN_URL, headers)
    enc = "cp1251" if "1251" in (r.headers.get("content-type") or "") else "utf-8"
    html = r.content.decode(enc, "replace")
    if not _login_response_blocked(html, r.status_code):
        return None
    if _load_cf_optional() is None:
        return _cf_missing_message()
    return _cf_blocked_login_message()


def _login_response_blocked(html: str, status: int) -> bool:
    from vpn.cf_session import is_cloudflare_challenge

    if status == 403:
        return True
    return is_cloudflare_challenge(html, status)


def _parse_captcha(html: str) -> CaptchaInfo | None:
    from bs4 import BeautifulSoup

    soup = BeautifulSoup(html, "html.parser")
    sid_el = soup.select_one("input[name=cap_sid]")
    code_el = soup.select_one("input[name^=cap_code_]")
    img_el = soup.select_one('img[src*="/captcha/"]')
    if not sid_el or not code_el or not img_el:
        return None
    sid = (sid_el.get("value") or "").strip()
    code_field = (code_el.get("name") or "").strip()
    src = (img_el.get("src") or "").strip()
    if not sid or not code_field or not src:
        return None
    image_url = urljoin(LOGIN_URL, src)
    return CaptchaInfo(sid=sid, code_field=code_field, image_url=image_url)


def _parse_logged_in_user(html: str) -> tuple[str | None, str | None]:
    from bs4 import BeautifulSoup

    soup = BeautifulSoup(html, "html.parser")
    el = soup.select_one("#logged-in-username")
    if not el:
        if "logged-in-username" in html:
            m = re.search(r'id=["\']logged-in-username["\'][^>]*>([^<]+)<', html, re.I)
            if m:
                return m.group(1).strip(), None
        return None, None
    name = el.get_text(strip=True) or None
    href = el.get("href") or ""
    user_id = None
    if "u=" in href:
        m = re.search(r"[?&]u=(\d+)", href)
        if m:
            user_id = m.group(1)
    return name, user_id


def download_captcha_image(captcha: CaptchaInfo, dest: Path) -> None:
    headers = _request_headers_for_login()
    r = _sync_get(captcha.image_url, headers)
    if r.status_code >= 400:
        raise RtSessionError("captcha image download failed")
    dest.write_bytes(r.content)
    try:
        os.chmod(dest, 0o600)
    except OSError:
        pass


def attempt_login(
    username: str,
    password: str,
    captcha_sid: str | None = None,
    captcha_code_field: str | None = None,
    captcha_value: str | None = None,
) -> LoginResult:
    fields: dict[str, str] = {
        "login_username": username,
        "login_password": password,
        "login": "Вход",
    }
    if captcha_sid and captcha_code_field and captcha_value is not None:
        fields["cap_sid"] = captcha_sid
        fields[captcha_code_field] = captcha_value
    body = _encode_form_cp1251(fields)
    headers = _request_headers_for_login()
    response = _sync_post_login(LOGIN_URL, body, headers)
    ctype = response.headers.get("content-type", "")
    enc = "cp1251" if "1251" in ctype else "utf-8"
    html = response.content.decode(enc, "replace")

    if _login_response_blocked(html, response.status_code):
        if _load_cf_optional() is None:
            return LoginFailure(_cf_missing_message())
        return LoginFailure(_cf_blocked_login_message())

    raw = _set_cookie_headers(response)
    token, extras = _parse_set_cookies(raw)
    if token:
        name, user_id = _parse_logged_in_user(html)
        if not name:
            probe_headers = dict(headers)
            probe_headers["Cookie"] = _merge_cookie_parts(probe_headers.get("Cookie", ""), token)
            idx = _sync_get(INDEX_URL, probe_headers)
            enc2 = "cp1251" if "1251" in (idx.headers.get("content-type") or "") else "utf-8"
            idx_html = idx.content.decode(enc2, "replace")
            name, user_id = _parse_logged_in_user(idx_html)
        if not name:
            name = username
        return LoginSuccess(
            logged_in_as=name,
            user_id=user_id,
            cookie_header=token,
            extra_cookies=extras,
        )

    captcha = _parse_captcha(html)
    from bs4 import BeautifulSoup

    page_text = BeautifulSoup(html, "html.parser").get_text(" ", strip=True).lower()
    if WRONG_PASSWORD_MARKER in page_text:
        return WrongCredentials(captcha)
    if captcha is not None:
        return CaptchaRequired(captcha=captcha, html=html)
    if soup_has_login_form(html):
        return LoginFailure("login failed (unexpected login form)")
    return LoginFailure("login failed")


def soup_has_login_form(html: str) -> bool:
    from bs4 import BeautifulSoup

    soup = BeautifulSoup(html, "html.parser")
    return bool(
        soup.select_one("#login-form, .login-form, input[name=login_username]")
        and not soup.select_one("#logged-in-username")
    )


def _load_cf_optional() -> dict[str, Any] | None:
    from vpn.cf_session import SessionError as CfSessionError
    from vpn.cf_session import load_session as load_cf_session

    try:
        return load_cf_session()
    except CfSessionError:
        return None


def persist_login_success(result: LoginSuccess) -> None:
    data = {
        "cookie_header": result.cookie_header,
        "logged_in_as": result.logged_in_as,
        "user_id": result.user_id,
        "obtained_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "extra_cookies": result.extra_cookies,
    }
    save_session(data)


def probe_session_valid() -> bool:
    headers = request_headers_for_rutracker_url(INDEX_URL)
    if not headers:
        rt = _safe_load_session()
        if not rt:
            return False
        headers = {"Cookie": rt.get("cookie_header", "")}
    r = _sync_get(INDEX_URL, headers)
    enc = "cp1251" if "1251" in (r.headers.get("content-type") or "") else "utf-8"
    html = r.content.decode(enc, "replace")
    if "logged-in-username" in html:
        return True
    if soup_has_login_form(html) or "login.php" in str(r.url):
        return False
    return False


def login_interactive(username: str, password: str) -> LoginResult:
    result = attempt_login(username, password)
    while isinstance(result, CaptchaRequired):
        cap = result.captcha
        dest = VPN_DIR / f".rt_captcha_{os.getpid()}.jpg"
        try:
            download_captcha_image(cap, dest)
            print(str(dest.resolve()))
            sys.stdout.flush()
            code = sys.stdin.readline().strip()
        except (RtSessionError, OSError) as e:
            return LoginFailure(str(e) if "captcha" in str(e).lower() else "captcha required")
        if not code:
            return LoginFailure("captcha abandoned")
        result = attempt_login(username, password, cap.sid, cap.code_field, code)
        try:
            dest.unlink(missing_ok=True)
        except OSError:
            pass
    if isinstance(result, LoginSuccess):
        persist_login_success(result)
    return result


def _cli_status() -> int:
    if not SESSION_PATH.is_file():
        print("session: missing")
        return 1
    try:
        data = load_session()
    except RtSessionError:
        print("session: corrupt")
        return 1
    assert data is not None
    print(f"session: ok logged_in_as={data.get('logged_in_as', '?')} obtained_at={data.get('obtained_at', '?')}")
    probe = probe_session_valid()
    print(f"probe: {'yes' if probe else 'no'}")
    return 0 if probe else 1


def _cli_login(user: str | None, password: str | None) -> int:
    import getpass
    import os

    blocked = login_cloudflare_preflight()
    if blocked:
        print(blocked, file=sys.stderr)
        return 1

    if not user:
        user = (os.environ.get("RUTRACKER_USER") or "").strip() or None
    if not password:
        password = os.environ.get("RUTRACKER_PASS") or None
    try:
        if not user:
            user = input("RuTracker username: ").strip()
        if not password:
            password = getpass.getpass("RuTracker password: ")
    except EOFError:
        print("credentials required", file=sys.stderr)
        return 1
    if not user or not password:
        print("credentials required", file=sys.stderr)
        return 1
    result = login_interactive(user, password)
    if isinstance(result, LoginSuccess):
        print(f"logged in as {result.logged_in_as}")
        return 0
    if isinstance(result, WrongCredentials):
        print("wrong credentials", file=sys.stderr)
        return 1
    if isinstance(result, LoginFailure):
        print(result.message, file=sys.stderr)
        return 1
    print("login failed", file=sys.stderr)
    return 1


def _cli_logout() -> int:
    delete_session()
    print("session: removed")
    return 0


def main(argv: list[str] | None = None) -> int:
    argv = argv if argv is not None else sys.argv[1:]
    if not argv:
        print("usage: rt_session.py login|status|logout [--user U]", file=sys.stderr)
        return 2
    cmd = argv[0]
    if cmd == "status":
        return _cli_status()
    if cmd == "logout":
        return _cli_logout()
    if cmd == "login":
        user = password = None
        args = argv[1:]
        i = 0
        while i < len(args):
            if args[i] == "--user" and i + 1 < len(args):
                user = args[i + 1]
                i += 2
            else:
                i += 1
        return _cli_login(user, password)
    print("usage: rt_session.py login|status|logout", file=sys.stderr)
    return 2


if __name__ == "__main__":
    raise SystemExit(main())
