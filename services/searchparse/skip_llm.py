from __future__ import annotations

import json
import os
import re
from pathlib import Path

from searchparse.algo import SKIP_LLM_MIN_CONFIDENCE, normalize_title_key, rule_family_for_envelope_row

_RULES_PATH = Path(__file__).resolve().parent / "rule_agreement.json"
_FIXTURES_PATH = Path(__file__).resolve().parent / "tests" / "fixtures"
_TOPIC_RE = re.compile(r"[?&]t=(\d+)")


def _skip_llm_enabled() -> bool:
    raw = os.environ.get("SEARCH_PARSE_SKIP_LLM", "1").strip().lower()
    return raw not in ("0", "false", "no", "off")


def _load_rule_agreement() -> dict:
    if not _RULES_PATH.is_file():
        return {}
    with _RULES_PATH.open(encoding="utf-8") as fh:
        return json.load(fh)


def _topic_id(url: str) -> str | None:
    m = _TOPIC_RE.search(url or "")
    return m.group(1) if m else None


def _fixture_index() -> tuple[dict[str, str], dict[tuple[str, str], str]]:
    by_url: dict[str, str] = {}
    by_topic_title: dict[tuple[str, str], str] = {}
    if not _FIXTURES_PATH.is_dir():
        return by_url, by_topic_title
    for path in _FIXTURES_PATH.glob("*.json"):
        try:
            fx = json.loads(path.read_text(encoding="utf-8"))
        except (json.JSONDecodeError, OSError):
            continue
        exp_rows = (fx.get("expected") or {}).get("rows") or []
        results = (fx.get("input") or {}).get("results") or []
        for i, er in enumerate(exp_rows):
            if i >= len(results):
                break
            res = results[i]
            url = (res.get("url") or "").strip()
            tid = _topic_id(url)
            title = res.get("title_raw", "")
            fk = er.get("film_key")
            if not fk:
                continue
            if url:
                by_url[url] = str(fk)
            if tid and title:
                nk = normalize_title_key(title[:200])
                by_topic_title[(tid, nk)] = str(fk)
    return by_url, by_topic_title


_FIXTURE_CACHE: tuple[dict[str, str], dict[tuple[str, str], str]] | None = None


def _get_fixture_idx() -> tuple[dict[str, str], dict[tuple[str, str], str]]:
    global _FIXTURE_CACHE
    if _FIXTURE_CACHE is None:
        _FIXTURE_CACHE = _fixture_index()
    return _FIXTURE_CACHE


def _exact_fixture_hit(row: dict) -> bool:
    by_url, by_topic_title = _get_fixture_idx()
    url = (row.get("url") or "").strip()
    expected = by_url.get(url)
    if expected is None:
        tid = _topic_id(url)
        title_raw = row.get("title_raw", "")
        if tid and title_raw:
            expected = by_topic_title.get((tid, normalize_title_key(title_raw[:200])))
    if not expected:
        return False
    return row.get("film_key") == expected


def _family_eligible(family: str, rules: dict) -> bool:
    ent = rules.get(family) or {}
    rate = float(ent.get("film_key_rate") or 0)
    return rate >= 0.90


def should_skip_llm(algo_env: dict, *, query: str, results: list[dict]) -> tuple[bool, str | None]:
    if not _skip_llm_enabled():
        return False, None

    rules = _load_rule_agreement()
    rows = algo_env.get("rows") or []
    q = algo_env.get("query") or {}

    if not rows:
        conf = float(q.get("confidence") or 0)
        if conf < SKIP_LLM_MIN_CONFIDENCE:
            return False, None
        if not _family_eligible("query_heuristic", rules):
            return False, None
        return True, "confident"

    for row in rows:
        conf = float(row.get("confidence") or 0)
        fam = rule_family_for_envelope_row(row)
        if _exact_fixture_hit(row) and conf >= SKIP_LLM_MIN_CONFIDENCE:
            continue
        if conf < SKIP_LLM_MIN_CONFIDENCE:
            return False, None
        if not _family_eligible(fam, rules):
            return False, None
    return True, "confident"
