from __future__ import annotations

import hashlib
import re
from urllib.parse import parse_qs, urlparse

QUALITY_RE = re.compile(
    r"\b(WEB-DL|WEBRip|BluRay|BDRip|HDRip|DVDRip|HDTV|HDR|SDR|HEVC|x265|x264|"
    r"1080p|720p|2160p|4K|UHD|10bit|8bit)\b",
    re.I,
)
IMDB_RE = re.compile(r"\b(tt\d{7,8})\b", re.I)
YEAR_RE = re.compile(r"\b(19\d{2}|20\d{2})\b")
SXXEXX_RE = re.compile(r"\b[Ss](\d{1,2})[Ee](\d{1,3})\b")
LANG_HINTS = [
    (r"\bдубл|\bdub\b", "Dub"),
    (r"\bmvo\b|многоголос", "MVO"),
    (r"\bукр|\bukr\b", "Ukr"),
    (r"\beng\b|англ", "Eng"),
    (r"\brus\b|рус", "Rus"),
]

SEARCH_PARSE_VERSION = "v1"
ALGO_VERSION = "v3"
SKIP_LLM_MIN_CONFIDENCE = 0.85


_TITLE_NOISE_RE = re.compile(
    r"\b(?:"
    r"WEB[- ]?DL|WEBRip|BluRay|BDRip|HDRip|DVDRip|HDTV|HDR|SDR|HEVC|x265|x264|"
    r"1080p|720p|2160p|4K|UHD|10bit|8bit|BDRip|Rip|DL"
    r")\b",
    re.I,
)


def _topic_id(url: str) -> str | None:
    q = parse_qs(urlparse(url).query)
    t = q.get("t", [None])[0]
    return str(t).strip() if t else None


def normalize_title_key(fragment: str) -> str:
    s = fragment.lower().strip()
    s = s.replace("ё", "е")
    s = _TITLE_NOISE_RE.sub(" ", s)
    s = re.sub(r"[^\w\s\u0400-\u04ff]", " ", s, flags=re.UNICODE)
    s = re.sub(r"\s+", " ", s).strip()
    return s[:120] if s else "unknown"


def _title_slash_index(head: str) -> int:
    depth = 0
    for i, ch in enumerate(head):
        if ch in "([":
            depth += 1
        elif ch in ")]" and depth:
            depth -= 1
        elif ch == "/" and depth == 0 and not _fraction_slash(head, i):
            return i
    return -1


def _fraction_slash(head: str, index: int) -> bool:
    prev = index - 1
    while prev >= 0 and head[prev].isspace():
        prev -= 1
    nxt = index + 1
    while nxt < len(head) and head[nxt].isspace():
        nxt += 1
    return prev >= 0 and nxt < len(head) and head[prev].isdigit() and head[nxt].isdigit()


def split_titles(title_raw: str) -> list[str]:
    head = title_raw.strip()
    slash_at = _title_slash_index(head)
    if slash_at >= 0:
        a, b = head[:slash_at].strip(), head[slash_at + 1 :].strip()
        b = re.split(r"\s*[\[(]", b, maxsplit=1)[0].strip()
        if a and b:
            return [a, b]
    m = re.match(r"^(.+?)\s*\(([^)]+)\)\s*", head)
    if m:
        inner = m.group(2).strip()
        if inner and not YEAR_RE.fullmatch(inner.strip()):
            return [m.group(1).strip(), inner]
    m = re.match(r"^(.+?)\s*\[([^\]]+)\]\s*", head)
    if m:
        inner = m.group(2).strip()
        if inner and re.search(r"[a-zA-Z\u0400-\u04ff]{2}", inner):
            return [m.group(1).strip(), inner]
    base = re.split(r"\s*[\[(]", head, maxsplit=1)[0].strip()
    return [base] if base else ["unknown"]


def _strip_episode_markers(title: str) -> str:
    s = SXXEXX_RE.sub("", title)
    s = re.sub(r"\b[Ss](\d{1,2})\b(?!\s*[Ee]\d)", "", s)
    s = re.sub(r"\s+", " ", s).strip()
    return s or title


