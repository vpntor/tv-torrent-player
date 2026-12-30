from __future__ import annotations

import json
from pathlib import Path

from searchparse.algo import parse_batch, rule_family_for_envelope_row

FIXTURES_DEFAULT = Path(__file__).resolve().parent / "tests" / "fixtures"


def _load_fixture(path: Path) -> dict:
    with path.open(encoding="utf-8") as fh:
        return json.load(fh)


def film_key_agreement(actual_env: dict, expected: dict) -> dict:
    exp_rows = expected.get("rows") or []
    act_rows = actual_env.get("rows") or []
    matches = 0
    total = len(exp_rows)
    for i, er in enumerate(exp_rows):
        if i >= len(act_rows):
            continue
        if act_rows[i].get("film_key") == er.get("film_key"):
            matches += 1
    rate = (matches / total) if total else 1.0
    return {"matches": matches, "total": total, "rate": rate}


def _secondary_counts(exp_rows: list, act_rows: list) -> dict:
    secondary: dict = {}
    for key in ("year", "imdb_like_id", "season", "episode"):
        want = 0
        hit = 0
        for i, er in enumerate(exp_rows):
            if key not in er:
                continue
            want += 1
            if i < len(act_rows) and act_rows[i].get(key) == er.get(key):
                hit += 1
        if want:
            secondary[f"{key}_matches"] = hit
            secondary[f"{key}_total"] = want
    return secondary


def regression_report(fixtures_dir: Path | None = None) -> dict:
    root = fixtures_dir or FIXTURES_DEFAULT
    failures: list[dict] = []
    total_rows = 0
    film_key_matches = 0
    secondary_acc: dict = {}
    query_checks = 0
    query_matches = 0

    for path in sorted(root.glob("*.json")):
        fx = _load_fixture(path)
        inp = fx.get("input") or {}
        query = inp.get("query", "")
        results = inp.get("results") or []
        env = parse_batch(query, results)
        expected = fx.get("expected") or {}
        exp_rows = expected.get("rows") or []
        act_rows = env.get("rows") or []

        for i, er in enumerate(exp_rows):
            total_rows += 1
            ar = act_rows[i] if i < len(act_rows) else {}
            if ar.get("film_key") == er.get("film_key"):
                film_key_matches += 1
            else:
                failures.append(
                    {
                        "id": fx.get("id", path.stem),
                        "url": ar.get("url") or (results[i].get("url") if i < len(results) else ""),
                        "expected": er.get("film_key"),
                        "actual": ar.get("film_key"),
                    }
                )
            for key in ("year", "imdb_like_id", "season", "episode"):
                if key not in er:
                    continue
                secondary_acc.setdefault(f"{key}_total", 0)
                secondary_acc.setdefault(f"{key}_matches", 0)
                secondary_acc[f"{key}_total"] += 1
                if ar.get(key) == er.get(key):
                    secondary_acc[f"{key}_matches"] += 1

        exp_query = expected.get("query")
        if exp_query:
            aq = env.get("query") or {}
            query_checks += 1
            ok = all(aq.get(k) == exp_query.get(k) for k in exp_query)
            if ok:
                query_matches += 1
            else:
                failures.append(
                    {
                        "id": fx.get("id", path.stem),
                        "url": "(query)",
                        "expected": exp_query,
                        "actual": {k: aq.get(k) for k in exp_query},
                    }
                )

    rate = (film_key_matches / total_rows) if total_rows else 1.0
    out = {
        "total_rows": total_rows,
        "film_key_matches": film_key_matches,
        "rate": rate,
        "failures": failures,
    }
    if secondary_acc:
        out["secondary"] = secondary_acc
    if query_checks:
        out["query_checks"] = query_checks
        out["query_matches"] = query_matches
    return out


def meets_bootstrap_target(report: dict, threshold: float = 0.90) -> bool:
    return float(report.get("rate") or 0) >= threshold


def rule_family_rates(fixtures_dir: Path | None = None) -> dict:
    root = fixtures_dir or FIXTURES_DEFAULT
    buckets: dict[str, dict] = {}
    for path in sorted(root.glob("*.json")):
        fx = _load_fixture(path)
        inp = fx.get("input") or {}
        env = parse_batch(inp.get("query", ""), inp.get("results") or [])
        exp_rows = (fx.get("expected") or {}).get("rows") or []
        act_rows = env.get("rows") or []
        for i, er in enumerate(exp_rows):
            ar = act_rows[i] if i < len(act_rows) else {}
            fam = rule_family_for_envelope_row(ar) if ar else "unknown"
            if fam not in buckets:
                buckets[fam] = {"matches": 0, "total": 0}
            buckets[fam]["total"] += 1
            if ar.get("film_key") == er.get("film_key"):
                buckets[fam]["matches"] += 1
    out = {}
    for fam, b in buckets.items():
        rate = b["matches"] / b["total"] if b["total"] else 0.0
        out[fam] = {"film_key_rate": round(rate, 4), "fixture_rows": b["total"]}
    return out
