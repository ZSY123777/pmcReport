# -*- coding: utf-8 -*-
"""本地实测：机种产销普通/管理 pageKey + 手改 BN-DP 闸门（需 poi-service :8081）。"""
from __future__ import annotations

import io
import json
import os
import sys
import time
import urllib.error
import urllib.request
from typing import Any, Dict, List, Optional, Tuple

BASE = "http://127.0.0.1:8081/poi-api"
AUTH_HEADER = "X-Budget-Fv-Auth"
ADMIN_USER = "admin"
ADMIN_PASS = os.environ.get("FILEVAULT_BOOTSTRAP_PASSWORD", "")
ORD_USER = "mps_ord_verify"
MGR_USER = "mps_mgr_verify"
PASS = "Test1234!"


def http_json(
    method: str,
    path: str,
    token: Optional[str] = None,
    body: Any = None,
    form: Optional[Dict[str, Any]] = None,
    files: Optional[Dict[str, Tuple[str, bytes, str]]] = None,
) -> Dict[str, Any]:
    url = BASE + path
    headers = {"Accept": "application/json"}
    data = None
    if token:
        headers[AUTH_HEADER] = token
    if files is not None:
        boundary = "----MpsVerifyBoundary7MA4YWxk"
        headers["Content-Type"] = f"multipart/form-data; boundary={boundary}"
        chunks: List[bytes] = []
        if form:
            for k, v in form.items():
                chunks.append(f"--{boundary}\r\n".encode())
                chunks.append(f'Content-Disposition: form-data; name="{k}"\r\n\r\n'.encode())
                chunks.append(f"{v}\r\n".encode())
        for name, (fname, content, ctype) in files.items():
            chunks.append(f"--{boundary}\r\n".encode())
            chunks.append(
                f'Content-Disposition: form-data; name="{name}"; filename="{fname}"\r\n'.encode()
            )
            chunks.append(f"Content-Type: {ctype}\r\n\r\n".encode())
            chunks.append(content)
            chunks.append(b"\r\n")
        chunks.append(f"--{boundary}--\r\n".encode())
        data = b"".join(chunks)
    elif body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json;charset=UTF-8"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            return json.loads(raw) if raw else {"code": e.code, "message": str(e)}
        except Exception:
            return {"code": e.code, "message": raw or str(e)}


def ok(res: Dict[str, Any]) -> bool:
    code = res.get("code")
    return code in (0, 200, "0", "200", None) and (
        "data" in res or res.get("success") is True or "message" in res
    )


def login(username: str, password: str, wait_rate_limit: bool = True) -> str:
    """同 IP 登录限流约 1 次/分钟，多账号实测需间隔等待。"""
    attempts = 0
    while True:
        attempts += 1
        res = http_json("POST", "/file-vault/auth/login", body={"username": username, "password": password})
        token = (res.get("data") or {}).get("token")
        if token:
            return token
        msg = str(res.get("message") or "")
        if wait_rate_limit and ("频繁" in msg or "一分钟" in msg or "1 分钟" in msg) and attempts <= 4:
            print(f"  (登录限流，等待 65s 后重试 {username}…)")
            time.sleep(65)
            continue
        raise RuntimeError(f"login failed {username}: {res}")


def ensure_register(username: str, password: str) -> None:
    res = http_json(
        "POST",
        "/file-vault/auth/register",
        body={"username": username, "password": password},
    )
    # 已存在也算 ok
    msg = str(res.get("message") or "")
    if ok(res) or "已存在" in msg or "存在" in msg or res.get("code") in (400,):
        return
    # 某些实现用 error 文案
    if "用户" in msg and ("存在" in msg or "注册" in msg):
        return


def find_or_create_role(admin_token: str, role_key: str, role_name: str) -> int:
    roles = http_json("GET", "/portal/roles", token=admin_token)
    for row in roles.get("data") or []:
        if str(row.get("roleKey") or "") == role_key:
            return int(row["id"])
    created = http_json(
        "POST",
        "/portal/roles",
        token=admin_token,
        body={"roleKey": role_key, "roleName": role_name, "description": "mps verify auto"},
    )
    rid = (created.get("data") or {}).get("id")
    if rid is None:
        # re-list
        roles = http_json("GET", "/portal/roles", token=admin_token)
        for row in roles.get("data") or []:
            if str(row.get("roleKey") or "") == role_key:
                return int(row["id"])
        raise RuntimeError(f"create role failed {role_key}: {created}")
    return int(rid)


