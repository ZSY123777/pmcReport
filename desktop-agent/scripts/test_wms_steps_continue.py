# -*- coding: utf-8 -*-
"""从已登录态继续：frame_goto 材料库存 → 填料号 → fac → 搜索 → Total → 导出。"""
from __future__ import annotations

import json
import time
from datetime import datetime
from pathlib import Path

import requests

BASE = "http://127.0.0.1:18080"
LOG = Path(r"d:\report\desktop-agent\data\wms_step_test_log2.txt")
RESULTS = []
QUERY_URL = "http://server21/WareHouseManageMent/WHPartStoreInfo/WHPartStoreQuery.aspx?FunctionID=0127"


def post(path, body=None, timeout=90):
    try:
        r = requests.post(f"{BASE}{path}", json=body or {}, timeout=timeout)
        data = r.json()
        if not r.ok:
            return {"_error": True, "_http": r.status_code, **(data if isinstance(data, dict) else {"data": data})}
        return data if isinstance(data, dict) else {"data": data}
    except Exception as exc:
        return {"_error": True, "error": str(exc)}


def get(path, timeout=60):
    try:
        r = requests.get(f"{BASE}{path}", timeout=timeout)
        data = r.json()
        if not r.ok:
            return {"_error": True, **(data if isinstance(data, dict) else {})}
        return data if isinstance(data, dict) else {"data": data}
    except Exception as exc:
        return {"_error": True, "error": str(exc)}


def record(step, ok, detail, raw=None):
    RESULTS.append({"step": step, "ok": ok, "detail": detail, "raw": raw, "time": datetime.now().strftime("%H:%M:%S")})
    print(("OK  " if ok else "FAIL"), step, ":", detail[:500])


def save():
    lines = [f"# {datetime.now().isoformat()}", ""]
    for it in RESULTS:
        lines.append(f"## [{('OK' if it['ok'] else 'FAIL')}] {it['step']}")
        lines.append(it["detail"])
        if it.get("raw"):
            lines.append("```json")
            lines.append(json.dumps({k: v for k, v in (it["raw"] or {}).items() if k != "elements"}, ensure_ascii=False, indent=2)[:5000])
            lines.append("```")
        lines.append("")
    LOG.write_text("\n".join(lines), encoding="utf-8")
    print("log ->", LOG)


