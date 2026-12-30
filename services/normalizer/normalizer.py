#!/usr/bin/env python3
from __future__ import annotations

import asyncio
import hashlib
import sys
import html as htmlmod
import json
import logging
import os
import re
import tempfile
import time
from pathlib import Path
from urllib.parse import urljoin, urlparse

from aiohttp import web
from jsonschema import Draft202012Validator, FormatChecker

HERE = Path(__file__).resolve().parent
SERVICES = HERE.parent
PROJECT = HERE.parent.parent
if str(SERVICES) not in sys.path:
    sys.path.insert(0, str(SERVICES))
DOCS = PROJECT / "docs"


def load_dotenv(path: Path) -> None:
    if not path.exists():
        return
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        k, v = k.strip(), v.strip().strip('"').strip("'")
        os.environ.setdefault(k, v)


load_dotenv(HERE / ".env")

HOST = "127.0.0.1"
PORT = int(os.environ.get("NORMALIZER_PORT", "8766"))
MODEL = os.environ.get("NORMALIZER_MODEL", "composer-2.5")
CONCURRENCY = max(1, min(10, int(os.environ.get("NORMALIZER_CONCURRENCY", "10"))))
DAILY_LIMIT = int(os.environ.get("NORMALIZER_DAILY_LIMIT", "500"))
RUN_TIMEOUT = float(os.environ.get("NORMALIZER_RUN_TIMEOUT", "90"))
FETCH_TIMEOUT = float(os.environ.get("NORMALIZER_FETCH_TIMEOUT", "20"))

REQUEST_TIMEOUT = float(os.environ.get("NORMALIZER_REQUEST_TIMEOUT", "110"))
MOCK = os.environ.get("NORMALIZER_MOCK", "0") == "1"
MAX_URLS = 50
DATA = Path(os.environ.get("NORMALIZER_DATA", str(HERE / "data")))
CACHE_DIR = DATA / ("cache-mock" if MOCK else "cache")
USAGE_FILE = DATA / "usage.json"
WORKSPACE = DATA / "workspace"

log = logging.getLogger("normalizer")
logging.getLogger("httpx").setLevel(logging.WARNING)
logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")


def config_path(name: str, filename: str) -> Path:
    value = Path(os.environ.get(name) or DOCS / filename)
    return value if value.is_absolute() else PROJECT / value


PROMPT_FILE = config_path("NORMALIZER_PROMPT_FILE", "normalization.json")
templates = json.loads(PROMPT_FILE.read_text(encoding="utf-8"))
PROMPT_VERSION = templates["version"]
SYSTEM_PROMPT = templates["system"]
USER_TEMPLATE = templates["input"]
SCHEMA_TEXT = (DOCS / "normalization-schema.json").read_text(encoding="utf-8").strip()
SCHEMA = json.loads(SCHEMA_TEXT)
VALIDATOR = Draft202012Validator(SCHEMA, format_checker=FormatChecker())
FULL_SYSTEM = SYSTEM_PROMPT + "\n\nJSON Schema:\n" + SCHEMA_TEXT

SEARCH_PARSE_VERSION = os.environ.get("SEARCH_PARSE_VERSION", "v1")
SEARCH_PARSE_SCHEMA_FILE = config_path("SEARCH_PARSE_SCHEMA_FILE", "search-parse-schema.json")
SEARCH_PARSE_PROMPT_FILE = config_path("SEARCH_PARSE_PROMPT_FILE", "search-parse.json")
SP_DAILY_LIMIT = int(os.environ.get("SEARCH_PARSE_DAILY_LIMIT", "500"))
SP_RUN_TIMEOUT = float(os.environ.get("SEARCH_PARSE_RUN_TIMEOUT", "25"))
SP_REQUEST_TIMEOUT = float(os.environ.get("SEARCH_PARSE_REQUEST_TIMEOUT", "30"))
SP_MAX_RESULTS = int(os.environ.get("SEARCH_PARSE_MAX_RESULTS", "50"))
SP_CACHE_DIR = Path(os.environ.get("SEARCH_PARSE_CACHE_DIR", str(DATA / "search-parse-cache")))
SP_USAGE_FILE = Path(os.environ.get("SEARCH_PARSE_USAGE_FILE", str(DATA / "search-parse-usage.json")))

from searchparse.algo import build_response, parse_batch  # noqa: E402
from searchparse.skip_llm import should_skip_llm  # noqa: E402

SP_SCHEMA = json.loads(SEARCH_PARSE_SCHEMA_FILE.read_text(encoding="utf-8"))
SP_VALIDATOR = Draft202012Validator(SP_SCHEMA, format_checker=FormatChecker())
search_templates = json.loads(SEARCH_PARSE_PROMPT_FILE.read_text(encoding="utf-8"))
SP_SYSTEM_PROMPT = search_templates["system"]
SP_USER_TEMPLATE = search_templates["input"]
SP_FULL_SYSTEM = SP_SYSTEM_PROMPT + "\n\nJSON Schema:\n" + json.dumps(SP_SCHEMA, ensure_ascii=False, indent=2)


