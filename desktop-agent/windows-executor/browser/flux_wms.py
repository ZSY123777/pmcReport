"""FLUX WMS（新）材料库存导出：页面操作实现（由 playwright_driver 包装调用）。"""
from __future__ import annotations

import fnmatch
import time
from pathlib import Path
from typing import Any


FLUX_URL = "https://wms.apps.innolight.com:18888/?culture=zh&ssoclient=WMS"
PORTAL_APP_TEXT = "WMS(新)"
DEFAULT_PLANTS = ("1000", "2000", "5000", "5001")


def _sleep(s: float = 0.25) -> None:
    time.sleep(max(0.05, float(s)))


def _visible_click(loc, timeout: float = 6000) -> None:
    loc.first.wait_for(state="visible", timeout=timeout)
    try:
        loc.first.click(timeout=timeout)
    except Exception:
        loc.first.click(timeout=timeout, force=True)


def _click_text(page, text: str, *, exact: bool = False, timeout: float = 6000) -> bool:
    needles = [text]
    if not exact:
        needles.append(text.replace("（", "(").replace("）", ")"))
        needles.append(text.replace("(", "（").replace(")", "）"))
    for needle in needles:
        for root in [page, *list(getattr(page, "frames", []) or [])]:
            try:
                loc = root.get_by_text(needle, exact=exact)
                if loc.count() > 0:
                    _visible_click(loc, timeout=timeout)
                    return True
            except Exception:
                continue
            try:
                loc = root.locator(f"xpath=//*[contains(normalize-space(),'{needle}')]")
                if loc.count() > 0 and loc.first.is_visible(timeout=800):
                    _visible_click(loc, timeout=timeout)
                    return True
            except Exception:
                continue
    return False


def _page_blob(page) -> str:
    try:
        return (page.locator("body").inner_text(timeout=2000) or "")[:8000]
    except Exception:
        try:
            return (page.content() or "")[:8000]
        except Exception:
            return ""


def open_wms_new_or_direct(page, logs: list[str] | None = None) -> dict[str, Any]:
    """门户点「WMS(新)」；失败则直开 FLUX URL。"""
    logs = logs if logs is not None else []
    origin = page
    before = set()
    try:
        before = set(page.context.pages)
    except Exception:
        before = {page}

    clicked = _click_text(page, PORTAL_APP_TEXT, exact=False, timeout=5000)
    if clicked:
        logs.append("已点击门户「WMS(新)」")
        deadline = time.time() + 12.0
        while time.time() < deadline:
            try:
                pages = list(page.context.pages)
            except Exception:
                pages = []
            for cand in reversed(pages):
                if cand in before and cand is origin:
                    continue
                try:
                    url = (cand.url or "").lower()
                except Exception:
                    continue
                if "wms.apps.innolight.com" in url or "ssoclient=wms" in url:
                    try:
                        cand.bring_to_front()
                    except Exception:
                        pass
                    logs.append(f"已切到新标签：{cand.url}")
                    return {"success": True, "method": "portal_click", "url": cand.url, "page": cand, "logs": logs}
            _sleep(0.35)

    logs.append("门户入口失败或未开新页，直开 FLUX WMS URL")
    target = origin
    try:
        target = page.context.new_page()
    except Exception:
        target = origin
    target.goto(FLUX_URL, wait_until="domcontentloaded", timeout=45000)
    try:
        target.bring_to_front()
    except Exception:
        pass
    logs.append(f"已直开：{target.url}")
    return {"success": True, "method": "direct_url", "url": target.url, "page": target, "logs": logs}


