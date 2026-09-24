# -*- coding: utf-8 -*-
"""在已打开的材料库存查询页上：确认料号、点正确搜索、看结果。"""
from __future__ import annotations

import json
import time
from pathlib import Path

import requests

BASE = "http://127.0.0.1:18080"


def post(path, body=None, timeout=90):
    r = requests.post(f"{BASE}{path}", json=body or {}, timeout=timeout)
    try:
        data = r.json()
    except Exception:
        data = {"raw": r.text[:500]}
    return r.status_code, data


def get(path, timeout=60):
    r = requests.get(f"{BASE}{path}", timeout=timeout)
    return r.json()


def dump(tag):
    fr = get("/browser/frames")
    main = next((f for f in fr.get("frames") or [] if (f.get("name") or "").lower() == "main"), {})
    Path(rf"d:\report\desktop-agent\data\wms_dump_{tag}.json").write_text(
        json.dumps(
            {
                "url": main.get("url"),
                "body": (main.get("bodyText") or "")[:800],
                "inputs": [
                    i
                    for i in (main.get("inputs") or [])
                    if i.get("type") != "hidden"
                ][:60],
            },
            ensure_ascii=False,
            indent=2,
        ),
        encoding="utf-8",
    )
    print(tag, "url=", main.get("url"))
    print("body=", (main.get("bodyText") or "")[:400].replace("\n", " | "))
    print("inputs:")
    for i in [
        x
        for x in (main.get("inputs") or [])
        if x.get("type") != "hidden"
    ][:40]:
        print(" ", i)


# 确保在查询页
code, cur = 200, get("/browser/current")
print("current", cur)
fr = get("/browser/frames")
main = next((f for f in fr.get("frames") or [] if (f.get("name") or "").lower() == "main"), {})
if "WHPartStore" not in str(main.get("url") or ""):
    post("/browser/goto", {"url": "http://server21/Default.aspx", "force": True})
    time.sleep(1)
    post("/browser/wms_login", {"username": "E11073", "password_credential_id": "WMS_SERVER21_PASSWORD", "plant": "苏州"})
    time.sleep(2)
    post(
        "/browser/frame_goto",
        {
            "frame": "main",
            "url": "http://server21/WareHouseManageMent/WHPartStoreInfo/WHPartStoreQuery.aspx?FunctionID=0127",
        },
    )
    time.sleep(2)

post("/browser/fill", {"selector": "#txtPartNum", "text": "100-0002"})
dump("before_search")

# 尝试多种搜索
candidates = [
    "xpath=//*[contains(normalize-space(),'每页显示')]/following::input[@type='image'][1]",
    "xpath=//*[contains(normalize-space(),'Top')]/following::input[@type='image'][1]",
    "#imgSearch",
    "#btnSearch",
    "input[name*='Search' i]",
    "input[id*='Search' i]",
    "xpath=//input[@type='image' and contains(@src,'search')]",
    "xpath=//input[@type='image' and contains(@src,'Search')]",
    "xpath=//input[@type='image' and contains(@src,'find')]",
    "xpath=(//input[@type='image'])[last()]",
]
for sel in candidates:
    code, data = post("/browser/click", {"selector": sel})
    print("click", sel, code, data.get("success"), data.get("error") or data.get("frame"))
    if code == 200 and data.get("success") is not False and not data.get("_error"):
        time.sleep(3)
        dump("after_search_" + sel.replace("/", "_").replace(":", "_")[:40])
        # 检查是否有 Total
        code2, has = post("/browser/has_any_text", {"texts": ["Total", "StoreID", "品名", "普通电容", "100-0002"]})
        print(" has", has)
        if has.get("hasAny"):
            print("FOUND RESULTS with", sel)
            break
else:
    print("no search candidate produced results")
    dump("final")