class ItemError(Exception):
    def __init__(self, code: str, message: str, retryable: bool):
        super().__init__(message)
        self.code, self.message, self.retryable = code, message, retryable

    def as_dict(self):
        return {"code": self.code, "message": self.message, "retryable": self.retryable}


def err_response(status: int, code: str, message: str, retryable: bool):
    return web.json_response({"error": {"code": code, "message": message, "retryable": retryable}},
                             status=status, headers={"X-API-Version": "1"})


def cache_path(url: str) -> Path:
    return CACHE_DIR / (hashlib.sha256(f"{url}|{PROMPT_VERSION}".encode()).hexdigest() + ".json")


def cache_get(url: str):
    p = cache_path(url)
    if p.exists():
        try:
            d = json.loads(p.read_text(encoding="utf-8"))
            if d.get("record", {}).get("prompt_version") == PROMPT_VERSION:
                return d
        except Exception:
            return None
    return None


def cache_put(url: str, record: dict) -> None:
    CACHE_DIR.mkdir(parents=True, exist_ok=True)
    p = cache_path(url)
    tmp = p.with_suffix(".tmp")
    tmp.write_text(json.dumps({"url": url, "stored_at": int(time.time()), "record": record},
                              ensure_ascii=False, indent=1), encoding="utf-8")
    tmp.replace(p)


_usage_lock = asyncio.Lock()


def _today() -> str:
    return time.strftime("%Y-%m-%d")


def usage_read() -> dict:
    try:
        return json.loads(USAGE_FILE.read_text(encoding="utf-8"))
    except Exception:
        return {}


async def usage_take() -> bool:
    async with _usage_lock:
        u = usage_read()
        day = u.setdefault(_today(), {"calls": 0, "tokens": 0, "runs": 0})
        if day["calls"] >= DAILY_LIMIT:
            return False
        day["calls"] += 1
        DATA.mkdir(parents=True, exist_ok=True)
        USAGE_FILE.write_text(json.dumps(u, indent=1), encoding="utf-8")
        return True


async def usage_add_tokens(tokens: int, runs: int) -> None:
    async with _usage_lock:
        u = usage_read()
        day = u.setdefault(_today(), {"calls": 0, "tokens": 0, "runs": 0})
        day["tokens"] += tokens
        day["runs"] += runs
        USAGE_FILE.write_text(json.dumps(u, indent=1), encoding="utf-8")


_sp_usage_lock = asyncio.Lock()


def sp_usage_read() -> dict:
    try:
        return json.loads(SP_USAGE_FILE.read_text(encoding="utf-8"))
    except Exception:
        return {}


async def sp_usage_take() -> bool:
    async with _sp_usage_lock:
        u = sp_usage_read()
        day = u.setdefault(_today(), {"calls": 0, "tokens": 0, "runs": 0})
        if day["calls"] >= SP_DAILY_LIMIT:
            return False
        day["calls"] += 1
        DATA.mkdir(parents=True, exist_ok=True)
        SP_USAGE_FILE.write_text(json.dumps(u, indent=1), encoding="utf-8")
        return True


async def sp_usage_add_tokens(tokens: int, runs: int) -> None:
    async with _sp_usage_lock:
        u = sp_usage_read()
        day = u.setdefault(_today(), {"calls": 0, "tokens": 0, "runs": 0})
        day["tokens"] += tokens
        day["runs"] += runs
        SP_USAGE_FILE.write_text(json.dumps(u, indent=1), encoding="utf-8")


def sp_cache_key(query: str, results: list[dict]) -> str:
    titles = sorted((r.get("title_raw") or "").strip() for r in results)
    payload = json.dumps({"query": query.strip(), "titles": titles}, ensure_ascii=False, sort_keys=True)
    return hashlib.sha256(f"batch|{SEARCH_PARSE_VERSION}|{payload}".encode()).hexdigest()


def sp_cache_path(key: str) -> Path:
    return SP_CACHE_DIR / f"{key}.json"


def sp_cache_get(key: str):
    p = sp_cache_path(key)
    if not p.exists():
        return None
    try:
        d = json.loads(p.read_text(encoding="utf-8"))
        if d.get("search_parse_version") == SEARCH_PARSE_VERSION:
            return d
    except Exception:
        return None
    return None


def sp_cache_put(key: str, envelope: dict) -> None:
    SP_CACHE_DIR.mkdir(parents=True, exist_ok=True)
    p = sp_cache_path(key)
    tmp = p.with_suffix(".tmp")
    tmp.write_text(json.dumps(envelope, ensure_ascii=False, indent=1), encoding="utf-8")
    tmp.replace(p)


def sp_validate_envelope(env: dict) -> None:
    errs = sorted(SP_VALIDATOR.iter_errors(env), key=lambda e: list(e.path))
    if errs:
        msg = "; ".join(f"{'/'.join(map(str, e.path)) or '(root)'}: {e.message}" for e in errs[:5])
        raise ValueError(msg)


def sp_mark_sources_cache(env: dict) -> dict:
    env = json.loads(json.dumps(env))
    env["query"]["source"] = "cache"
    for row in env["rows"]:
        row["source"] = "cache"
    return env


