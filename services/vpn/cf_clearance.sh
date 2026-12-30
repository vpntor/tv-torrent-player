#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
VENV="$SCRIPT_DIR/../normalizer/.venv"
TOPIC="${2:-https://rutracker.org/forum/}"
SESSION_FILE="$SCRIPT_DIR/cf_clearance"

run_refresh() {
  [ -x "$VENV/bin/python" ] || { echo "normalizer venv missing"; exit 1; }
  export PYTHONPATH="$SCRIPT_DIR/..:${PYTHONPATH:-}"
  local -a run=( "$VENV/bin/python" "$SCRIPT_DIR/cf_refresh.py" "$TOPIC" )
  if [ "${CF_REFRESH_XVFB:-}" = "1" ] && command -v xvfb-run >/dev/null 2>&1; then
    exec xvfb-run -a "${run[@]}"
  fi
  exec "${run[@]}"
}

case "${1:-}" in
  refresh) run_refresh ;;
  status)
    if [ ! -f "$SESSION_FILE" ]; then
      echo "session: missing"
      exit 1
    fi
    "$VENV/bin/python" - "$SESSION_FILE" <<'PY'
import json, sys
from pathlib import Path
p = Path(sys.argv[1])
try:
    d = json.loads(p.read_text(encoding="utf-8"))
    print(f"session: ok obtained_at={d.get('obtained_at', '?')}")
except Exception:
    print("session: corrupt")
    sys.exit(1)
PY
    ;;
  *)
    echo "usage: $0 refresh [topic_url] | status" >&2
    exit 2
    ;;
esac