_SEASON_WORD_RE = re.compile(
    r"(?:сезоны|сезон|seasons|season)\s*:?\s*(\d{1,2})(?:\s*[-–—]\s*(\d{1,2}))?",
    re.I,
)
_EPISODE_WORD_RE = re.compile(
    r"(?:серии|серия|episodes|episode|ep\.?)\s*:?\s*(\d{1,3})(?:\s*[-–—]\s*(\d{1,3}))?",
    re.I,
)
_PACK_WORD_RE = re.compile(r"трилоги|квадрологи|пенталоги|гексалоги|антологи|все\s+части|все\s+фильмы", re.I)
_PART_LIST_RE = re.compile(r"\d\s*[,.]\s*\d\s*[,.]\s*\d")
_ROMAN = {
    "i": "1", "ii": "2", "iii": "3", "iv": "4", "v": "5",
    "vi": "6", "vii": "7", "viii": "8", "ix": "9", "x": "10",
}
_PART_ORDINAL = {
    "первая": "1", "первый": "1", "вторая": "2", "второй": "2",
    "третья": "3", "третий": "3", "третье": "3",
    "четвертая": "4", "четвертый": "4", "четвёртая": "4", "четвёртый": "4",
    "пятая": "5", "пятый": "5",
}


def parse_season_mark(text: str) -> tuple[int | None, int | None, int | None, int | None]:
    m = SXXEXX_RE.search(text)
    if m:
        return int(m.group(1)), None, int(m.group(2)), None
    sm_only = re.search(r"\b[Ss](\d{1,2})\b", text)
    if sm_only:
        return int(sm_only.group(1)), None, None, None
    sm = _SEASON_WORD_RE.search(text)
    em = _EPISODE_WORD_RE.search(text)
    season = int(sm.group(1)) if sm else None
    season_end = int(sm.group(2)) if sm and sm.group(2) else None
    episode = int(em.group(1)) if em else None
    episode_end = int(em.group(2)) if em and em.group(2) else None
    return season, season_end, episode, episode_end


def parse_season_episode(text: str) -> tuple[int | None, int | None]:
    season, season_end, episode, episode_end = parse_season_mark(text)
    if season_end is not None:
        season = None
    if episode_end is not None:
        episode = None
    return season, episode


def rule_family_for_envelope_row(row: dict) -> str:
    return infer_row_rule_family(
        row.get("film_key") or "",
        imdb_like_id=row.get("imdb_like_id"),
        year=row.get("year"),
        season=row.get("season"),
        episode=row.get("episode"),
    )


def infer_row_rule_family(
    film_key: str,
    *,
    imdb_like_id: str | None,
    year: int | None,
    season: int | None,
    episode: int | None,
) -> str:
    if imdb_like_id:
        return "imdb_id"
    if season is not None or episode is not None or re.search(r"\|S\d", film_key or ""):
        return "series_sxxexx"
    if (film_key or "").startswith("ungrouped:"):
        return "ungrouped"
    if year is not None:
        return "title_year"
    return "ungrouped"


def _row_confidence(
    rule_family: str,
    *,
    year: int | None,
    dual_titles: bool,
    imdb_like_id: str | None,
) -> float:
    if rule_family == "imdb_id":
        conf = 0.82 + (0.08 if year else 0.0)
        return min(round(conf, 2), 0.90)
    if rule_family == "title_year":
        conf = 0.72 + (0.1 if year else 0.0) + (0.06 if dual_titles else 0.0)
        return min(round(conf, 2), 0.88)
    if rule_family == "series_sxxexx":
        conf = 0.77 + (0.08 if year else 0.0) + (0.04 if imdb_like_id else 0.0)
        return min(round(conf, 2), 0.88)
    conf = 0.4 + (0.05 if year else 0.0)
    return min(round(conf, 2), 0.55)


def quality_tags(text: str) -> list[str]:
    seen, out = set(), []
    for m in QUALITY_RE.finditer(text):
        t = m.group(1)
        key = t.lower()
        if key not in seen:
            seen.add(key)
            out.append(t if t.isupper() or t[0].isupper() else t.upper() if len(t) <= 4 else t)
    return out


def language_hints(text: str) -> list[str]:
    out = []
    for rx, label in LANG_HINTS:
        if re.search(rx, text, re.I) and label not in out:
            out.append(label)
    return out