def _sp_merge_fields(base: dict, overlay: dict) -> dict:
    out = dict(base)
    llm_touched = False
    for key, val in overlay.items():
        if key == "source":
            continue
        if val is None:
            continue
        if isinstance(val, list):
            if val:
                out[key] = val
                llm_touched = True
        elif isinstance(val, (int, float, str)) and val != "":
            out[key] = val
            llm_touched = True
    if llm_touched:
        out["source"] = "llm"
    return out


def sp_merge_algo_llm(algo_env: dict, llm_env: dict, query: str, results: list[dict]) -> dict:
    merged_query = _sp_merge_fields(algo_env["query"], llm_env.get("query") or {})
    llm_by_url = {r["url"]: r for r in llm_env.get("rows") or [] if isinstance(r, dict) and r.get("url")}
    merged_rows = []
    for row in algo_env["rows"]:
        mrow = dict(row)
        if row["url"] in llm_by_url:
            mrow = _sp_merge_fields(row, llm_by_url[row["url"]])
            for k in ("url", "title_raw", "size_bytes", "seeders", "leechers"):
                if k in row:
                    mrow[k] = row[k]
        merged_rows.append(mrow)
    row_parses = [
        {k: r[k] for k in (
            "film_key", "titles", "year", "imdb_like_id", "season", "episode",
            "quality_tags", "language_hints", "confidence", "source",
        )}
        for r in merged_rows
    ]
    out = build_response(query, results, merged_query, row_parses)
    out["errors"] = list(llm_env.get("errors") or [])
    sp_validate_envelope(out)
    return out


async def sp_llm_once(user_msg: str):
    from cursor_sdk import AgentOptions, AsyncAgent, LocalAgentOptions

    api_key = os.environ.get("CURSOR_API_KEY", "")
    client = await get_client()
    message = SP_FULL_SYSTEM + "\n\n---\n\n" + user_msg
    t0 = time.monotonic()
    res = await asyncio.wait_for(
        AsyncAgent.prompt(
            message,
            AgentOptions(model=MODEL, api_key=api_key, tools=[], local=LocalAgentOptions(cwd=str(WORKSPACE))),
            client=client,
        ),
        timeout=SP_RUN_TIMEOUT,
    )
    dt = int((time.monotonic() - t0) * 1000)
    tokens = getattr(getattr(res, "usage", None), "total_tokens", 0) or 0
    if getattr(res, "status", "finished") != "finished":
        raise ItemError("LLM_ERROR", f"Cursor run status: {res.status}", True)
    return res.result or "", dt, tokens


async def parse_search_llm(query: str, results: list[dict], meta: dict) -> dict:
    from cursor_sdk import AuthenticationError, CursorAgentError, PermissionDeniedError, RateLimitError

    if MOCK:
        meta["mode"] = "mock"
        raise ItemError("LLM_ERROR", "NORMALIZER_MOCK: parse-search uses algo only", False)
    if not os.environ.get("CURSOR_API_KEY"):
        raise ItemError("LLM_ERROR", "CURSOR_API_KEY is not configured on the home node (services/normalizer/.env)", False)
    if not await sp_usage_take():
        raise ItemError("LLM_ERROR", f"Daily parse-search quota exceeded ({SP_DAILY_LIMIT}/day)", False)
    slim = [{"url": r["url"], "title_raw": r["title_raw"]} for r in results]
    results_json = json.dumps(slim, ensure_ascii=False, indent=1)
    user_msg = SP_USER_TEMPLATE.format(query=query, results_json=results_json)
    last_err = None
    meta["runs"] = []
    for attempt in range(2):
        msg = user_msg if attempt == 0 else (
            user_msg + f"\n\nYour previous output was invalid: {last_err}\nReturn ONLY the corrected JSON object."
        )
        try:
            async with _sem:
                out, dt, tokens = await sp_llm_once(msg)
        except asyncio.TimeoutError:
            raise ItemError("UPSTREAM_TIMEOUT", f"Parse-search Cursor run exceeded {int(SP_RUN_TIMEOUT)} s", True)
        except (AuthenticationError, PermissionDeniedError) as e:
            raise ItemError("LLM_ERROR", f"Cursor auth failed: {type(e).__name__}", False)
        except RateLimitError:
            raise ItemError("LLM_ERROR", "Cursor rate/usage limit", True)
        except CursorAgentError as e:
            raise ItemError(
                "LLM_ERROR",
                f"Cursor SDK error: {type(e).__name__} {getattr(e, 'code', '') or ''}".strip(),
                bool(getattr(e, "is_retryable", True)),
            )
        meta["runs"].append({"latency_ms": dt, "tokens": tokens})
        await sp_usage_add_tokens(tokens, 1)
        try:
            obj = extract_json(out)
            obj.setdefault("search_parse_version", SEARCH_PARSE_VERSION)
            obj.setdefault("errors", [])
            if len(obj.get("rows") or []) != len(results):
                raise ValueError(f"rows length {len(obj.get('rows') or [])} != {len(results)}")
            sp_validate_envelope(obj)
            return obj
        except ValueError as e:
            last_err = str(e)[:600]
            log.info("parse-search invalid output (attempt %d): %s", attempt + 1, last_err)
    raise ItemError("LLM_INVALID_OUTPUT", "Parse-search schema validation failed after repair", True)