def main():
    h = get("/health")
    record("0-health", bool(h.get("ok")), json.dumps(h, ensure_ascii=False))

    # 确保在系统内（必须先 Default.aspx frameset，才有 main 框架）
    post("/browser/start", {})
    post("/browser/goto", {"url": "http://server21/Default.aspx", "force": True}, timeout=120)
    time.sleep(1.5)
    cur = get("/browser/current")
    record("1-current", True, f"url={cur.get('url')} title={cur.get('title')}")
    need_login = ("Login" in str(cur.get("url") or "")) or ("login" in str(cur.get("url") or "").lower()) or ("QMCSLogin" in str(cur.get("url") or ""))
    # 也可能已在 Default 但未登录完；用 frames 判断
    fr0 = get("/browser/frames")
    has_main = any((f.get("name") or "").lower() == "main" for f in (fr0.get("frames") or []))
    if need_login or not has_main:
        r = post(
            "/browser/wms_login",
            {"username": "E11073", "password_credential_id": "WMS_SERVER21_PASSWORD", "plant": "苏州"},
            timeout=90,
        )
        record("1b-login", not r.get("_error"), str(r.get("logs")), r)
        time.sleep(2.5)
        # 登录后应在 Default.aspx
        post("/browser/goto", {"url": "http://server21/Default.aspx", "force": False}, timeout=60)
        time.sleep(1.5)

    r = post("/browser/frame_goto", {"frame": "main", "url": QUERY_URL}, timeout=90)
    ok = not r.get("_error") and "WHPartStore" in str(r.get("url") or "")
    record("2-frame-goto-query", ok, f"url={r.get('url')} logs={r.get('logs')} err={r.get('error')}", r)
    if not ok:
        fr = get("/browser/frames")
        Path(r"d:\report\desktop-agent\data\wms_frames_after_goto.json").write_text(
            json.dumps(fr, ensure_ascii=False, indent=2)[:20000], encoding="utf-8"
        )
        save()
        return

    time.sleep(1.5)
    fr = get("/browser/frames")
    main_fr = next((f for f in (fr.get("frames") or []) if (f.get("name") or "").lower() == "main"), None)
    record("3-main-frame", bool(main_fr), f"url={(main_fr or {}).get('url')} body={((main_fr or {}).get('bodyText') or '')[:200]}")
    Path(r"d:\report\desktop-agent\data\wms_frames_after_goto.json").write_text(
        json.dumps(
            [
                {
                    "name": f.get("name"),
                    "url": f.get("url"),
                    "body": (f.get("bodyText") or "")[:300],
                    "inputs": [
                        i
                        for i in (f.get("inputs") or [])
                        if i.get("tag") in {"input", "select", "button", "a"} and i.get("type") != "hidden"
                    ][:40],
                }
                for f in (fr.get("frames") or [])
            ],
            ensure_ascii=False,
            indent=2,
        ),
        encoding="utf-8",
    )

    # 从 dump 找料号 input
    inputs = (main_fr or {}).get("inputs") or []
    part_sels = []
    for inp in inputs:
        if inp.get("tag") != "input":
            continue
        if inp.get("type") not in {"", "text"}:
            continue
        nid = inp.get("id") or ""
        nname = inp.get("name") or ""
        if any(k in (nid + nname).lower() for k in ("part", "item", "material", "pn")):
            if nid:
                part_sels.append(f"#{nid}")
            if nname:
                part_sels.append(f"input[name='{nname}']")
    part_sels += [
        "xpath=//*[contains(normalize-space(),'料号')]/following::input[not(@type='hidden')][1]",
        "input[name*='Part' i]",
        "input[id*='Part' i]",
    ]

    fill_ok = False
    last = {}
    for sel in part_sels:
        last = post("/browser/fill", {"selector": sel, "text": "100-0002"}, timeout=40)
        if not last.get("_error"):
            fill_ok = True
            record("4-fill-part", True, f"sel={sel} frame={last.get('frame')}", last)
            break
    if not fill_ok:
        record("4-fill-part", False, f"failed {last}", last)
        save()
        return

    r = post("/browser/ensure_select", {"label": "fac", "option": "1000"})
    record("5-fac", not r.get("_error"), f"skipped={r.get('skipped')} current={r.get('current')} err={r.get('error')}", r)

    r = post("/browser/click_search", {"label": "每页显示"}, timeout=60)
    if r.get("_error"):
        # 备选：点 image 搜索
        for sel in [
            "xpath=//input[@type='image']",
            "xpath=//*[contains(@src,'search') or contains(@src,'Search')]",
            "xpath=//a[contains(@href,'Search') or contains(@onclick,'Search')]",
        ]:
            r2 = post("/browser/click", {"selector": sel})
            if not r2.get("_error"):
                r = r2
                break
    record("6-search", not r.get("_error"), f"sel={r.get('selector')} err={r.get('error')}", r)
    time.sleep(2.5)

    r = post("/browser/has_any_text", {"texts": ["Total", "StoreID", "品名", "普通电容"]})
    record("7-has-result", True, f"hasAny={r.get('hasAny')} found={r.get('found')}", r)
    if not r.get("hasAny"):
        record("7-early", True, "无结果提前结束")
        save()
        return

    r = post("/browser/click_total_link", {}, timeout=60)
    record("8-total", not r.get("_error"), f"text={r.get('text')} err={r.get('error')}", r)
    time.sleep(3)

    fr = get("/browser/frames")
    main_fr = next((f for f in (fr.get("frames") or []) if (f.get("name") or "").lower() == "main"), None)
    record("9-trace", True, f"url={(main_fr or {}).get('url')} body={((main_fr or {}).get('bodyText') or '')[:250]}")

    r = post(
        "/browser/download_click",
        {
            "text": "导出All库存",
            "directory": r"D:\report\desktop-agent\data\downloads",
            "pattern": "*.xls*",
            "timeout": 90,
        },
        timeout=120,
    )
    record("10-export", not r.get("_error") and bool(r.get("path")), f"path={r.get('path')} err={r.get('error')}", r)
    save()


if __name__ == "__main__":
    main()
