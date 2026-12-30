import json, sys, time, urllib.request, urllib.error
from pathlib import Path
port = sys.argv[1] if len(sys.argv) > 1 else "8766"
base = f"http://127.0.0.1:{port}"
def call(path, body=None):
    req = urllib.request.Request(base + path, data=None if body is None else json.dumps(body).encode(),
                                 headers={"Content-Type": "application/json"}, method="GET" if body is None else "POST")
    t = time.monotonic()
    try:
        with urllib.request.urlopen(req, timeout=300) as r:
            return r.status, dict(r.headers), json.loads(r.read()), int((time.monotonic()-t)*1000)
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), json.loads(e.read()), int((time.monotonic()-t)*1000)
html = (Path(__file__).parent / "synthetic_topic.html").read_text(encoding="utf-8")
s, h, b, ms = call("/health"); assert s == 200 and b.get("mock"), "Use NORMALIZER_MOCK=1"
s, h, b, ms = call("/normalize", {"urls": [f"https://rutracker.org/forum/viewtopic.php?t={i}" for i in range(51)]}); assert s == 400
s, h, b, ms = call("/normalize", {"urls": ["ftp://x"]}); assert s == 400
s, h, b, ms = call("/normalize", {"urls": []}); assert s == 400
syn = "https://rutracker.org/forum/viewtopic.php?t=1234567"
txt = "https://rutracker.org/forum/viewtopic.php?t=7654321"
body = {"urls": [syn, txt], "pages": {syn: {"html": html}, txt: {"title_raw": "Другой фильм / Other Film [2019, BDRip 720p] AVC", "text": "Год: 2019\nВидео: AVC 1280x720\nРазмер: 2.1 GB"}}}
for rnd in (1, 2):
    s, h, b, ms = call("/normalize", body); print(f"supplied pages round {rnd} ->", s, ms, "ms", "X-Cache:", h.get("X-Cache"))
    for it in b["items"]:
        r = it["record"]
        print("  ", it["url"], it["cache"], it["error"], it.get("meta"), (r and {k: r[k] for k in ("clean_title","year","video_codec","quality_tags","duration_minutes","page_content_hash")}))