def page_hash(first_post_text: str) -> str:
    norm = re.sub(r"\s+", " ", first_post_text).strip()
    return "sha256:" + hashlib.sha256(norm.encode("utf-8")).hexdigest()


def html_to_text(fragment: str, base: str) -> str:
    from bs4 import BeautifulSoup
    soup = BeautifulSoup(fragment, "html.parser")
    for t in soup.select("script, style, .sp-head, .signature"):
        t.decompose()

    for v in soup.select("var.postImg, var.postImgAligned"):
        src = v.get("title")
        v.replace_with(f" {urljoin(base, src)} " if src else " ")
    for img in soup.find_all("img"):
        src = img.get("src")
        img.replace_with(f" {urljoin(base, src)} " if src else " ")
    for br in soup.find_all("br"):
        br.replace_with("\n")
    for blk in soup.find_all(["div", "p", "li", "tr", "hr", "h1", "h2", "h3"]):
        blk.insert_after("\n")
    text = soup.get_text("")
    text = re.sub(r"[ \t\r\f\v]+", " ", text)
    text = "\n".join(ln.strip() for ln in text.splitlines())
    text = re.sub(r"\n\s*\n+", "\n", text)
    return text.strip()


def parse_release_html(raw_html: str, url: str):
    from bs4 import BeautifulSoup
    from vpn.cf_session import is_cloudflare_challenge

    if is_cloudflare_challenge(raw_html, None):
        raise ItemError(
            "RUTRACKER_UNAVAILABLE",
            "RuTracker returned a Cloudflare challenge (VPN up and cf_clearance session required; run services/vpn/cf_clearance.sh refresh)",
            True,
        )
    soup = BeautifulSoup(raw_html, "html.parser")
    if soup.select_one("form#login-form-full, #login-form-full") or "login.php" in (soup.find("form") or {}).get("action", "") and not soup.select_one(".post_body"):
        raise ItemError("RUTRACKER_AUTH_REQUIRED", "RuTracker session required to read this topic", True)
    body = soup.select_one(".post_body")
    if body is None:
        if "тема не найдена" in raw_html.lower() or "topic not found" in raw_html.lower():
            raise ItemError("RELEASE_NOT_FOUND", "Release page not found", False)
        raise ItemError("RUTRACKER_UNAVAILABLE", "Unexpected page layout: first post not found", True)
    t = soup.select_one("#topic-title") or soup.select_one("h1") or soup.title
    title = re.sub(r"\s+", " ", t.get_text(" ")).strip() if t else ""
    title = re.sub(r"\s*::\s*RuTracker\.org\s*$", "", title)
    return title, html_to_text(str(body), url)


async def _curl_get(url: str, headers: dict | None, impersonate: str | None):
    from curl_cffi.requests import AsyncSession

    kw = {"timeout": FETCH_TIMEOUT, "allow_redirects": True}
    if headers:
        kw["headers"] = headers
    if impersonate:
        session = AsyncSession(impersonate=impersonate)
    else:
        session = AsyncSession()
    async with session as s:
        return await s.get(url, **kw)


def _decode_response(r, url: str) -> tuple[object, str]:
    if "login.php" in str(r.url):
        raise ItemError("RUTRACKER_AUTH_REQUIRED", "RuTracker redirected to login", True)
    ctype = r.headers.get("content-type", "")
    enc = "cp1251" if "1251" in ctype or "rutracker" in urlparse(url).netloc else (r.encoding or "utf-8")
    text = r.content.decode(enc, "replace")
    if r.status_code == 404:
        raise ItemError("RELEASE_NOT_FOUND", "Release page not found (404)", False)
    return r, text


async def fetch_page(url: str):
    from vpn.cf_session import (
        SessionError,
        is_cloudflare_challenge_for_url,
        is_rutracker_topic_url,
        load_session,
        refresh_session_subprocess,
    )
    from vpn.rt_session import request_headers_for_rutracker_url

    use_cf = is_rutracker_topic_url(url)
    headers: dict | None = None
    impersonate: str | None = "chrome"
    refresh_attempted = False

    if use_cf:
        try:
            sess = load_session()
        except SessionError:
            sess = None
        if sess is None:
            refresh_attempted = True
            await asyncio.to_thread(refresh_session_subprocess)
            try:
                sess = load_session()
            except SessionError:
                sess = None
        if sess is None:
            raise ItemError(
                "RUTRACKER_UNAVAILABLE",
                "RuTracker Cloudflare session missing (VPN up and run services/vpn/cf_clearance.sh refresh)",
                True,
            )
        headers = request_headers_for_rutracker_url(url) or {}

        impersonate = None if headers.get("User-Agent") else "chrome"

    try:
        r = await _curl_get(url, headers, impersonate)
    except ItemError:
        raise
    except Exception as e:
        if "timed out" in str(e).lower() or "timeout" in type(e).__name__.lower():
            raise ItemError("UPSTREAM_TIMEOUT", "RuTracker did not answer in time", True)
        raise ItemError("RUTRACKER_UNAVAILABLE", f"RuTracker unreachable: {type(e).__name__}", True)

    r, text = _decode_response(r, url)
    if use_cf and is_cloudflare_challenge_for_url(text, r.status_code, url) and not refresh_attempted:
        refresh_attempted = True
        refreshed = await asyncio.to_thread(refresh_session_subprocess)
        if refreshed:
            try:
                headers = request_headers_for_rutracker_url(url) or {}
                impersonate = None if headers.get("User-Agent") else "chrome"
                r = await _curl_get(url, headers, impersonate)
                r, text = _decode_response(r, url)
            except ItemError:
                raise
            except SessionError:
                pass
            except Exception as e:
                if "timed out" in str(e).lower() or "timeout" in type(e).__name__.lower():
                    raise ItemError("UPSTREAM_TIMEOUT", "RuTracker did not answer in time", True)
                raise ItemError("RUTRACKER_UNAVAILABLE", f"RuTracker unreachable: {type(e).__name__}", True)
    if r.status_code >= 400 and not is_cloudflare_challenge_for_url(text, r.status_code, url):
        raise ItemError("RUTRACKER_UNAVAILABLE", f"RuTracker HTTP {r.status_code}", True)
    if use_cf and is_cloudflare_challenge_for_url(text, r.status_code, url):
        raise ItemError(
            "RUTRACKER_UNAVAILABLE",
            "RuTracker Cloudflare challenge (refresh cf_clearance session and ensure VPN is up)",
            True,
        )
    return parse_release_html(text, url)


