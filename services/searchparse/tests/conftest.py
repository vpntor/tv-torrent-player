import sys
from pathlib import Path

SERVICES = Path(__file__).resolve().parents[2]
if str(SERVICES) not in sys.path:
    sys.path.insert(0, str(SERVICES))
