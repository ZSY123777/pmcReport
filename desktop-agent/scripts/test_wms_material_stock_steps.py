# -*- coding: utf-8 -*-
"""逐步联调 WMS 材料库存导出：每步打 windows-executor，结果写入日志。"""
from __future__ import annotations

import json
import time
from datetime import datetime
from pathlib import Path

import requests

BASE = "http://127.0.0.1:18080"
LOG = Path(r"d:\report\desktop-agent\data\wms_step_test_log.txt")
RESULTS: list[dict] = []


def post(path: str, body: dict | None = None, timeout: float = 90) -> dict:
    try:
        r = requests.post(f"{BASE}{path}", json=body or {}, timeout=timeout)
    except requests.RequestException as exc:
        return {"_error": True, "error": str(exc)}
    try:
        data = r.json()
    except Exception:
        data = {"raw": r.text[:500]}
    if not r.ok:
        return {"_http": r.status_code, "_error": True, **(data if isinstance(data, dict) else {"data": data})}
    return data if isinstance(data, dict) else {"data": data}


def get(path: str, timeout: float = 30) -> dict:
    try:
        r = requests.get(f"{BASE}{path}", timeout=timeout)
    except requests.RequestException as exc:
        return {"_error": True, "error": str(exc)}
    try:
        data = r.json()
    except Exception:
        data = {"raw": r.text[:500]}
    if not r.ok:
        return {"_http": r.status_code, "_error": True, **(data if isinstance(data, dict) else {"data": data})}
    return data if isinstance(data, dict) else {"data": data}


def record(step: str, ok: bool, detail: str, raw: dict | None = None) -> None:
    item = {
        "step": step,
        "ok": ok,
        "detail": detail,
        "time": datetime.now().strftime("%H:%M:%S"),
    }
    if raw is not None:
        # 截断大字段
        slim = {k: v for k, v in raw.items() if k not in {"elements", "image", "screenshot"}}
        if "logs" in raw:
            slim["logs"] = raw.get("logs")
        item["raw"] = slim
    RESULTS.append(item)
    mark = "OK  " if ok else "FAIL"
    line = f"[{mark}] {step}: {detail}"
    try:
        print(line)
    except UnicodeEncodeError:
        print(line.encode("utf-8", errors="replace").decode("utf-8", errors="replace"))
        try:
            import sys

            sys.stdout.buffer.write((line + "\n").encode("utf-8", errors="replace"))
        except Exception:
            pass


def save() -> None:
    LOG.parent.mkdir(parents=True, exist_ok=True)
    lines = [f"# WMS step test {datetime.now().isoformat()}", ""]
    for it in RESULTS:
        lines.append(f"## {it['time']} [{('OK' if it['ok'] else 'FAIL')}] {it['step']}")
        lines.append(it["detail"])
        if it.get("raw"):
            lines.append("```json")
            lines.append(json.dumps(it["raw"], ensure_ascii=False, indent=2)[:4000])
            lines.append("```")
        lines.append("")
    LOG.write_text("\n".join(lines), encoding="utf-8")
    print(f"\n日志已写入: {LOG}")


def snapshot_sample(n: int = 30) -> tuple[str, list[str]]:
    snap = get("/browser/snapshot")
    texts = []
    for el in snap.get("elements") or []:
        t = (el.get("text") or "").strip().replace("\xa0", " ").replace("\u3000", " ")
        if t:
            texts.append(t[:80])
        if len(texts) >= n:
            break
    title = (snap.get("title") or "").replace("\xa0", " ")
    url = snap.get("url") or ""
    return f"title={title} url={url}", texts