def page_from_request(url: str, p: dict):
    if not isinstance(p, dict):
        raise ItemError("BAD_REQUEST", "pages[url] must be an object", False)
    if p.get("html"):
        title, text = parse_release_html(p["html"], url)
        return p.get("title_raw") or title, text
    if p.get("text"):
        return (p.get("title_raw") or "").strip(), str(p["text"]).strip()
    raise ItemError("BAD_REQUEST", "pages[url] needs 'html' or 'text'", False)


_client = None
_client_lock = asyncio.Lock()
_sem = asyncio.Semaphore(CONCURRENCY)


async def get_client():
    global _client
    async with _client_lock:
        if _client is None:
            from cursor_sdk import AsyncClient
            WORKSPACE.mkdir(parents=True, exist_ok=True)
            _client = await AsyncClient.launch_bridge(workspace=str(WORKSPACE))
        return _client


def extract_json(text: str) -> dict:
    s = (text or "").strip()
    s = re.sub(r"^```(?:json)?\s*|\s*```$", "", s)
    if not s.startswith("{"):
        a, b = s.find("{"), s.rfind("}")
        if a < 0 or b <= a:
            raise ValueError("no JSON object in output")
        s = s[a:b + 1]
    obj = json.loads(s)
    if not isinstance(obj, dict):
        raise ValueError("output is not a JSON object")
    return obj


LANG_WORDS = [
    (r"русск|\brus\b|russian", "ru"), (r"англ|\beng\b|english", "en"), (r"украин|\bukr\b|ukrainian", "uk"),
    (r"немец|\bger\b|\bdeu\b|german", "de"), (r"француз|\bfre\b|\bfra\b|french", "fr"), (r"испан|\bspa\b|spanish", "es"),
    (r"итальян|\bita\b|italian", "it"), (r"япон|\bjpn\b|japanese", "ja"), (r"корей|\bkor\b|korean", "ko"),
    (r"китай|\bchi\b|\bzho\b|chinese", "zh"), (r"польск|\bpol\b|polish", "pl"), (r"казах|\bkaz\b|kazakh", "kk"),
    (r"белорус|\bbel\b|belarusian", "be"), (r"турец|\btur\b|turkish", "tr"),
]
EXPLICIT_LANG_RE = re.compile(r"^\s*(?:язык озвучки|язык фильма|язык|audio language|language)\s*:\s*(.+)$", re.I | re.M)


def lang_code(fragment: str):
    hits = []
    for rx, code in LANG_WORDS:
        m = re.search(rx, fragment, re.I)
        if m:
            hits.append((m.start(), code))
    return min(hits)[1] if hits else None


def derive_language(rec: dict, text: str):
    m = EXPLICIT_LANG_RE.search(text or "")
    if m:
        code = lang_code(m.group(1))
        if code:
            return code
    counts = {}
    for g in rec.get("audio_tracks") or []:
        for t in g.get("tracks") or []:
            lg = t.get("language")
            if lg and lg != "und":
                counts[lg] = counts.get(lg, 0) + 1
    if not counts:
        return None
    top = max(counts.values())
    leaders = [k for k, v in counts.items() if v == top]
    return leaders[0] if len(leaders) == 1 else "en"


def derive_fields(rec: dict, text: str) -> None:
    subs = []
    for st in rec.get("subtitle_tracks") or []:
        lg = st.get("language") if isinstance(st, dict) else None
        if lg and lg != "und" and lg not in subs:
            subs.append(lg)
    rec["subtitles"] = subs
    rec["language"] = derive_language(rec, text)


AUDIO_TYPES = [(r"дубл|дубляж|\bdub\b", "dub"), (r"многоголос|\bmvo\b", "multi_voice"), (r"двухголос|\bdvo\b", "two_voice"),
               (r"авторск|\bavo\b", "author"), (r"одноголос|\bvo\b", "single_voice"), (r"оригинал|original", "original")]