def compose_film_key(
    imdb_like_id: str | None,
    titles: list[str],
    year: int | None,
    season: int | None,
    episode: int | None,
    url: str,
    season_end: int | None = None,
    year_label: str | None = None,
) -> str:
    if season is not None and season_end is not None and season_end != season:
        suffix = f"|S{season:02d}-S{season_end:02d}"
    elif season is not None and episode is not None:
        suffix = f"|S{season:02d}E{episode:02d}"
    elif season is not None:
        suffix = f"|S{season:02d}"
    else:
        suffix = ""
    if imdb_like_id:
        return imdb_like_id.lower() + suffix
    primary = normalize_title_key(titles[0] if titles else "unknown")
    year_token = year_label if year_label else (str(year) if year is not None else None)
    if year_token is not None:
        return f"{primary}|{year_token}{suffix}"
    if season_end is not None and season is not None:
        return primary + suffix
    tid = _topic_id(url)
    if tid:
        return f"ungrouped:{tid}"
    return "ungrouped:" + hashlib.sha256(url.encode()).hexdigest()[:12]


def parse_query(query: str) -> dict:
    q = query.strip()
    year = None
    ym = YEAR_RE.search(q)
    if ym:
        year = int(ym.group(1))
    season, episode = parse_season_episode(q)
    qp = quality_tags(q)
    lang = language_hints(q)
    title_part = YEAR_RE.sub("", q)
    title_part = SXXEXX_RE.sub("", title_part)
    for token in qp:
        title_part = re.sub(re.escape(token), "", title_part, flags=re.I)
    title_part = re.sub(r"\s+", " ", title_part).strip() or q
    if season is not None and episode is None:
        title_part = re.sub(r"(?:сезон|season)\s*\d{1,2}", "", title_part, flags=re.I)
        title_part = re.sub(r"\s+", " ", title_part).strip() or q
    conf = 0.5
    if year:
        conf += 0.35
    if season is not None:
        conf += 0.05
    if qp:
        conf += 0.03
    conf = min(conf, 0.90)
    return {
        "title": title_part,
        "original_title": None,
        "year": year,
        "season": season,
        "episode": episode,
        "quality_prefs": qp,
        "language_prefs": lang,
        "confidence": round(conf, 2),
        "source": "algo",
    }


def _prepare_key_title(title: str) -> str:
    s = _strip_episode_markers(title)
    s = re.sub(r"(?i)(?<!\w)в\s+3\s*[dд](?!\w)", " ", s)
    s = re.sub(r"(?i)(?<!\w)3\s*[dд](?!\w)", " ", s)
    s = re.sub(r"(?<!\d\.)\b(\d+)\.0\b", r"\1", s)

    def _roman_part(match: re.Match) -> str:
        word = _ROMAN.get(match.group(1).lower())
        return f"часть {word}" if word else match.group(0)

    def _ordinal_part(match: re.Match) -> str:
        word = _PART_ORDINAL.get(match.group(1).lower())
        return f"часть {word}" if word else match.group(0)

    s = re.sub(r"(?i)(?<!\w)часть\s+([ivx]+)(?!\w)", _roman_part, s)
    s = re.sub(r"(?i)(?<!\w)часть\s+([а-яё]+)(?!\w)", _ordinal_part, s)
    s = re.sub(
        r"(?i)\b(ii|iii|iv|vi|vii|viii|ix)\b",
        lambda m: _ROMAN.get(m.group(1).lower(), m.group(0)),
        s,
    )
    return s


def _inside_brackets(text: str, index: int) -> bool:
    return text[:index].count("[") > text[:index].count("]")


def _range_endpoint(text: str, start: int, end: int) -> bool:
    before = text[max(0, start - 8) : start]
    after = text[end : end + 8]
    if re.search(r"(19|20)\d{2}\s*[-–—]\s*$", before):
        return True
    return re.search(r"^\s*[-–—]\s*(19|20)\d{2}", after) is not None


def _select_release_year(text: str) -> int | None:
    singles = [m for m in YEAR_RE.finditer(text) if not _range_endpoint(text, m.start(), m.end())]
    in_brackets = [m for m in singles if _inside_brackets(text, m.start())]
    chosen = in_brackets[0] if in_brackets else (singles[0] if singles else None)
    return int(chosen.group(1)) if chosen else None


def _title_segments(text: str) -> list[str]:
    parts: list[str] = []
    start = 0
    depth = 0
    for i, ch in enumerate(text):
        if ch in "([":
            depth += 1
        elif ch in ")]" and depth:
            depth -= 1
        elif ch == "/" and depth == 0 and not _fraction_slash(text, i):
            parts.append(text[start:i])
            start = i + 1
    parts.append(text[start:])
    kept = []
    for segment in parts:
        segment = segment.strip()
        if sum(ch.isalpha() for ch in segment) < 3:
            continue
        if _SEASON_WORD_RE.search(segment) or _EPISODE_WORD_RE.search(segment):
            continue
        kept.append(segment)
    return kept