def flux_login(page, username: str, password: str, logs: list[str] | None = None) -> dict[str, Any]:
    logs = logs if logs is not None else []
    user = (username or "").strip()
    pwd = password or ""
    if not user or not pwd:
        raise ValueError("FLUX 用户名/密码不能为空")

    # 已进系统（有菜单/仓库名）则跳过
    blob = _page_blob(page)
    if "功能检索" in blob or "PMC操作" in blob or "材料库存查询" in blob:
        logs.append("已在 FLUX 系统内，跳过登录")
        return {"success": True, "skipped": True, "logs": logs}

    # 填用户编号 / 密码
    filled_user = False
    filled_pwd = False
    selectors_user = [
        "input[placeholder*='用户编号']",
        "input[placeholder*='用户']",
        "xpath=//input[contains(@placeholder,'用户')]",
        "input[type='text']",
    ]
    selectors_pwd = [
        "input[placeholder*='用户密码']",
        "input[placeholder*='密码']",
        "input[type='password']",
    ]
    for sel in selectors_user:
        try:
            loc = page.locator(sel).first
            if loc.count() > 0 and loc.is_visible(timeout=800):
                loc.click(timeout=2000)
                loc.fill(user, timeout=3000)
                filled_user = True
                logs.append(f"已填用户编号（{sel}）")
                break
        except Exception:
            continue
    for sel in selectors_pwd:
        try:
            loc = page.locator(sel).first
            if loc.count() > 0 and loc.is_visible(timeout=800):
                loc.click(timeout=2000)
                loc.fill(pwd, timeout=3000)
                filled_pwd = True
                logs.append(f"已填密码（{sel}）")
                break
        except Exception:
            continue
    if not filled_user or not filled_pwd:
        raise LookupError(f"FLUX 登录框未找到 user={filled_user} pwd={filled_pwd}")

    if not _click_text(page, "进入系统", exact=True, timeout=8000):
        # 红按钮兜底
        try:
            page.locator("button:has-text('进入系统'), .el-button:has-text('进入系统')").first.click(timeout=5000)
        except Exception as exc:
            raise LookupError(f"找不到「进入系统」：{exc}") from exc
    logs.append("已点击「进入系统」")
    _sleep(0.6)

    # 强制登录（可选）
    blob = _page_blob(page)
    if "强制登录" in blob or "其他终端登录" in blob or "未正常退出" in blob:
        if _click_text(page, "强制登录", exact=True, timeout=5000):
            logs.append("已点击「强制登录」")
            _sleep(0.5)

    # 选择仓库 → 确认（默认）
    deadline = time.time() + 15.0
    while time.time() < deadline:
        blob = _page_blob(page)
        if "选择仓库" in blob or "可用业务仓库" in blob:
            if _click_text(page, "确认", exact=True, timeout=4000):
                logs.append("已在「选择仓库」点确认")
                _sleep(0.8)
                break
        if "功能检索" in blob or "FLUX WMS" in blob and "进入系统" not in blob:
            break
        _sleep(0.35)

    logs.append(f"登录后 url={page.url}")
    return {"success": True, "url": page.url, "logs": logs}


def flux_open_pmc_material_query(page, logs: list[str] | None = None) -> dict[str, Any]:
    logs = logs if logs is not None else []
    # 已在目标页
    blob = _page_blob(page)
    if "材料库存查询" in blob and "当前厂区" in blob and "查询条件" in blob:
        logs.append("已在材料库存查询页")
        return {"success": True, "already": True, "logs": logs}

    # 点左上角汉堡菜单
    opened = False
    menu_sels = [
        "xpath=//*[contains(@class,'hamburger') or contains(@class,'menu')]/descendant-or-self::*[self::i or self::button or self::span][1]",
        "xpath=//header//*[contains(@class,'icon') or name()='i' or name()='svg'][1]",
        "css=header .hamburger, header .el-icon, .navbar .hamburger",
    ]
    for sel in menu_sels:
        try:
            loc = page.locator(sel).first
            if loc.count() > 0 and loc.is_visible(timeout=600):
                loc.click(timeout=3000)
                opened = True
                logs.append(f"已点菜单图标（{sel}）")
                break
        except Exception:
            continue
    if not opened:
        # 坐标兜底：红标旁常见位置
        try:
            page.mouse.click(96, 28)
            opened = True
            logs.append("已点菜单图标（坐标兜底 96,28）")
        except Exception as exc:
            logs.append(f"菜单图标点击失败：{exc}")
    _sleep(0.4)

    # 功能检索更快
    try:
        search = page.get_by_placeholder("功能检索")
        if search.count() > 0:
            search.first.click(timeout=2000)
            search.first.fill("材料库存查询")
            _sleep(0.4)
            if _click_text(page, "材料库存查询(新-PMC)", exact=False, timeout=5000) or _click_text(
                page, "材料库存查询（新-PMC）", exact=False, timeout=3000
            ):
                logs.append("已通过功能检索打开材料库存查询(新-PMC)")
                _sleep(0.6)
                return {"success": True, "method": "search", "logs": logs}
    except Exception as exc:
        logs.append(f"功能检索失败：{exc}")

    if not _click_text(page, "PMC操作", exact=False, timeout=5000):
        raise LookupError("找不到一级菜单「PMC操作」")
    logs.append("已点击「PMC操作」")
    _sleep(0.35)
    if not (
        _click_text(page, "材料库存查询(新-PMC)", exact=False, timeout=6000)
        or _click_text(page, "材料库存查询（新-PMC）", exact=False, timeout=4000)
        or _click_text(page, "材料库存查询", exact=False, timeout=4000)
    ):
        raise LookupError("找不到二级菜单「材料库存查询(新-PMC)」")
    logs.append("已点击「材料库存查询(新-PMC)」")
    _sleep(0.6)
    return {"success": True, "method": "menu", "logs": logs}