def mock_record(url, title, text, ph) -> dict:
    m = re.search(r"\b(19\d\d|20\d\d)\b", title)
    clean = re.split(r"\s*[\[(]", title)[0].split(" / ")[-1].strip() or "Unknown"
    codec = "h265" if re.search(r"hevc|h\.?265|x265", title + text, re.I) else ("h264" if re.search(r"avc|h\.?264|x264", title + text, re.I) else None)
    return {"url": url, "prompt_version": PROMPT_VERSION, "page_content_hash": ph, "clean_title": clean,
            "year": int(m.group(1)) if m else None, "content_type": "movie", "genres": [], "countries": [],
            "directors": [], "cast": [], "description": "", "poster_url": None, "duration_minutes": None,
            "age_rating": None, "quality_tags": re.findall(r"\b(WEB-DL|BluRay|BDRip|HDRip|WEBRip|1080p|2160p|720p)\b", title),
            "video_codec": codec, "audio_info": None, "file_size_gb": None, "upload_date": None,
            "release_group": None, "language": None, "subtitles": [], "audio_tracks": [], "subtitle_tracks": [],
            "raw_extra": {"mock": True}}


async def llm_once(user_msg: str):
    from cursor_sdk import AgentOptions, AsyncAgent, LocalAgentOptions
    api_key = os.environ.get("CURSOR_API_KEY", "")
    client = await get_client()
    message = FULL_SYSTEM + "\n\n---\n\n" + user_msg
    t0 = time.monotonic()
    res = await asyncio.wait_for(
        AsyncAgent.prompt(message, AgentOptions(model=MODEL, api_key=api_key, tools=[],
                                                local=LocalAgentOptions(cwd=str(WORKSPACE))), client=client),
        timeout=RUN_TIMEOUT)
    dt = int((time.monotonic() - t0) * 1000)
    tokens = getattr(getattr(res, "usage", None), "total_tokens", 0) or 0
    if getattr(res, "status", "finished") != "finished":
        raise ItemError("LLM_ERROR", f"Cursor run status: {res.status}", True)
    return res.result or "", dt, tokens


async def normalize_llm(url, title, text, ph, meta: dict) -> dict:
    if MOCK:
        meta["mode"] = "mock"
        rec = mock_record(url, title, text, ph)
        groups: dict = {}
        for n, (num, line) in enumerate(re.findall(r"^\s*Аудио\s*(\d*)\s*:\s*(.+)$", text, re.M | re.I), 1):
            lg = lang_code(line) or "und"
            typ = next((t for rx, t in AUDIO_TYPES if re.search(rx, line, re.I)), "unknown")
            groups.setdefault(lg, []).append({"index": int(num) if num else n, "language": lg, "type": typ, "studio": None,
                                              "description": line.strip()[:200], "default": None})
        rec["audio_tracks"] = [{"language": k, "tracks": v} for k, v in groups.items()]
        for line in re.findall(r"^\s*Субтитры[^:]*:\s*(.+)$", text, re.M | re.I):
            parts = [x for x in re.split(r"[,;](?![^()]*\))", line)]
            for part in parts:
                lg = lang_code(part)
                if lg:
                    typ = "forced" if re.search(r"forced|форсир", part, re.I) else ("sdh" if re.search(r"sdh|слабослыш", part, re.I) else "full")
                    rec["subtitle_tracks"].append({"language": lg, "format": None, "type": typ, "delivery": "embedded", "title": None})
        derive_fields(rec, text)
        errs = list(VALIDATOR.iter_errors(rec))
        if errs:
            raise ItemError("LLM_INVALID_OUTPUT", errs[0].message, True)
        return rec
    if not os.environ.get("CURSOR_API_KEY"):
        raise ItemError("LLM_ERROR", "CURSOR_API_KEY is not configured on the home node (services/normalizer/.env)", False)
    if not await usage_take():
        raise ItemError("LLM_ERROR", f"Daily normalization quota exceeded ({DAILY_LIMIT}/day)", False)
    from cursor_sdk import AuthenticationError, CursorAgentError, PermissionDeniedError, RateLimitError
    user_msg = USER_TEMPLATE.format(url=url, page_hash=ph, title_raw=title, first_post_text=text)
    last_err = None
    meta["runs"] = []
    for attempt in range(2):
        msg = user_msg if attempt == 0 else (user_msg + f"\n\nYour previous output was invalid: {last_err}\nReturn ONLY the corrected JSON object.")
        try:
            async with _sem:
                out, dt, tokens = await llm_once(msg)
        except asyncio.TimeoutError:
            raise ItemError("UPSTREAM_TIMEOUT", f"Cursor run exceeded {int(RUN_TIMEOUT)} s", True)
        except (AuthenticationError, PermissionDeniedError) as e:
            raise ItemError("LLM_ERROR", f"Cursor auth failed: {type(e).__name__}", False)
        except RateLimitError:
            raise ItemError("LLM_ERROR", "Cursor rate/usage limit", True)
        except CursorAgentError as e:
            raise ItemError("LLM_ERROR", f"Cursor SDK error: {type(e).__name__} {getattr(e, 'code', '') or ''}".strip(), bool(getattr(e, "is_retryable", True)))
        meta["runs"].append({"latency_ms": dt, "tokens": tokens})
        await usage_add_tokens(tokens, 1)
        try:
            rec = extract_json(out)
            rec["url"], rec["prompt_version"], rec["page_content_hash"] = url, PROMPT_VERSION, ph
            try:
                derive_fields(rec, text)
            except Exception:
                pass
            errs = sorted(VALIDATOR.iter_errors(rec), key=lambda e: list(e.path))
            if errs:
                raise ValueError("; ".join(f"{'/'.join(map(str, e.path)) or '(root)'}: {e.message}" for e in errs[:5]))
            return rec
        except ValueError as e:
            last_err = str(e)[:600]
            log.info("Invalid response, attempt %d", attempt + 1)
    raise ItemError("LLM_INVALID_OUTPUT", "Schema validation failed after repair", True)