def _pack_year_label(text: str) -> str | None:
    years = []
    for match in YEAR_RE.finditer(text):
        if _range_endpoint(text, match.start(), match.end()):
            continue
        if not _inside_brackets(text, match.start()):
            continue
        years.append(int(match.group(1)))
    distinct = list(dict.fromkeys(years))
    if len(distinct) < 2 or max(distinct) - min(distinct) <= 1:
        return None
    head = text.split("[", 1)[0]
    pack = (
        _PACK_WORD_RE.search(text) is not None
        or _PART_LIST_RE.search(head) is not None
        or len(_title_segments(text)) >= 3
    )
    if not pack:
        return None
    return "+".join(str(year) for year in distinct)


def parse_row(title_raw: str, url: str) -> dict:
    titles = split_titles(title_raw)
    primary = _prepare_key_title(titles[0] if titles else "unknown")
    titles_for_key = [primary] + [_strip_episode_markers(t) for t in titles[1:]]
    year = _select_release_year(title_raw)
    year_label = _pack_year_label(title_raw)
    season, season_end, episode, episode_end = parse_season_mark(title_raw)
    if season_end is not None:
        row_season = None
    else:
        row_season = season
    if episode_end is not None:
        episode = None
    imdb_m = IMDB_RE.search(title_raw)
    imdb_like_id = imdb_m.group(1).lower() if imdb_m else None
    qt = quality_tags(title_raw)
    lh = language_hints(title_raw)
    film_key = compose_film_key(
        imdb_like_id, titles_for_key, year, season, episode, url,
        season_end=season_end, year_label=year_label,
    )
    season = row_season
    rule_family = infer_row_rule_family(
        film_key, imdb_like_id=imdb_like_id, year=year, season=season, episode=episode
    )
    conf = _row_confidence(
        rule_family, year=year, dual_titles=len(titles) > 1, imdb_like_id=imdb_like_id
    )
    return {
        "film_key": film_key,
        "titles": titles,
        "year": year,
        "imdb_like_id": imdb_like_id,
        "season": season,
        "episode": episode,
        "quality_tags": qt,
        "language_hints": lh,
        "confidence": conf,
        "source": "algo",
        "rule_family": rule_family,
    }


def build_response(
    query: str,
    results: list[dict],
    query_parse: dict,
    row_parses: list[dict],
) -> dict:
    rows = []
    for res, rp in zip(results, row_parses):
        row = {
            "url": res["url"],
            "title_raw": res["title_raw"],
            "film_key": rp["film_key"],
            "titles": rp["titles"],
            "year": rp["year"],
            "imdb_like_id": rp["imdb_like_id"],
            "season": rp["season"],
            "episode": rp["episode"],
            "quality_tags": rp["quality_tags"],
            "language_hints": rp["language_hints"],
            "confidence": rp["confidence"],
            "source": rp["source"],
        }

        for k in ("size_bytes", "seeders", "leechers"):
            if k in res:
                row[k] = res[k]
        rows.append(row)

    films_map: dict[str, dict] = {}
    for row in rows:
        fk = row["film_key"]
        if fk not in films_map:
            films_map[fk] = {
                "film_key": fk,
                "titles": list(row["titles"]),
                "year": row["year"],
                "imdb_like_id": row["imdb_like_id"],
            }
        else:
            ent = films_map[fk]
            for t in row["titles"]:
                if t not in ent["titles"]:
                    ent["titles"].append(t)
            if ent["year"] is None and row["year"] is not None:
                ent["year"] = row["year"]
            if ent["imdb_like_id"] is None and row["imdb_like_id"]:
                ent["imdb_like_id"] = row["imdb_like_id"]

    return {
        "search_parse_version": SEARCH_PARSE_VERSION,
        "query": query_parse,
        "films": list(films_map.values()),
        "rows": rows,
        "errors": [],
    }


def parse_batch(query: str, results: list[dict]) -> dict:
    qp = parse_query(query)
    row_parses = [parse_row(r.get("title_raw", ""), r.get("url", "")) for r in results]
    return build_response(query, results, qp, row_parses)
