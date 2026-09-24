# -*- coding: utf-8 -*-
"""探测 WMS 当前页 frames / 料号输入 / fac / 搜索按钮。"""
from __future__ import annotations

import json
import requests

BASE = "http://127.0.0.1:18080"


def post(path, body=None, timeout=60):
    r = requests.post(f"{BASE}{path}", json=body or {}, timeout=timeout)
    try:
        return r.status_code, r.json()
    except Exception:
        return r.status_code, {"raw": r.text[:800]}


# 通过 click 用 JS evaluate - 没有通用 evaluate API，用 snapshot + 直接打开业务 URL 试
code, state = post("/browser/state", {})
print("state", code, json.dumps(state, ensure_ascii=False)[:500])

# 直接打开材料库存查询页（从菜单 href 推得）
urls = [
    "http://server21/WareHouseManageMent/WHPartStoreInfo/WHPartStoreQuery.aspx?FunctionID=0127",
    "http://server21/WareHouseManagement/WHPartStoreInfo/WHPartStoreQuery.aspx?FunctionID=0127",
]
for url in urls:
    code, data = post("/browser/goto", {"url": url, "force": True}, timeout=90)
    print("goto", url, code, data.get("url"), data.get("title"), data.get("error") or data.get("detail"))
    if code == 200 and "Login" not in str(data.get("url") or ""):
        break

code, snap = requests.get(f"{BASE}/browser/snapshot", timeout=30).json(), None
# fix
snap = requests.get(f"{BASE}/browser/snapshot", timeout=30).json()
inputs = [e for e in (snap.get("elements") or []) if (e.get("tag") or "").lower() in {"input", "select", "button", "a"}]
print("url", snap.get("url"), "title", snap.get("title"))
print("input-like count", len(inputs))
for e in inputs[:40]:
    print(
        f"  tag={e.get('tag')} type={e.get('type')} name={e.get('name')} id={e.get('id')} "
        f"placeholder={e.get('placeholder')} text={(e.get('text') or '')[:40]!r}"
    )

# 尝试若干 selector fill
sels = [
    "#txtPartNo",
    "input[name*='Part']",
    "input[id*='Part']",
    "input[name*='Item']",
    "xpath=//*[contains(text(),'料号')]/following::input[1]",
    "xpath=//label[contains(.,'料号')]/following::input[1]",
]
for sel in sels:
    code, data = post("/browser/fill", {"selector": sel, "text": "100-0002"})
    print("fill", sel, code, data.get("success"), data.get("error") or data.get("selector"))