async def process(url: str, force: bool, supplied) -> dict:
    t0 = time.monotonic()
    item = {"url": url, "cache": "miss", "record": None, "error": None}
    meta: dict = {}
    try:
        cached = cache_get(url)
        if cached and not force:
            item.update(cache="hit", record=cached["record"])
            return item
        if supplied is not None:
            title, text = page_from_request(url, supplied)
            meta["source"] = "request"
        else:
            title, text = await fetch_page(url)
            meta["source"] = "fetched"
        if not text:
            raise ItemError("RELEASE_NOT_FOUND", "Empty first post", False)
        ph = page_hash(text)
        if cached and force:
            if cached["record"].get("page_content_hash") == ph:
                item.update(cache="hit", record=cached["record"])
                return item
            item["cache"] = "stale"
        rec = await normalize_llm(url, title, text, ph, meta)
        cache_put(url, rec)
        item["record"] = rec
    except ItemError as e:
        item["error"] = e.as_dict()
    except Exception as e:
        log.error("Normalization failed")
        item["error"] = {"code": "INTERNAL", "message": type(e).__name__, "retryable": True}
    finally:
        meta["latency_ms"] = int((time.monotonic() - t0) * 1000)
        item["meta"] = meta
    return item


async def h_health(_req):
    return web.json_response({
        "status": "ok", "service": "normalizer", "prompt_version": PROMPT_VERSION, "prompt_file": str(PROMPT_FILE.relative_to(PROJECT)) if PROMPT_FILE.is_relative_to(PROJECT) else str(PROMPT_FILE), "model": MODEL,
        "mock": MOCK, "api_key_configured": bool(os.environ.get("CURSOR_API_KEY")),
        "concurrency": CONCURRENCY, "daily_limit": DAILY_LIMIT,
        "usage_today": usage_read().get(_today(), {"calls": 0, "tokens": 0, "runs": 0}),
        "cache_records": len(list(CACHE_DIR.glob("*.json"))) if CACHE_DIR.exists() else 0,
        "search_parse_version": SEARCH_PARSE_VERSION,
        "search_parse_daily_limit": SP_DAILY_LIMIT,
        "search_parse_usage_today": sp_usage_read().get(_today(), {"calls": 0, "tokens": 0, "runs": 0}),
        "search_parse_cache_records": len(list(SP_CACHE_DIR.glob("*.json"))) if SP_CACHE_DIR.exists() else 0,
    }, headers={"X-API-Version": "1"})


async def h_normalize(req):
    try:
        body = await req.json()
    except Exception:
        return err_response(400, "BAD_REQUEST", "Body must be JSON", False)
    if not isinstance(body, dict):
        return err_response(400, "BAD_REQUEST", "Body must be a JSON object", False)
    urls = body.get("urls")
    if not isinstance(urls, list) or not urls:
        return err_response(400, "BAD_REQUEST", "'urls' must be a non-empty array", False)
    if len(urls) > MAX_URLS:
        return err_response(400, "BAD_REQUEST", f"At most {MAX_URLS} urls per batch (got {len(urls)})", False)
    for u in urls:
        if not isinstance(u, str) or urlparse(u).scheme not in ("http", "https") or not urlparse(u).netloc:
            return err_response(400, "BAD_REQUEST", f"Invalid url: {str(u)[:200]}", False)
    force = bool(body.get("force_refresh", False))
    pages = body.get("pages") or {}
    if not isinstance(pages, dict):
        return err_response(400, "BAD_REQUEST", "'pages' must be an object keyed by url", False)
    seen, uniq = set(), []
    for u in urls:
        if u not in seen:
            seen.add(u); uniq.append(u)
    try:
        results = await asyncio.wait_for(
            asyncio.gather(*(process(u, force, pages.get(u)) for u in uniq)), timeout=REQUEST_TIMEOUT)
    except asyncio.TimeoutError:
        return err_response(504, "UPSTREAM_TIMEOUT", f"/normalize batch exceeded {int(REQUEST_TIMEOUT)} s", True)
    by_url = {r["url"]: r for r in results}
    items = [by_url[u] for u in urls]
    xcache = "HIT" if all(i["cache"] == "hit" for i in items) else "MISS"
    return web.json_response({"prompt_version": PROMPT_VERSION, "items": items},
                             headers={"X-API-Version": "1", "X-Cache": xcache},
                             dumps=lambda o: json.dumps(o, ensure_ascii=False))


