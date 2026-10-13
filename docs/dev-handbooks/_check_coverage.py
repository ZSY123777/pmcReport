# -*- coding: utf-8 -*-
from pathlib import Path
import re

vc = Path(__file__).resolve().parents[2] / "budget" / "vue.config.js"
keys = sorted(set(re.findall(r"entry:\s*'src/pages/([^/]+)/", vc.read_text(encoding="utf-8"))))
hb = Path(__file__).resolve().parent
files = sorted(p.stem for p in hb.glob("*.md") if p.stem not in ("README", "_TEMPLATE"))
missing = [k for k in keys if k not in files]
extra = [f for f in files if f not in keys]
print("vue pages", len(keys))
print("handbooks", len(files))
print("missing", missing)
print("extra", extra)