def flux_select_plants_and_query(
    page,
    plants: list[str] | None = None,
    logs: list[str] | None = None,
) -> dict[str, Any]:
    logs = logs if logs is not None else []
    wanted = [str(p).strip() for p in (plants or list(DEFAULT_PLANTS)) if str(p).strip()]
    # 点开「当前厂区」多选
    opened = False
    try:
        label = page.locator("xpath=//*[contains(normalize-space(),'当前厂区')]").first
        if label.count() > 0:
            # 点标签下方输入框
            box = page.locator(
                "xpath=//*[contains(normalize-space(),'当前厂区')]/following::*[contains(@class,'el-select') or contains(@class,'select') or self::input][1]"
            ).first
            if box.count() > 0:
                box.click(timeout=4000)
                opened = True
                logs.append("已点击当前厂区多选框")
    except Exception as exc:
        logs.append(f"当前厂区定位异常：{exc}")
    if not opened:
        try:
            page.locator(".el-select, .el-select__wrapper").first.click(timeout=4000)
            opened = True
            logs.append("已点击首个下拉框（当前厂区兜底）")
        except Exception as exc:
            raise LookupError(f"无法打开当前厂区多选：{exc}") from exc
    _sleep(0.3)

    for code in wanted:
        clicked = False
        # 勾选框旁文字
        try:
            opt = page.locator(
                f"xpath=//*[contains(@class,'el-select-dropdown') or contains(@class,'el-popper')]"
                f"//*[normalize-space()='{code}' or contains(normalize-space(),'{code}')]"
            ).first
            if opt.count() > 0:
                # 点行或左侧 checkbox
                try:
                    row = opt.locator("xpath=ancestor::*[contains(@class,'el-select-dropdown__item') or contains(@class,'el-option')][1]")
                    if row.count() > 0:
                        cb = row.locator("input[type='checkbox'], .el-checkbox").first
                        if cb.count() > 0:
                            cb.click(timeout=2000)
                        else:
                            row.click(timeout=2000)
                    else:
                        opt.click(timeout=2000)
                except Exception:
                    opt.click(timeout=2000)
                clicked = True
        except Exception:
            pass
        if not clicked:
            # 模糊查询框输入再勾
            try:
                fuzzy = page.get_by_placeholder("模糊查询")
                if fuzzy.count() > 0:
                    fuzzy.first.fill(code)
                    _sleep(0.2)
                    page.locator(f"text='{code}'").first.click(timeout=2000)
                    clicked = True
            except Exception:
                pass
        logs.append(f"{'已勾选' if clicked else '未勾到'} 厂区 {code}")
        _sleep(0.15)

    # 收起下拉：点查询条件标题
    try:
        page.keyboard.press("Escape")
    except Exception:
        pass
    _sleep(0.2)

    if not _click_text(page, "查询", exact=True, timeout=6000):
        try:
            page.locator("button:has-text('查询'), .el-button:has-text('查询')").last.click(timeout=5000)
        except Exception as exc:
            raise LookupError(f"找不到「查询」按钮：{exc}") from exc
    logs.append("已点击「查询」")
    return {"success": True, "plants": wanted, "logs": logs}


def flux_wait_table_ready(page, timeout: float = 300.0, logs: list[str] | None = None) -> dict[str, Any]:
    """等待查询结果：表体出现行，或底栏「总共」>0。最长约 5 分钟。"""
    logs = logs if logs is not None else []
    deadline = time.time() + max(30.0, float(timeout))
    last = ""
    while time.time() < deadline:
        try:
            # 行数
            rows = page.locator(
                "xpath=//table//tbody/tr[td] | //*[contains(@class,'el-table__body')]//tr[contains(@class,'el-table__row')]"
            )
            n = rows.count()
            if n >= 1:
                # 排除空状态行
                try:
                    txt = (rows.first.inner_text(timeout=800) or "").strip()
                except Exception:
                    txt = "x"
                if txt and "暂无" not in txt and "没有数据" not in txt:
                    logs.append(f"表格已加载，约 {n} 行")
                    return {"success": True, "rows": n, "logs": logs}
            foot = page.locator("xpath=//*[contains(normalize-space(),'总共')]").first
            if foot.count() > 0:
                t = foot.inner_text(timeout=800) or ""
                last = t
                import re

                m = re.search(r"总共\s*(\d+)", t)
                if m and int(m.group(1)) > 0:
                    logs.append(f"底栏显示有数据：{t.strip()}")
                    return {"success": True, "footer": t.strip(), "logs": logs}
        except Exception as exc:
            last = str(exc)
        _sleep(1.0)
    raise TimeoutError(f"等待材料库存数据超时（{timeout}s），last={last}")