def main() -> None:
    # 0 health
    h = get("/health")
    record("0-health", bool(h.get("ok")), json.dumps(h, ensure_ascii=False), h)

    # 1 browser start
    r = post("/browser/start", {})
    record("1-browser-start", not r.get("_error") and r.get("success", True) is not False, str(r)[:300], r)

    # 2 open url
    r = post("/browser/goto", {"url": "http://server21/Default.aspx", "force": True}, timeout=120)
    ok = not r.get("_error") and ("url" in r or r.get("success"))
    record("2-open-url", ok, f"url={r.get('url')} title={r.get('title')} err={r.get('error') or r.get('detail')}", r)
    if not ok:
        save()
        return

    time.sleep(2)

    # 3 snapshot login
    summary, texts = snapshot_sample(40)
    has_login = any("用户名" in t or "密码" in t or "登录" in t or "厂区" in t for t in texts)
    record("3-login-page", has_login, f"{summary}; has_login_ui={has_login}; sample={' | '.join(texts[:15])}")

    # 4 wms_login
    r = post(
        "/browser/wms_login",
        {
            "username": "E11073",
            "password_credential_id": "WMS_SERVER21_PASSWORD",
            "plant": "苏州",
        },
        timeout=90,
    )
    ok = not r.get("_error") and r.get("success", True) is not False
    record("4-wms-login", ok, f"skipped={r.get('skipped')} logs={r.get('logs')} err={r.get('error') or r.get('detail')}", r)
    if not ok:
        summary, texts = snapshot_sample(20)
        record("4b-after-login-fail-snap", False, f"{summary}; {' | '.join(texts[:20])}")
        save()
        return

    time.sleep(3)

    # 5 home snapshot
    summary, texts = snapshot_sample(40)
    has_menu = any("原料仓" in t or "材料库存" in t or "仓管理" in t for t in texts)
    record("5-home", has_menu, f"{summary}; has_menu={has_menu}; sample={' | '.join(texts[:20])}")

    # 6 navigate menu
    r = post(
        "/browser/navigate_menu",
        {"parent": "原料仓管理", "child": "材料库存查询"},
        timeout=150,
    )
    ok = not r.get("_error") and r.get("success", True) is not False
    record("6-navigate-menu", ok, f"method={r.get('method')} logs={r.get('logs')} err={r.get('error') or r.get('detail')}", r)
    if not ok:
        summary, texts = snapshot_sample(30)
        record("6b-menu-fail-snap", False, f"{summary}; {' | '.join(texts[:25])}")
        save()
        return

    time.sleep(2.5)

    # 6c dump frames
    try:
        fr = get("/browser/frames", timeout=60)
        slim = []
        for f in fr.get("frames") or []:
            slim.append(
                {
                    "name": f.get("name"),
                    "url": f.get("url"),
                    "isMain": f.get("isMain"),
                    "body": (f.get("bodyText") or "")[:200],
                    "inputs": (f.get("inputs") or [])[:25],
                    "err": f.get("inputsError") or f.get("bodyTextError"),
                }
            )
        record("6c-frames", True, f"frameCount={len(slim)}", {"frames": slim})
        Path(r"d:\report\desktop-agent\data\wms_frames_dump.json").write_text(
            json.dumps(slim, ensure_ascii=False, indent=2), encoding="utf-8"
        )
    except Exception as exc:
        record("6c-frames", False, str(exc))

    # 7 page check
    summary, texts = snapshot_sample(40)
    has_filter = any("料号" in t or "fac" in t.lower() or "材料库存" in t or "筛选" in t for t in texts)
    record("7-query-page", has_filter, f"{summary}; has_filter={has_filter}; sample={' | '.join(texts[:20])}")

    # 8 fill material（即便 snapshot 未识别到「料号」也尝试填）
    selectors = [
        "xpath=//*[contains(normalize-space(),'料号')]/following::input[1]",
        "xpath=//td[contains(normalize-space(),'料号')]/following-sibling::td[1]//input",
        "xpath=//input[contains(@name,'Part') or contains(@id,'Part') or contains(@name,'Item') or contains(@id,'Item')]",
        "input[name*='Part' i]",
        "input[id*='Part' i]",
        "xpath=(//frame[@name='main']|//iframe[@name='main'])",
    ]
    # 从 frames dump 推断更好的 selector
    try:
        dump = json.loads(Path(r"d:\report\desktop-agent\data\wms_frames_dump.json").read_text(encoding="utf-8"))
        for f in dump:
            for inp in f.get("inputs") or []:
                if (inp.get("tag") == "input") and (inp.get("type") in {"", "text"}):
                    if inp.get("id"):
                        selectors.insert(0, f"#{inp['id']}")
                    if inp.get("name"):
                        selectors.insert(0, f"input[name='{inp['name']}']")
    except Exception:
        pass

    fill_ok = False
    last = {}
    for sel in selectors:
        if "frame" in sel and "following" not in sel:
            continue
        last = post("/browser/fill", {"selector": sel, "text": "100-0002"}, timeout=60)
        if not last.get("_error") and last.get("success", True) is not False:
            fill_ok = True
            record("8-fill-material", True, f"selector={sel} frame={last.get('frame')}", last)
            break
    if not fill_ok:
        record("8-fill-material", False, f"all selectors failed last={last}", last)
        save()
        return

    # 9 ensure fac
    r = post("/browser/ensure_select", {"label": "fac", "option": "1000"}, timeout=30)
    ok = not r.get("_error") and r.get("success", True) is not False
    record("9-ensure-fac", ok, f"skipped={r.get('skipped')} current={r.get('current')} logs={r.get('logs')} err={r.get('error') or r.get('detail')}", r)

    # 10 click search
    r = post("/browser/click_search", {"label": "每页显示"}, timeout=60)
    ok = not r.get("_error") and r.get("success", True) is not False
    record("10-click-search", ok, f"selector={r.get('selector')} logs={r.get('logs')} err={r.get('error') or r.get('detail')}", r)
    if not ok:
        summary, texts = snapshot_sample(30)
        record("10b-search-fail-snap", False, f"{summary}; {' | '.join(texts[:25])}")
        save()
        return

    time.sleep(2.5)

    # 11 has results?
    r = post("/browser/has_any_text", {"texts": ["Total", "StoreID", "品名"]}, timeout=30)
    has_any = bool(r.get("hasAny"))
    record("11-has-results", True, f"hasAny={has_any} found={r.get('found')}", r)
    if not has_any:
        record("11-early-end", True, "表格无查询结果，按脚本应提前结束")
        save()
        return

    # 12 click total
    r = post("/browser/click_total_link", {}, timeout=60)
    ok = not r.get("_error") and r.get("success", True) is not False
    record("12-click-total", ok, f"text={r.get('text')} selector={r.get('selector')} logs={r.get('logs')} err={r.get('error') or r.get('detail')}", r)
    if not ok:
        summary, texts = snapshot_sample(30)
        record("12b-total-fail-snap", False, f"{summary}; {' | '.join(texts[:25])}")
        save()
        return

    time.sleep(3)

    # 13 trace page
    summary, texts = snapshot_sample(40)
    has_export = any("导出All库存" in t or "物料追溯" in t or "导出" in t for t in texts)
    record("13-trace-page", has_export, f"{summary}; has_export_ui={has_export}; sample={' | '.join(texts[:20])}")

    # 14 download export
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
    ok = not r.get("_error") and bool(r.get("path") or r.get("success"))
    record("14-export-download", ok, f"path={r.get('path')} filename={r.get('filename')} method={r.get('method')} err={r.get('error') or r.get('detail')}", r)

    save()
    failed = [x for x in RESULTS if not x["ok"]]
    print(f"\n完成：共 {len(RESULTS)} 条记录，失败 {len(failed)} 条")
    for f in failed:
        print(f"  - {f['step']}: {f['detail'][:200]}")


if __name__ == "__main__":
    main()
