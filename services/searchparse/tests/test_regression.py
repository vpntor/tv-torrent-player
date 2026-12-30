from __future__ import annotations

import json
from pathlib import Path

import pytest

from searchparse.algo import parse_batch
from searchparse.metrics import meets_bootstrap_target, regression_report

FIXTURES = Path(__file__).resolve().parent / "fixtures"


def _fixtures():
    return sorted(FIXTURES.glob("*.json"))


@pytest.mark.parametrize("path", _fixtures(), ids=lambda p: p.stem)
def test_fixture(path: Path):
    fx = json.loads(path.read_text(encoding="utf-8"))
    inp = fx.get("input") or {}
    env = parse_batch(inp.get("query", ""), inp.get("results") or [])
    expected = fx.get("expected") or {}
    for i, er in enumerate(expected.get("rows") or []):
        ar = env["rows"][i]
        assert ar.get("film_key") == er.get("film_key"), f"{fx.get('id')}: film_key row {i}"
        for key in ("year", "imdb_like_id", "season", "episode"):
            if key in er:
                assert ar.get(key) == er.get(key), f"{fx.get('id')}: {key} row {i}"
    exp_q = expected.get("query")
    if exp_q:
        aq = env.get("query") or {}
        for key, val in exp_q.items():
            assert aq.get(key) == val, f"{fx.get('id')}: query.{key}"


def test_bootstrap_agreement_target():
    report = regression_report(FIXTURES)
    assert meets_bootstrap_target(report), report.get("failures")