def _normalize_result_item(raw: dict, idx: int) -> dict | tuple[int, str]:
    if not isinstance(raw, dict):
        return 400, f"results[{idx}] must be an object"
    url = raw.get("url")
    title_raw = raw.get("title_raw")
    if not isinstance(url, str) or not url.strip():
        return 400, f"results[{idx}].url is required"
    if not isinstance(title_raw, str):
        return 400, f"results[{idx}].title_raw is required"
    pu = urlparse(url.strip())
    if pu.scheme not in ("http", "https") or not pu.netloc:
        return 400, f"results[{idx}].url is invalid"
    out = {"url": url.strip(), "title_raw": title_raw}
    for k in ("size_bytes", "seeders", "leechers"):
        if k in raw and raw[k] is not None:
            try:
                out[k] = int(raw[k])
            except (TypeError, ValueError):
                return 400, f"results[{idx}].{k} must be an integer"
    return out


async def h_parse_search(req):
    try:
        body = await req.json()
    except Exception:
        return err_response(400, "BAD_REQUEST", "Body must be JSON", False)
    if not isinstance(body, dict):
        return err_response(400, "BAD_REQUEST", "Body must be a JSON object", False)
    query = body.get("query")
    if not isinstance(query, str) or not query.strip():
        return err_response(400, "BAD_REQUEST", "'query' must be a non-empty string", False)
    query = query.strip()
    results_in = body.get("results")
    if results_in is None:
        results_in = []
    if not isinstance(results_in, list):
        return err_response(400, "BAD_REQUEST", "'results' must be an array", False)
    if len(results_in) > SP_MAX_RESULTS:
        return err_response(400, "BAD_REQUEST", f"At most {SP_MAX_RESULTS} results per batch", False)
    results: list[dict] = []
    for i, item in enumerate(results_in):
        norm = _normalize_result_item(item, i)
        if isinstance(norm, tuple):
            return err_response(400, "BAD_REQUEST", norm[1], False)
        results.append(norm)
    force = bool(body.get("force_refresh", False))

    async def _run():
        cache_key = sp_cache_key(query, results)
        xcache = "MISS"
        if not force:
            cached = sp_cache_get(cache_key)
            if cached is not None:
                xcache = "HIT"
                env = sp_mark_sources_cache(cached)
                sp_validate_envelope(env)
                return env, xcache

        algo_env = parse_batch(query, results)
        sp_validate_envelope(algo_env)
        skip, _ = should_skip_llm(algo_env, query=query, results=results)
        if skip:
            env = algo_env
            try:
                sp_cache_put(cache_key, env)
            except Exception:
                log.exception("parse-search cache write failed")
            return env, xcache

        errors: list[dict] = []
        meta: dict = {}
        try:
            llm_env = await parse_search_llm(query, results, meta)
            env = sp_merge_algo_llm(algo_env, llm_env, query, results)
        except ItemError as e:
            errors.append(e.as_dict())
            env = dict(algo_env)
            env["errors"] = errors
            sp_validate_envelope(env)
        except Exception:
            log.exception("parse-search internal error")
            errors.append({"code": "INTERNAL", "message": "Unexpected parse-search error", "retryable": True})
            env = dict(algo_env)
            env["errors"] = errors
            sp_validate_envelope(env)

        try:
            sp_cache_put(cache_key, env)
        except Exception:
            log.exception("parse-search cache write failed")

        return env, xcache

    try:
        env, xcache = await asyncio.wait_for(_run(), timeout=SP_REQUEST_TIMEOUT)
    except asyncio.TimeoutError:
        algo_env = parse_batch(query, results)
        algo_env["errors"] = [
            {"code": "UPSTREAM_TIMEOUT", "message": f"/parse-search exceeded {int(SP_REQUEST_TIMEOUT)} s", "retryable": True}
        ]
        sp_validate_envelope(algo_env)
        return web.json_response(
            algo_env,
            headers={"X-API-Version": "1", "X-Cache": "MISS"},
            dumps=lambda o: json.dumps(o, ensure_ascii=False),
        )
    return web.json_response(
        env,
        headers={"X-API-Version": "1", "X-Cache": xcache},
        dumps=lambda o: json.dumps(o, ensure_ascii=False),
    )


async def on_cleanup(_app):
    global _client
    if _client is not None:
        try:
            await _client.aclose()
        except Exception:
            pass


def main():
    app = web.Application(client_max_size=60 * 1024 * 1024)
    app.router.add_get("/health", h_health)
    app.router.add_post("/normalize", h_normalize)
    app.router.add_post("/parse-search", h_parse_search)
    app.router.add_post("/parse_search", h_parse_search)
    app.on_cleanup.append(on_cleanup)
    log.info("normalizer %s on %s:%d model=%s mock=%s key=%s limit=%d conc=%d", PROMPT_VERSION, HOST, PORT,
             MODEL, MOCK, "set" if os.environ.get("CURSOR_API_KEY") else "missing", DAILY_LIMIT, CONCURRENCY)
    web.run_app(app, host=HOST, port=PORT, print=None, access_log=None)


if __name__ == "__main__":
    main()