def flux_select_all_and_export_download(
    page,
    download_dir: Path,
    pattern: str = "*",
    timeout: float = 120.0,
    logs: list[str] | None = None,
) -> dict[str, Any]:
    logs = logs if logs is not None else []
    download_dir = Path(download_dir)
    download_dir.mkdir(parents=True, exist_ok=True)

    def _snapshot() -> dict[str, tuple[float, int]]:
        out: dict[str, tuple[float, int]] = {}
        for p in download_dir.iterdir():
            if not p.is_file():
                continue
            if p.name.endswith((".crdownload", ".tmp", ".partial")):
                continue
            try:
                st = p.stat()
                out[str(p.resolve()).lower()] = (st.st_mtime, st.st_size)
            except OSError:
                continue
        # 也扫用户 Downloads
        home_dl = Path.home() / "Downloads"
        if home_dl.is_dir():
            for p in home_dl.iterdir():
                if not p.is_file() or p.name.endswith((".crdownload", ".tmp", ".partial")):
                    continue
                try:
                    st = p.stat()
                    out[str(p.resolve()).lower()] = (st.st_mtime, st.st_size)
                except OSError:
                    continue
        return out

    def _pick_new(before: dict[str, tuple[float, int]]) -> Path | None:
        cands: list[Path] = []
        for root in (download_dir, Path.home() / "Downloads"):
            if not root.is_dir():
                continue
            for p in root.iterdir():
                if not p.is_file() or p.name.endswith((".crdownload", ".tmp", ".partial")):
                    continue
                try:
                    st = p.stat()
                except OSError:
                    continue
                if st.st_size <= 0:
                    continue
                key = str(p.resolve()).lower()
                prev = before.get(key)
                if prev is None or st.st_mtime > prev[0] + 0.05 or st.st_size != prev[1]:
                    cands.append(p)
        if not cands:
            return None
        pat = (pattern or "*").lower()
        matched = [p for p in cands if fnmatch.fnmatch(p.name.lower(), pat)]
        pool = matched or cands
        return max(pool, key=lambda p: (p.stat().st_mtime, p.stat().st_size))

    # 全选：收料厂区左侧 checkbox
    selected = False
    try:
        th = page.locator("xpath=//th[contains(normalize-space(),'收料厂区')]").first
        if th.count() > 0:
            # 同行/同表头第一列 checkbox
            cb = page.locator(
                "xpath=//th[contains(normalize-space(),'收料厂区')]/ancestor::tr[1]//input[@type='checkbox'] | "
                "//*[contains(@class,'el-table__header')]//th[1]//input[@type='checkbox'] | "
                "//*[contains(@class,'el-table__header')]//label[contains(@class,'el-checkbox')][1]"
            ).first
            if cb.count() > 0:
                cb.click(timeout=4000)
                selected = True
                logs.append("已点击表头全选（收料厂区左侧）")
    except Exception as exc:
        logs.append(f"全选定位异常：{exc}")
    if not selected:
        try:
            page.locator(".el-table__header input[type='checkbox'], .el-table__header .el-checkbox").first.click(
                timeout=4000
            )
            selected = True
            logs.append("已点击表头全选（兜底）")
        except Exception as exc:
            raise LookupError(f"无法全选表格：{exc}") from exc
    _sleep(0.35)

    # 工具栏「导出」
    if not _click_text(page, "导出", exact=True, timeout=6000):
        raise LookupError("找不到工具栏「导出」")
    logs.append("已点击「导出」")
    _sleep(0.35)

    if not _click_text(page, "导出所选数据", exact=False, timeout=6000):
        raise LookupError("找不到「导出所选数据」")
    logs.append("已点击「导出所选数据」")
    _sleep(0.5)

    before = _snapshot()
    # 弹窗右下角「导出」
    exported = False
    for sel in (
        "xpath=//*[contains(@class,'dialog') or contains(@class,'el-dialog')]//button[normalize-space()='导出']",
        "xpath=//button[normalize-space()='导出']",
        "button:has-text('导出')",
    ):
        try:
            loc = page.locator(sel)
            # 取最后一个可见（弹窗按钮）
            count = loc.count()
            for i in range(count - 1, -1, -1):
                item = loc.nth(i)
                if item.is_visible(timeout=500):
                    item.click(timeout=5000)
                    exported = True
                    logs.append(f"已点弹窗「导出」（{sel}#{i}）")
                    break
            if exported:
                break
        except Exception:
            continue
    if not exported:
        raise LookupError("导出弹窗中找不到「导出」按钮")

    deadline = time.time() + max(20.0, float(timeout))
    stable = None
    hits = 0
    while time.time() < deadline:
        hit = _pick_new(before)
        if hit is not None:
            size = hit.stat().st_size
            if hit == stable and size > 0:
                hits += 1
                if hits >= 2:
                    logs.append(f"已捕获下载：{hit} ({size} bytes)")
                    return {
                        "success": True,
                        "path": str(hit.resolve()),
                        "filename": hit.name,
                        "logs": logs,
                    }
            else:
                stable = hit
                hits = 0
        _sleep(0.5)
    raise TimeoutError(f"点击导出后未在目录发现新文件；logs={logs}")