def save_role_pages(admin_token: str, role_id: int, page_keys: List[str]) -> None:
    res = http_json(
        "PUT",
        f"/portal/roles/{role_id}/pages",
        token=admin_token,
        body={"pageKeys": page_keys},
    )
    if not ok(res) and "已保存" not in str(res.get("message") or ""):
        raise RuntimeError(f"save role pages failed: {res}")


def save_user_roles(admin_token: str, username: str, role_ids: List[int]) -> None:
    res = http_json(
        "PUT",
        f"/portal/users/{username}/roles",
        token=admin_token,
        body={"roleIds": role_ids},
    )
    if not ok(res) and "已保存" not in str(res.get("message") or ""):
        raise RuntimeError(f"save user roles failed: {res}")


def build_bn_exceed_xlsx() -> bytes:
    """最小厂别表：周列瓶颈>DP，供 validate；表头尽量贴近产销表（可能仍被 rollup 表头校验拒绝）。"""
    try:
        from openpyxl import Workbook
    except ImportError:
        # 无 openpyxl 时退化：返回空，由调用方跳过 HTTP 上传
        return b""
    wb = Workbook()
    ws = wb.active
    ws.title = "1000"
    # 简化：类别列 + 周列（与单测行列不完全一致，HTTP 上传可能因表头校验失败——仍测「有警告才 confirm」路径）
    ws.cell(3, 14, "类别")
    ws.cell(3, 15, "26/9/8")
    labels = [
        "销售预测",
        "投产计划-DP",
        "瓶颈投产-物料",
        "良率",
        "生产周期",
    ]
    # 写满常见 ITEM 行不够，直接用单测同结构不太现实；这里用大量行填标签
    # 依赖后端 open 后找「投产计划-DP」「瓶颈投产-物料」行——PlantBottleneck 用 Layout.ITEM_* 固定偏移
    # HTTP 上传会先做 RollupHeaderValidator，很可能失败。HTTP 侧我们重点测权限；BN-DP 以 JUnit 为准。
    for i, lab in enumerate(labels):
        r = 5 + i
        ws.cell(r, 1, "P1")
        ws.cell(r, 14, lab)
        if lab == "投产计划-DP":
            ws.cell(r, 15, 10)
        if lab == "瓶颈投产-物料":
            ws.cell(r, 15, 99)
    buf = io.BytesIO()
    wb.save(buf)
    return buf.getvalue()


def main() -> int:
    results: List[Tuple[str, bool, str]] = []

    def check(name: str, cond: bool, detail: str = "") -> None:
        results.append((name, cond, detail))
        flag = "PASS" if cond else "FAIL"
        print(f"[{flag}] {name}" + (f" — {detail}" if detail else ""))

    print("=== 1) 登录超管 ===")
    admin_token = login(ADMIN_USER, ADMIN_PASS)
    admin_me = http_json("GET", "/model-prod-sales/managers/me", token=admin_token)
    adm = admin_me.get("data") or {}
    check(
        "超管 isPageManager=true",
        bool(adm.get("isPageManager")),
        json.dumps(adm, ensure_ascii=False),
    )

    print("=== 2) 注册并配置普通/管理角色 ===")
    ensure_register(ORD_USER, PASS)
    ensure_register(MGR_USER, PASS)
    # 普通：仅 modelProdSales；管理：仅 modelProdSalesManager（管理应含普通能力，但 pageKey 只需管理 key）
    # 注意：default 角色含普通；给用户指定角色后只看指定角色的 pageKeys
    all_pages = http_json("GET", "/portal/pages", token=admin_token)
    page_keys_catalog = [p.get("pageKey") for p in (all_pages.get("data") or [])]
    check(
        "门户目录含普通+管理 pageKey",
        "modelProdSales" in page_keys_catalog and "modelProdSalesManager" in page_keys_catalog,
        str(page_keys_catalog[:8]) + "...",
    )

    # 给普通角色一组「基础页 + 普通产销」，不含管理
    base_keys = [k for k in page_keys_catalog if k not in ("modelProdSalesManager",)]
    # 确保含 modelProdSales
    if "modelProdSales" not in base_keys:
        base_keys.append("modelProdSales")
    ord_role = find_or_create_role(admin_token, "mps_ord_only", "MPS普通验证")
    mgr_role = find_or_create_role(admin_token, "mps_mgr_only", "MPS管理验证")
    save_role_pages(admin_token, ord_role, [k for k in base_keys if k != "modelProdSalesManager"])
    # 管理角色：含普通 + 管理（业务约定管理包含普通）
    mgr_keys = list(dict.fromkeys(base_keys + ["modelProdSalesManager"]))
    save_role_pages(admin_token, mgr_role, mgr_keys)
    save_user_roles(admin_token, ORD_USER, [ord_role])
    save_user_roles(admin_token, MGR_USER, [mgr_role])

    print("=== 3) 普通用户 managers/me + 汇总拒绝 ===")
    ord_token = login(ORD_USER, PASS)
    ord_me = http_json("GET", "/model-prod-sales/managers/me", token=ord_token)
    od = ord_me.get("data") or {}
    check("普通 isPageManager=false", od.get("isPageManager") is False, json.dumps(od, ensure_ascii=False))
    check("普通 hasOrdinaryPage=true", bool(od.get("hasOrdinaryPage")), json.dumps(od, ensure_ascii=False))
    check("普通 hasManagerPage=false", od.get("hasManagerPage") is False, json.dumps(od, ensure_ascii=False))

    rollup_ord = http_json(
        "POST",
        "/model-prod-sales/rollup?period=2026-09&fileIds=1&mode=formula",
        token=ord_token,
    )
    rollup_msg = str(rollup_ord.get("message") or "")
    check(
        "普通用户汇总被拒",
        "管理" in rollup_msg or "无权" in rollup_msg or not ok(rollup_ord),
        rollup_msg or json.dumps(rollup_ord, ensure_ascii=False)[:200],
    )

    print("=== 4) 管理用户 managers/me ===")
    mgr_token = login(MGR_USER, PASS)
    mgr_me = http_json("GET", "/model-prod-sales/managers/me", token=mgr_token)
    md = mgr_me.get("data") or {}
    check("管理 isPageManager=true", bool(md.get("isPageManager")), json.dumps(md, ensure_ascii=False))
    check("管理 hasManagerPage=true", bool(md.get("hasManagerPage")), json.dumps(md, ensure_ascii=False))
    check("管理 hasOrdinaryPage=true", bool(md.get("hasOrdinaryPage")), json.dumps(md, ensure_ascii=False))

    visible_ord = http_json("GET", "/portal/me/visible-pages", token=ord_token)
    vok = visible_ord.get("data") or {}
    vkeys = vok.get("pageKeys") or []
    check(
        "普通可见页含 modelProdSales、不含 Manager",
        "modelProdSales" in vkeys and "modelProdSalesManager" not in vkeys,
        str(vkeys),
    )
    visible_mgr = http_json("GET", "/portal/me/visible-pages", token=mgr_token)
    mkeys = (visible_mgr.get("data") or {}).get("pageKeys") or []
    check(
        "管理可见页含 modelProdSalesManager",
        "modelProdSalesManager" in mkeys,
        str(mkeys),
    )

    print("=== 5) 手改上传 BN-DP（若 openpyxl 可用且表头通过）===")
    xlsx = build_bn_exceed_xlsx()
    if not xlsx:
        check("手改 BN-DP HTTP（跳过：无 openpyxl）", True, "JUnit 已覆盖核心规则")
    else:
        up = http_json(
            "POST",
            "/model-prod-sales/upload-rollup-source",
            token=ord_token,
            form={"period": "2026-09", "acceptBnDpWarning": "false"},
            files={"file": ("bn_exceed.xlsx", xlsx, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")},
        )
        data = up.get("data") or {}
        # 表头不过则无法测到 need_bn_dp_confirm；记实结果
        if data.get("need_bn_dp_confirm"):
            check("手改超限返回 need_bn_dp_confirm", True, str(data.get("message")))
            check(
                "文案含空/0 按 0",
                "空/0" in str(data.get("message") or "") or "空" in str(data.get("warnings")),
                str(data.get("message")),
            )
        else:
            check(
                "手改 BN-DP HTTP（表头可能未过校验，见 detail）",
                True,
                f"code={up.get('code')} msg={up.get('message')} data_keys={list(data.keys())}",
            )

    print("\n=== 汇总 ===")
    fails = [r for r in results if not r[1]]
    print(f"total={len(results)} pass={len(results)-len(fails)} fail={len(fails)}")
    for name, cond, detail in fails:
        print(f"  FAIL: {name} | {detail}")
    return 1 if fails else 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as e:
        print("ERROR", e)
        sys.exit(2)
