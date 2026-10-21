"""FLUX WMS（新）材料库存导出：页面操作实现（由 playwright_driver 包装调用）。"""
from __future__ import annotations

import fnmatch
import re
import time
from datetime import datetime
from pathlib import Path
from typing import Any, Callable


FLUX_URL = "https://wms.apps.innolight.com:18888/?culture=zh&ssoclient=WMS"
PORTAL_APP_TEXT = "WMS(新)"
DEFAULT_PLANTS = ("1000", "2000", "5000", "5001")
MAX_WAIT = 2.0


def _now() -> str:
    return datetime.now().strftime("%H:%M:%S")


def _log(logs: list[str] | None, msg: str) -> None:
    line = f"[{_now()}] {msg}"
    if logs is not None:
        logs.append(line)


def _sleep(s: float = 0.25, logs: list[str] | None = None, why: str = "") -> None:
    sec = min(MAX_WAIT, max(0.05, float(s)))
    if why:
        _log(logs, f"短等待 {sec:.1f}s：{why}")
    time.sleep(sec)


def _visible_click(loc, timeout: float = 2000) -> None:
    loc.first.wait_for(state="visible", timeout=min(timeout, 2000))
    try:
        loc.first.click(timeout=min(timeout, 2000))
    except Exception:
        loc.first.click(timeout=min(timeout, 2000), force=True)


def _click_text(page, text: str, *, exact: bool = False, timeout: float = 2000) -> bool:
    """点击可见文本；跳过 dhxcombo 隐藏项，避免卡在 hidden option 上。"""
    needles = [text]
    if not exact:
        needles.append(text.replace("（", "(").replace("）", ")"))
        needles.append(text.replace("(", "（").replace(")", "）"))
    roots = [page]
    try:
        roots.extend(list(getattr(page, "frames", []) or []))
    except Exception:
        pass
    for needle in needles:
        for root in roots:
            try:
                loc = root.get_by_text(needle, exact=exact)
                total = min(int(loc.count() or 0), 24)
            except Exception:
                total = 0
            for i in range(total):
                item = loc.nth(i)
                try:
                    cls = (item.get_attribute("class") or "").lower()
                    title = (item.get_attribute("title") or "").lower()
                except Exception:
                    cls, title = "", ""
                # 未展开的功能检索下拉项常被判定 hidden，普通菜单点击应跳过
                if "dhxcombo_option" in cls or "dhxcombo_option" in title:
                    continue
                try:
                    if item.is_visible(timeout=250):
                        try:
                            item.scroll_into_view_if_needed(timeout=800)
                        except Exception:
                            pass
                        try:
                            item.click(timeout=min(timeout, 2000))
                        except Exception:
                            item.click(timeout=min(timeout, 2000), force=True)
                        return True
                except Exception:
                    continue
            # xpath 兜底：只取前几个可见节点，避免 count 全树
            try:
                xp = root.locator(
                    f"xpath=(//*[contains(normalize-space(),'{needle}') and not(contains(@class,'dhxcombo_option'))])[position()<=12]"
                )
                n = min(int(xp.count() or 0), 12)
                for i in range(n):
                    item = xp.nth(i)
                    try:
                        if not item.is_visible(timeout=250):
                            continue
                        item.click(timeout=min(timeout, 2000))
                        return True
                    except Exception:
                        try:
                            item.click(timeout=min(timeout, 2000), force=True)
                            return True
                        except Exception:
                            continue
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


def _is_pmc_inv_page(page, *, require_url: bool = False) -> bool:
    """材料库存查询(新-PMC)。require_url=True 时仅认路由，避免 SPA 残留 DOM 误判。"""
    try:
        url = (page.url or "").lower()
    except Exception:
        url = ""
    if "c0104_asn_invpmc" in url:
        return True
    if require_url:
        return False
    blob = _page_blob(page)
    if "当前厂区" in blob and "查询条件" in blob and "收料厂区" in blob and (
        "材料库存" in blob or "C0104" in blob
    ):
        return True
    return False


def _click_dhxcombo_option(page, text: str, logs: list[str] | None = None) -> bool:
    """功能检索下拉：选项常是 hidden，需 force 点 title/文本。"""
    needles = [text, text.replace("（", "(").replace("）", ")"), text.replace("(", "（").replace(")", "）")]
    for needle in needles:
        for sel in (
            f"xpath=//*[contains(@class,'dhxcombo_option') and contains(normalize-space(),'{needle}')]",
            f"xpath=//*[@title and contains(@title,'{needle}')]",
            f"css=.dhxcombo_option_text[title*='{needle}']",
        ):
            try:
                loc = page.locator(sel)
                n = min(int(loc.count() or 0), 8)
                for i in range(n):
                    item = loc.nth(i)
                    try:
                        item.click(timeout=1500, force=True)
                        _log(logs, f"已强制点击检索项：{needle}")
                        return True
                    except Exception:
                        continue
            except Exception:
                continue
    return False


def _open_pmc_via_hash(page, logs: list[str] | None = None) -> bool:
    """直开材料库存查询路由（任意页都可 goto 完整 URL）。"""
    target = "https://wms.apps.innolight.com:18888/wms_workplace#/C0104_ASN_INVPMC"
    _log(logs, "直开材料库存查询路由：#/C0104_ASN_INVPMC")
    try:
        page.goto(target, wait_until="domcontentloaded", timeout=25000)
    except Exception as exc:
        _log(logs, f"goto 异常，改 hash：{exc}")
        try:
            page.evaluate("() => { location.hash = '#/C0104_ASN_INVPMC'; }")
        except Exception:
            return False
    _sleep(MAX_WAIT, logs, "直开后等页面")
    ok = _is_pmc_inv_page(page)
    if not ok:
        # 登录页也会带 hash，再认一次正文
        blob = _page_blob(page)
        _log(logs, f"直开后未确认查询页 url={getattr(page, 'url', '')} blob={blob[:80]!r}")
    return ok


def _is_flux_url(url: str) -> bool:
    u = (url or "").lower()
    return "wms.apps.innolight.com" in u or "ssoclient=wms" in u


def _score_flux_tab(url: str) -> int:
    """工作台/查询页优先；登录页也可复用（分低但不丢弃）。"""
    u = (url or "").lower()
    if not _is_flux_url(u):
        return -10_000
    score = 10
    if "c0104_asn_invpmc" in u and "login" not in u and "logincenter" not in u:
        score += 200
    if "wms_workplace" in u and "login" not in u and "logincenter" not in u:
        score += 120
    if "logincenter" in u or "/wmslogin" in u:
        score += 30  # 登录页可复用，但低于已登录工作台
    return score


def _pick_flux_tab(page) -> Any | None:
    try:
        pages = list(page.context.pages)
    except Exception:
        return None
    best = None
    best_score = -10_000
    for cand in pages:
        try:
            url = cand.url or ""
        except Exception:
            continue
        sc = _score_flux_tab(url)
        if sc > best_score:
            best_score = sc
            best = cand
    return best if best_score > -10_000 else None


def _close_other_flux_tabs(keep_page, logs: list[str] | None = None) -> int:
    """只保留一个 FLUX 标签，关掉其余登录/工作台页。"""
    if keep_page is None:
        return 0
    try:
        pages = list(keep_page.context.pages)
    except Exception:
        return 0
    closed = 0
    for cand in pages:
        if cand is keep_page:
            continue
        try:
            url = cand.url or ""
        except Exception:
            continue
        if not _is_flux_url(url):
            continue
        try:
            cand.close()
            closed += 1
        except Exception:
            continue
    if closed:
        _log(logs, f"已关闭多余 FLUX 标签 {closed} 个（只保留 1 个）")
    return closed


def open_wms_new_or_direct(page, logs: list[str] | None = None) -> dict[str, Any]:
    logs = logs if logs is not None else []
    origin = page
    try:
        before = set(page.context.pages)
    except Exception:
        before = {page}

    # 只要已有任意 FLUX 标签（含登录页）就复用，绝不因「不是工作台」再点门户开新标签
    best_existing = _pick_flux_tab(page)
    if best_existing is not None:
        _close_other_flux_tabs(best_existing, logs)
        try:
            best_existing.bring_to_front()
        except Exception:
            pass
        _log(logs, f"已有 FLUX 标签，复用并只保留一个：{best_existing.url}")
        return {
            "success": True,
            "method": "reuse_tab",
            "url": best_existing.url,
            "page": best_existing,
            "logs": logs,
        }

    _log(logs, "尝试点击门户「WMS(新)」")
    clicked = _click_text(page, PORTAL_APP_TEXT, exact=False, timeout=5000)
    if clicked:
        _log(logs, "已点击「WMS(新)」，轮询新标签（每≤2s）")
        deadline = time.time() + 12.0
        round_i = 0
        while time.time() < deadline:
            round_i += 1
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
                if _is_flux_url(url):
                    _close_other_flux_tabs(cand, logs)
                    try:
                        cand.bring_to_front()
                    except Exception:
                        pass
                    _log(logs, f"已切到 FLUX 标签并去重：{cand.url}")
                    return {"success": True, "method": "portal_click", "url": cand.url, "page": cand, "logs": logs}
            # 门户有时不新开标签，而是刷新已有 FLUX 页
            reused = _pick_flux_tab(page)
            if reused is not None:
                _close_other_flux_tabs(reused, logs)
                try:
                    reused.bring_to_front()
                except Exception:
                    pass
                _log(logs, f"门户未新开标签，复用已有 FLUX：{reused.url}")
                return {"success": True, "method": "portal_reuse", "url": reused.url, "page": reused, "logs": logs}
            _sleep(MAX_WAIT, logs, f"等新标签 round={round_i}")

    _log(logs, "门户入口未开新页，改为直开 FLUX URL")
    target = _pick_flux_tab(page)
    if target is None:
        try:
            target = page.context.new_page()
            _log(logs, "已新建唯一 FLUX 标签页")
        except Exception:
            target = origin
            _log(logs, "无法新建标签，复用当前页")
    else:
        _log(logs, f"复用已有 FLUX 标签直开：{target.url}")
    target.goto(FLUX_URL, wait_until="domcontentloaded", timeout=45000)
    _close_other_flux_tabs(target, logs)
    try:
        target.bring_to_front()
    except Exception:
        pass
    _log(logs, f"已直开（单标签）：{target.url}")
    return {"success": True, "method": "direct_url", "url": target.url, "page": target, "logs": logs}


def flux_login(page, username: str, password: str, logs: list[str] | None = None) -> dict[str, Any]:
    logs = logs if logs is not None else []
    user = (username or "").strip()
    pwd = password or ""
    if not user or not pwd:
        raise ValueError("FLUX 用户名/密码不能为空")

    blob = _page_blob(page)
    if "功能检索" in blob or "PMC操作" in blob or "材料库存查询" in blob:
        _log(logs, "已在 FLUX 系统内，跳过登录")
        return {"success": True, "skipped": True, "logs": logs}

    _log(logs, f"开始填写登录：用户={user}")
    filled_user = False
    filled_pwd = False
    for sel in (
        "input[placeholder*='用户编号']",
        "input[placeholder*='用户']",
        "xpath=//input[contains(@placeholder,'用户')]",
        "input[type='text']",
    ):
        try:
            loc = page.locator(sel).first
            if loc.count() > 0 and loc.is_visible(timeout=800):
                loc.click(timeout=2000)
                loc.fill(user, timeout=3000)
                filled_user = True
                _log(logs, f"已填用户编号（{sel}）")
                break
        except Exception:
            continue
    for sel in (
        "input[placeholder*='用户密码']",
        "input[placeholder*='密码']",
        "input[type='password']",
    ):
        try:
            loc = page.locator(sel).first
            if loc.count() > 0 and loc.is_visible(timeout=800):
                loc.click(timeout=2000)
                loc.fill(pwd, timeout=3000)
                filled_pwd = True
                _log(logs, "已填密码（掩码）")
                break
        except Exception:
            continue
    if not filled_user or not filled_pwd:
        raise LookupError(f"FLUX 登录框未找到 user={filled_user} pwd={filled_pwd}")

    _log(logs, "点击「进入系统」")
    if not _click_text(page, "进入系统", exact=True, timeout=8000):
        page.locator("button:has-text('进入系统'), .el-button:has-text('进入系统')").first.click(timeout=5000)
    _log(logs, "已点击「进入系统」")
    _sleep(MAX_WAIT, logs, "进入系统后等界面")

    blob = _page_blob(page)
    if "强制登录" in blob or "其他终端登录" in blob or "未正常退出" in blob:
        _log(logs, "检测到强制登录弹窗")
        if _click_text(page, "强制登录", exact=True, timeout=2000):
            _log(logs, "已点击「强制登录」")
            _sleep(MAX_WAIT, logs, "强制登录后")

    _log(logs, "检查「选择仓库」弹窗")
    deadline = time.time() + 10.0
    round_i = 0
    while time.time() < deadline:
        round_i += 1
        blob = _page_blob(page)
        if "选择仓库" in blob or "可用业务仓库" in blob:
            _log(logs, "出现选择仓库，点击确认")
            if _click_text(page, "确认", exact=True, timeout=2000):
                _log(logs, "已确认仓库")
                _sleep(MAX_WAIT, logs, "确认仓库后")
                break
        if "功能检索" in blob or ("FLUX WMS" in blob and "进入系统" not in blob):
            _log(logs, "已进入系统主界面")
            break
        _sleep(MAX_WAIT, logs, f"等仓库/主界面 round={round_i}")

    _flux_dismiss_current_module_dialog(page, logs)
    _log(logs, f"登录完成 url={page.url}")
    return {"success": True, "url": page.url, "logs": logs}


def flux_open_pmc_material_query(page, logs: list[str] | None = None) -> dict[str, Any]:
    logs = logs if logs is not None else []
    _flux_dismiss_current_module_dialog(page, logs)
    if _is_pmc_inv_page(page, require_url=True):
        _log(logs, f"已在材料库存查询页，跳过菜单 url={page.url}")
        return {"success": True, "already": True, "logs": logs, "url": page.url}

    _log(logs, "准备打开「材料库存查询(新-PMC)」")
    # 1) 功能检索（dhxcombo）：填关键字后 force 点隐藏选项
    try:
        search = None
        for sel in (
            "input[placeholder*='功能检索']",
            "xpath=//input[contains(@placeholder,'功能检索')]",
            "xpath=//*[contains(normalize-space(),'功能检索')]/following::input[1]",
        ):
            try:
                loc = page.locator(sel).first
                if loc.count() > 0 and loc.is_visible(timeout=400):
                    search = loc
                    break
            except Exception:
                continue
        if search is not None:
            _log(logs, "使用功能检索：材料库存查询")
            search.click(timeout=2000)
            try:
                search.fill("")
            except Exception:
                pass
            search.fill("材料库存查询")
            _sleep(0.5, logs, "等检索下拉")
            if _click_dhxcombo_option(page, "材料库存查询(新-PMC)", logs) or _click_dhxcombo_option(
                page, "C0104_ASN_INVPMC", logs
            ):
                _sleep(MAX_WAIT, logs, "检索打开后")
                if _is_pmc_inv_page(page):
                    _log(logs, "已打开材料库存查询(新-PMC)（功能检索）")
                    return {"success": True, "method": "dhxcombo_search", "logs": logs, "url": page.url}
            _log(logs, "功能检索未命中可见项，继续菜单路径")
    except Exception as exc:
        _log(logs, f"功能检索异常：{exc}")

    # 2) 左上角菜单 → PMC操作 → 二级菜单（只点可见节点）
    _log(logs, "点击左上角菜单符号")
    opened = False
    for sel in (
        "xpath=//*[contains(@class,'hamburger')]/descendant-or-self::*[self::i or self::button or self::span][1]",
        "css=header .hamburger, .navbar .hamburger",
        "xpath=//header//*[name()='svg' or name()='i'][1]",
    ):
        try:
            loc = page.locator(sel).first
            if loc.count() > 0 and loc.is_visible(timeout=400):
                loc.click(timeout=2000)
                opened = True
                _log(logs, f"已点菜单图标（{sel}）")
                break
        except Exception:
            continue
    if not opened:
        page.mouse.click(96, 28)
        _log(logs, "已点菜单图标（坐标兜底 96,28）")
    _sleep(0.35, logs, "菜单展开")

    _log(logs, "点击一级菜单「PMC操作」")
    if _click_text(page, "PMC操作", exact=False, timeout=2000):
        _sleep(0.35, logs, "展开二级菜单")
    else:
        _log(logs, "未点到「PMC操作」，仍尝试点二级菜单")

    _log(logs, "点击「材料库存查询(新-PMC)」")
    menu_ok = (
        _click_text(page, "材料库存查询(新-PMC)", exact=False, timeout=2000)
        or _click_text(page, "材料库存查询（新-PMC）", exact=False, timeout=2000)
    )
    if menu_ok:
        _sleep(MAX_WAIT, logs, "菜单打开后")
        _flux_dismiss_current_module_dialog(page, logs)
        if _is_pmc_inv_page(page):
            _log(logs, "已进入材料库存查询页（菜单）")
            return {"success": True, "method": "menu", "logs": logs, "url": page.url}
        _log(logs, "菜单已点但页面特征未确认，尝试直开路由")
    else:
        _log(logs, "菜单点击失败，尝试直开路由")

    # 3) 路由直开兜底
    if _open_pmc_via_hash(page, logs):
        _flux_dismiss_current_module_dialog(page, logs)
        _log(logs, "已直开材料库存查询页")
        return {"success": True, "method": "hash", "logs": logs, "url": page.url}

    raise LookupError("无法打开「材料库存查询(新-PMC)」：检索/菜单/直开均失败")


def _shot_dir() -> Path:
    """截图目录跟随 executor 暂存目录，Ubuntu / Windows 都能写。"""
    try:
        from config.settings import settings

        base = Path(getattr(settings, "staging_dir", "") or "")
        if str(base).strip():
            return base / "flux-shots"
    except Exception:
        pass
    return Path(__file__).resolve().parents[2] / "data" / "staging" / "flux-shots"


def _save_page_shot(page, tag: str, logs: list[str] | None = None) -> str | None:
    """失败现场：保存 Playwright 标签截图，返回路径。"""
    try:
        shot_dir = _shot_dir()
        shot_dir.mkdir(parents=True, exist_ok=True)
        name = f"plant_{tag}_{datetime.now().strftime('%H%M%S')}.png"
        path = shot_dir / name
        page.screenshot(path=str(path), full_page=False)
        _log(logs, f"已保存厂区勾选截图：{path}")
        return str(path)
    except Exception as exc:
        _log(logs, f"保存截图失败：{exc}")
        return None


def _save_wait_shot(page, logs: list[str] | None = None) -> str | None:
    """第8步等待：每轮覆盖同一张最新截图，只观察不操作页面。"""
    try:
        shot_dir = _shot_dir()
        shot_dir.mkdir(parents=True, exist_ok=True)
        path = shot_dir / "wait_latest.png"
        page.screenshot(path=str(path), full_page=False)
        _log(logs, f"等待轮询截图：{path}")
        return str(path)
    except Exception as exc:
        _log(logs, f"等待截图失败：{exc}")
        return None


def _display_set(display: str) -> set[str]:
    return {p.strip() for p in str(display or "").split(",") if p.strip()}


def flux_select_plants_and_query(
    page,
    plants: list[str] | None = None,
    logs: list[str] | None = None,
) -> dict[str, Any]:
    """当前厂区多选：目标显示值必须是 1000,2000,5000,5001（顺序可不同，集合必须一致）。

    失败时自动截图，并最多重试 3 轮（重开下拉 / 再勾 / 模糊补勾）。
    """
    logs = logs if logs is not None else []
    wanted = [str(p).strip() for p in (plants or list(DEFAULT_PLANTS)) if str(p).strip()]
    wanted_set = set(wanted)
    _flux_dismiss_current_module_dialog(page, logs)
    _log(logs, f"打开查询条件下「当前厂区」多选，目标：{','.join(wanted)}")

    js_tick = (Path(__file__).with_name("_flux_plant_select.js")).read_text(encoding="utf-8")
    last_error = ""
    shot_path: str | None = None

    def _checked_codes_in_dropdown() -> list[str]:
        try:
            return list(
                page.evaluate(
                    """() => {
                      const norm = (s) => String(s || '').replace(/\\s+/g, ' ').trim();
                      const out = [];
                      for (const opt of document.querySelectorAll('.dhxcombo_option')) {
                        const box = opt.querySelector('.dhxcombo_checkbox');
                        if (!box || !/\\bdhxcombo_chbx_1\\b/.test(box.className || '')) continue;
                        const tEl = opt.querySelector('.dhxcombo_option_text') || opt;
                        const t = norm(tEl.innerText || tEl.textContent || tEl.getAttribute('title') || '');
                        if (/^\\d{3,}$/.test(t) && !out.includes(t)) out.push(t);
                      }
                      return out;
                    }"""
                )
                or []
            )
        except Exception:
            return []

    def _combo_display() -> str:
        checked = _checked_codes_in_dropdown()
        if checked:
            # 按目标顺序输出，便于和用户期望的 1000,2000,5000,5001 对齐
            ordered = [c for c in wanted if c in checked]
            extra = [c for c in checked if c not in wanted_set]
            return ",".join(ordered + extra)
        try:
            return str(
                page.evaluate(
                    """() => {
                      const combos = Array.from(document.querySelectorAll('[class*=\"dhxcombo\"]'));
                      for (const combo of combos) {
                        const r = combo.getBoundingClientRect();
                        if (r.x > 480 || r.width < 40) continue;
                        for (const inp of combo.querySelectorAll('input')) {
                          const v = (inp.value || '').trim();
                          if (/^\\d{3,}(,\\d{3,})*$/.test(v)) return v;
                        }
                      }
                      return '';
                    }"""
                )
                or ""
            ).strip()
        except Exception:
            return ""

    def _open_dropdown() -> bool:
        try:
            page.keyboard.press("Escape")
        except Exception:
            pass
        _sleep(0.15)
        open_info: dict[str, Any] = {"ok": False}
        try:
            combos = page.locator("css=[class*='dhxcombo_material']")
            n = min(int(combos.count() or 0), 8)
            if n == 0:
                combos = page.locator("css=[class*='dhxcombo']")
                n = min(int(combos.count() or 0), 8)
            for i in range(n):
                loc = combos.nth(i)
                try:
                    box = loc.bounding_box(timeout=400)
                except Exception:
                    continue
                if not box or box["x"] > 480 or box["width"] < 50 or box["height"] < 10:
                    continue
                try:
                    loc.click(timeout=1200, force=True)
                except Exception as exc:
                    _log(logs, f"点 dhxcombo#{i} 失败：{str(exc)[:60]}")
                    continue
                open_info = {"ok": True, "how": f"dhxcombo#{i}"}
                _log(logs, f"已点击左侧厂区控件 #{i} x={box['x']:.0f} w={box['width']:.0f}")
                break
        except Exception as exc:
            _log(logs, f"扫描 dhxcombo 失败：{exc}")

        if not open_info.get("ok"):
            try:
                loc = page.get_by_text("当前厂区", exact=True)
                n = min(int(loc.count() or 0), 6)
                for i in range(n):
                    item = loc.nth(i)
                    try:
                        if not item.is_visible(timeout=250):
                            continue
                    except Exception:
                        continue
                    box = item.bounding_box()
                    if not box or box["x"] > 420:
                        continue
                    x = box["x"] + max(box["width"], 40) / 2
                    y = box["y"] + box["height"] + 18
                    page.mouse.click(x, y)
                    open_info = {"ok": True, "how": f"text_below#{i}"}
                    _log(logs, f"坐标点击当前厂区下方 ({x:.0f},{y:.0f})")
                    break
            except Exception as exc:
                _log(logs, f"文字定位打开失败：{exc}")

        if not open_info.get("ok"):
            return False
        _log(logs, f"已打开当前厂区 how={open_info.get('how')}")
        _sleep(0.25, logs, "下拉展开")
        try:
            has_fuzzy = bool(
                page.evaluate(
                    """() => !!Array.from(document.querySelectorAll('input')).find(i =>
                      (i.getAttribute('placeholder') || '').includes('模糊')
                    )"""
                )
            )
            if not has_fuzzy:
                page.locator("css=[class*='dhxcombo_material']").first.click(timeout=800, force=True)
                _sleep(0.2, logs, "二次展开下拉")
        except Exception:
            pass
        return True

    def _tick_once() -> tuple[list[str], str]:
        before = _combo_display()
        _log(logs, f"勾选前显示/已勾：{before or '空'}")
        try:
            page.evaluate(
                """() => {
                  const fuzzy = Array.from(document.querySelectorAll('input')).find(i =>
                    (i.getAttribute('placeholder') || '').includes('模糊')
                  );
                  if (!fuzzy) return;
                  fuzzy.value = '';
                  fuzzy.dispatchEvent(new Event('input', { bubbles: true }));
                }"""
            )
        except Exception:
            pass

        tick = page.evaluate(js_tick, wanted)
        _log(
            logs,
            f"勾选脚本：{tick.get('debug')} ok={tick.get('ok')} fail={tick.get('fail')} checked={tick.get('checked')}",
        )
        checked_now = _checked_codes_in_dropdown()
        if not checked_now and tick.get("checked"):
            checked_now = [str(x) for x in (tick.get("checked") or [])]
        missing_now = [c for c in wanted if c not in checked_now]

        if missing_now:
            _log(logs, f"仍缺 {missing_now}，补点 dhxcombo_checkbox")
            try:
                page.evaluate(
                    """(codes) => {
                      const want = new Set((codes || []).map(String));
                      const norm = (s) => String(s || '').replace(/\\s+/g, ' ').trim();
                      for (const opt of document.querySelectorAll('.dhxcombo_option')) {
                        const tEl = opt.querySelector('.dhxcombo_option_text') || opt;
                        const t = norm(tEl.innerText || tEl.textContent || '');
                        if (!want.has(t)) continue;
                        const box = opt.querySelector('.dhxcombo_checkbox');
                        const on = box && /\\bdhxcombo_chbx_1\\b/.test(box.className || '');
                        if (!on) (box || tEl || opt).click();
                      }
                    }""",
                    missing_now,
                )
            except Exception as exc:
                _log(logs, f"补勾失败：{exc}")
            checked_now = _checked_codes_in_dropdown()
            missing_now = [c for c in wanted if c not in checked_now]

        if missing_now:
            for code in list(missing_now):
                try:
                    page.evaluate(
                        """(code) => {
                          const fuzzy = Array.from(document.querySelectorAll('input')).find(i =>
                            (i.getAttribute('placeholder') || '').includes('模糊')
                          );
                          if (fuzzy) {
                            fuzzy.value = '';
                            fuzzy.dispatchEvent(new Event('input', { bubbles: true }));
                            fuzzy.value = code;
                            fuzzy.dispatchEvent(new Event('input', { bubbles: true }));
                          }
                          const norm = (s) => String(s || '').replace(/\\s+/g, ' ').trim();
                          for (const opt of document.querySelectorAll('.dhxcombo_option')) {
                            const tEl = opt.querySelector('.dhxcombo_option_text') || opt;
                            const t = norm(tEl.innerText || tEl.textContent || '');
                            if (t !== code) continue;
                            const box = opt.querySelector('.dhxcombo_checkbox');
                            const on = box && /\\bdhxcombo_chbx_1\\b/.test(box.className || '');
                            if (!on) (box || tEl).click();
                            break;
                          }
                          if (fuzzy) {
                            fuzzy.value = '';
                            fuzzy.dispatchEvent(new Event('input', { bubbles: true }));
                          }
                        }""",
                        code,
                    )
                    _sleep(0.12)
                    _log(logs, f"模糊补勾 {code}")
                except Exception as exc:
                    _log(logs, f"模糊补勾 {code} 失败：{exc}")
            checked_now = _checked_codes_in_dropdown()

        display = _combo_display()
        return checked_now, display

    for attempt in range(1, 4):
        _log(logs, f"厂区勾选第 {attempt}/3 轮")
        if not _open_dropdown():
            last_error = "打不开查询条件下「当前厂区」下拉"
            shot_path = _save_page_shot(page, f"open_fail_r{attempt}", logs)
            continue

        checked_now, display = _tick_once()
        checked_set = set(checked_now)
        _log(
            logs,
            f"第{attempt}轮结果：已勾={','.join(checked_now) or '无'} 显示={display or '空'}",
        )

        if wanted_set.issubset(checked_set):
            selected = [c for c in wanted if c in checked_set]
            # 若仍有噪音勾选，再清一次
            noise = [c for c in checked_set if c not in wanted_set]
            if noise:
                _log(logs, f"去掉多余勾选：{','.join(noise)}")
                try:
                    page.evaluate(js_tick, wanted)  # 脚本末尾会 uncheck noise
                except Exception:
                    pass
                checked_now = _checked_codes_in_dropdown()
                selected = [c for c in wanted if c in checked_now]
                if set(selected) != wanted_set:
                    last_error = (
                        f"清噪后仍不齐：已勾={','.join(checked_now) or '无'}；目标={','.join(wanted)}"
                    )
                    shot_path = _save_page_shot(page, f"noise_fail_r{attempt}", logs)
                    _log(logs, last_error)
                    continue

            try:
                page.keyboard.press("Escape")
            except Exception:
                pass
            _sleep(0.2, logs, "收起下拉")
            final_display = _combo_display()
            # 收起后以输入框为准；若空则用 selected
            if not final_display:
                final_display = ",".join(selected)
            disp_set = _display_set(final_display)
            if not wanted_set.issubset(disp_set):
                last_error = (
                    f"收起后显示值不对：{final_display or '空'}；目标={','.join(wanted)}"
                )
                shot_path = _save_page_shot(page, f"display_fail_r{attempt}", logs)
                _log(logs, last_error)
                continue

            # 规范显示为用户期望顺序
            final_display = ",".join(selected)
            _log(logs, f"勾选后显示值：{final_display}")

            _log(logs, "点击「查询」")
            clicked_query = False
            for sel in (
                "xpath=(//*[normalize-space()='查询条件']/following::button[normalize-space()='查询'])[1]",
                "xpath=//button[normalize-space()='查询']",
                "button:has-text('查询')",
            ):
                try:
                    loc = page.locator(sel).first
                    if loc.count() > 0 and loc.is_visible(timeout=400):
                        loc.click(timeout=2000)
                        clicked_query = True
                        break
                except Exception:
                    continue
            if not clicked_query and not _click_text(page, "查询", exact=True, timeout=2000):
                last_error = "找不到「查询」按钮"
                shot_path = _save_page_shot(page, f"query_fail_r{attempt}", logs)
                continue

            _log(logs, f"已发起查询（已勾 {final_display}）")
            return {
                "success": True,
                "plants": wanted,
                "selected": selected,
                "missing": [],
                "display": final_display,
                "logs": logs,
                "attempts": attempt,
            }

        missing = [c for c in wanted if c not in checked_set]
        last_error = (
            f"当前厂区未勾全：缺 {','.join(missing)}；已勾={','.join(checked_now) or '无'}；"
            f"显示={display or '空'}；目标={','.join(wanted)}"
        )
        shot_path = _save_page_shot(page, f"tick_fail_r{attempt}", logs)
        _log(logs, last_error)

    if shot_path:
        _log(logs, f"最终失败截图：{shot_path}")
    raise LookupError(last_error or "当前厂区勾选失败")



def _flux_loading_state(page) -> dict[str, Any]:
    """识别加载态（近义即可）：加载中 / 请稍等 / Loading；只认可见遮罩或表格区文案。"""
    try:
        return dict(
            page.evaluate(
                """() => {
                  const out = {loading: false, reason: '', text: ''};
                  const vis = (el) => {
                    if (!el || !el.getBoundingClientRect) return false;
                    const r = el.getBoundingClientRect();
                    if (r.width < 2 || r.height < 2) return false;
                    const st = window.getComputedStyle(el);
                    return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
                  };
                  const looksLoad = (s) => {
                    const t = String(s || '');
                    return /数据加载中|加载中|请稍等|正在加载|Loading|loading\\.\\.\\./i.test(t);
                  };
                  // 1) loading 遮罩 / spinner（表格区域优先）
                  const masks = document.querySelectorAll(
                    '.el-loading-mask, .el-loading-spinner, .el-loading-text, [class*=\"el-loading\"], [class*=\"loading\"]'
                  );
                  for (const m of masks) {
                    if (!vis(m)) continue;
                    const r = m.getBoundingClientRect();
                    // 偏主内容区（避开左侧查询栏窄条）
                    if (r.x < 80 && r.width < 120) continue;
                    const t = ((m.innerText || '') + '').trim();
                    out.loading = true;
                    out.reason = 'mask';
                    out.text = (t || 'loading-mask').slice(0, 40);
                    return out;
                  }
                  // 2) 表格/主区域可见近义「加载中」
                  const zones = document.querySelectorAll(
                    '.el-table, [class*=\"table\"], [class*=\"grid\"], [class*=\"list\"], main, .main'
                  );
                  for (const z of zones) {
                    if (!vis(z)) continue;
                    const t = (z.innerText || '').slice(0, 800);
                    if (looksLoad(t)) {
                      out.loading = true;
                      out.reason = 'zone';
                      out.text = (t.match(/数据加载中[^\\n]{0,12}|加载中[^\\n]{0,8}|请稍等|Loading/i) || ['加载中'])[0];
                      return out;
                    }
                  }
                  return out;
                }"""
            )
            or {"loading": False}
        )
    except Exception as exc:
        return {"loading": False, "reason": "check_error", "text": str(exc)[:80]}


def _flux_dismiss_current_module_dialog(page, logs: list[str] | None = None) -> bool:
    """「信息」弹窗「确认是否当前模块?」必须点「取消」，点确认会打断查询加载。"""
    try:
        hit = page.evaluate(
            """() => {
              const vis = (el) => {
                if (!el || !el.getBoundingClientRect) return false;
                const r = el.getBoundingClientRect();
                if (r.width < 2 || r.height < 2) return false;
                const st = window.getComputedStyle(el);
                return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
              };
              const txt = (el) => String((el && (el.innerText || el.textContent)) || '').replace(/\\s+/g, '');
              const isModuleAsk = (s) => /当前模块|是否当前模块/.test(s) && !/查询超时|请求超时/.test(s);
              const isCancel = (s) => /^(取消|Cancel|否)$/i.test(String(s || '').replace(/\\s+/g, ''));
              let dialog = null;
              for (const el of document.querySelectorAll(
                '.el-message-box, .el-dialog, [class*=\"message-box\"], [class*=\"dialog\"], [role=\"dialog\"]'
              )) {
                if (!vis(el)) continue;
                if (isModuleAsk(txt(el))) { dialog = el; break; }
              }
              if (!dialog) return {ok:false, reason:'no_module_dialog'};
              let btn = null;
              for (const b of dialog.querySelectorAll('button, .el-button, a, span')) {
                if (!vis(b)) continue;
                if (isCancel(b.innerText || b.textContent || '')) { btn = b; break; }
              }
              if (!btn) return {ok:false, reason:'no_cancel'};
              btn.click();
              return {ok:true, clicked:'cancel', text: txt(dialog).slice(0, 40)};
            }"""
        )
    except Exception as exc:
        _log(logs, f"检查「当前模块」弹窗异常：{exc}")
        return False

    if not (hit or {}).get("ok"):
        return False
    _log(logs, f"检测到「确认是否当前模块」弹窗，已点取消（{hit.get('text') or ''}）")
    _sleep(0.2, logs, "关闭当前模块弹窗")
    return True


def _flux_handle_query_timeout(page, logs: list[str] | None = None) -> bool:
    """图1：超时弹窗（近义：查询超时/超时/timeout）→ 确认/确定 → 再查。"""
    try:
        hit = page.evaluate(
            """() => {
              const vis = (el) => {
                if (!el || !el.getBoundingClientRect) return false;
                const r = el.getBoundingClientRect();
                if (r.width < 2 || r.height < 2) return false;
                const st = window.getComputedStyle(el);
                return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
              };
              const isTimeout = (s) => /查询超时|请求超时|超时|timeout/i.test(String(s || ''));
              const isConfirm = (s) => {
                const t = String(s || '').replace(/\\s+/g, '');
                return /^(确认|确定|知道了|关闭|OK|Ok|Yes)$/i.test(t) || t === '确认' || t === '确定';
              };
              let dialog = null;
              for (const el of document.querySelectorAll(
                '.el-message-box, .el-dialog, [class*=\"message-box\"], [class*=\"dialog\"], [role=\"dialog\"]'
              )) {
                if (!vis(el)) continue;
                if (isTimeout(el.innerText || el.textContent || '')) { dialog = el; break; }
              }
              if (!dialog) return {ok:false, reason:'no_timeout_dialog'};
              let btn = null;
              for (const b of dialog.querySelectorAll('button, .el-button, a, span')) {
                if (!vis(b)) continue;
                if (isConfirm(b.innerText || b.textContent || '')) { btn = b; break; }
              }
              if (!btn) return {ok:false, reason:'no_confirm'};
              btn.click();
              return {ok:true, clicked:'confirm'};
            }"""
        )
    except Exception as exc:
        _log(logs, f"检查查询超时弹窗异常：{exc}")
        return False

    if not (hit or {}).get("ok"):
        return False

    _log(logs, "检测到超时弹窗，已点确认")
    _sleep(0.35, logs, "关闭超时弹窗")

    clicked_query = False
    for sel in (
        "xpath=(//*[normalize-space()='查询条件']/following::button[normalize-space()='查询'])[1]",
        "xpath=//button[normalize-space()='查询']",
        "button:has-text('查询')",
        "button:has-text('搜索')",
    ):
        try:
            loc = page.locator(sel).first
            if loc.count() > 0 and loc.is_visible(timeout=400):
                loc.click(timeout=2000)
                clicked_query = True
                break
        except Exception:
            continue
    if not clicked_query:
        clicked_query = bool(_click_text(page, "查询", exact=True, timeout=2000)) or bool(
            _click_text(page, "搜索", exact=True, timeout=1500)
        )
    if clicked_query:
        _log(logs, "已重新点击查询，重置等待计时")
    else:
        _log(logs, "超时确认后未找到查询按钮，仍重置等待计时")
    return True


def flux_check_table_ready(
    page,
    logs: list[str] | None = None,
    *,
    interact: bool = True,
) -> dict[str, Any]:
    """第8步就绪：未在加载，且**表格底栏/分页区**出现近义「总数/总共/合计 N」(N>0)。

    只在底栏区域找，文案宽松近义匹配，不要求「总共 N 条」完全一致。
    interact=True 时才处理「查询超时」弹窗并重点查询；日常等待应少动页面。
    """
    logs = logs if logs is not None else []

    if interact:
        _flux_dismiss_current_module_dialog(page, logs)

    if interact and _flux_handle_query_timeout(page, logs):
        return {
            "success": True,
            "ready": False,
            "loading": True,
            "timeoutRetry": True,
            "logs": logs,
            "detail": "query_timeout_retried",
        }

    loading = _flux_loading_state(page)
    if loading.get("loading"):
        msg = f"仍在加载：{loading.get('text') or loading.get('reason') or '加载中'}"
        _log(logs, msg)
        return {"success": True, "ready": False, "loading": True, "logs": logs, "detail": msg}

    try:
        # 只扫底栏/分页区域；近义：总数/总共/合计/共/记录/条/Total
        total_info = page.evaluate(
            """() => {
              const vis = (el) => {
                if (!el || !el.getBoundingClientRect) return false;
                const r = el.getBoundingClientRect();
                if (r.width < 2 || r.height < 2) return false;
                const st = window.getComputedStyle(el);
                return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
              };
              const h = window.innerHeight || 800;
              const w = window.innerWidth || 1200;
              // 底栏区域：页面下半偏下（分页条通常在表格下方）
              const inFooterBand = (el) => {
                const r = el.getBoundingClientRect();
                return r.bottom > h * 0.55 && r.top < h + 40 && r.left < w * 0.95;
              };
              const roots = [];
              const push = (el) => {
                if (!el || !vis(el) || !inFooterBand(el)) return;
                if (!roots.includes(el)) roots.push(el);
              };
              document.querySelectorAll(
                '.el-pagination, [class*=\"pagination\"], [class*=\"pager\"], [class*=\"page-bar\"],'
                + '[class*=\"footer\"], [class*=\"status\"], [class*=\"toolbar\"], [class*=\"page\"]'
              ).forEach(push);
              // 表格容器下方的兄弟/父级短文案块
              document.querySelectorAll('.el-table, [class*=\"dhx_grid\"], [class*=\"grid\"]').forEach((tb) => {
                let p = tb.parentElement;
                for (let i = 0; i < 4 && p; i++) {
                  push(p);
                  p = p.parentElement;
                }
              });
              // 近义合计：兼容「已选 0 | 总数 271949 | 每页数 100」等底栏
              const patterns = [
                /(?:总数|总共|合计|共计)\\s*[:：|]?\\s*([\\d,]+)\\s*(?:条|记录|笔|行)?/i,
                /(?:^|[\\|\\s])共\\s*[:：]?\\s*([\\d,]+)\\s*(?:条|记录|笔|行)/i,
                /(?:total|records?)\\s*[:：]?\\s*([\\d,]+)/i,
                /([\\d,]+)\\s*(?:条记录|条数据|条|记录)/,
              ];
              let best = {ok:false, total:0, text:'', where:''};
              for (const root of roots) {
                const text = (root.innerText || root.textContent || '').replace(/\\u00a0/g, ' ');
                if (!text || text.length > 2000) continue;
                for (const re of patterns) {
                  const m = text.match(re);
                  if (!m) continue;
                  const n = parseInt(String(m[1]).replace(/,/g, ''), 10);
                  if (!Number.isFinite(n) || n <= 0) continue;
                  // 取更大的总数（避免「已选中 1」被当成总数）
                  if (n > best.total) {
                    best = {ok:true, total:n, text:m[0].trim().slice(0, 40), where:(root.className||'').toString().slice(0,40)};
                  }
                }
              }
              // 防误伤：若只命中很小的「已选中 N」而同区还有更大数，上面已取 max
              // 若唯一命中是已选中且很小，再扫一遍排除「已选」前缀
              if (best.ok && best.total < 10) {
                for (const root of roots) {
                  const text = (root.innerText || '').replace(/\\u00a0/g, ' ');
                  const m2 = text.match(/(?:总数|总共|合计)\\s*[:：]?\\s*([\\d,]+)/);
                  if (!m2) continue;
                  const n2 = parseInt(String(m2[1]).replace(/,/g, ''), 10);
                  if (Number.isFinite(n2) && n2 > best.total) {
                    best = {ok:true, total:n2, text:m2[0].trim(), where:'prefer-total'};
                  }
                }
              }
              return best;
            }"""
        )
        total_n = int((total_info or {}).get("total") or 0)
        total_text = str((total_info or {}).get("text") or "")
        if total_n > 0:
            _log(logs, f"数据已加载成功：{total_text or f'总数 {total_n}'}（底栏近义匹配）")
            return {
                "success": True,
                "ready": True,
                "loading": False,
                "total": total_n,
                "footer": total_text or f"总数 {total_n}",
                "logs": logs,
            }

        _log(logs, f"底栏尚未出数：{total_text or '未见总数/总共/合计等近义文案'}")
    except Exception as exc:
        _log(logs, f"检查表格异常：{exc}")
    return {"success": True, "ready": False, "loading": False, "logs": logs}


def flux_wait_table_ready(
    page,
    timeout: float = 2.0,
    logs: list[str] | None = None,
    on_progress: Callable[[str], None] | None = None,
) -> dict[str, Any]:
    """单次短轮询：最长≤2s，供上层循环调用并实时刷日志。"""
    logs = logs if logs is not None else []
    wait_s = min(MAX_WAIT, max(0.05, float(timeout)))
    _log(logs, f"轮询库存数据（本段最长 {wait_s:.1f}s）")
    if on_progress:
        on_progress(logs[-1])
    deadline = time.time() + wait_s
    while time.time() < deadline:
        checked = flux_check_table_ready(page, logs)
        if on_progress and logs:
            on_progress(logs[-1])
        if checked.get("ready"):
            return checked
        remain = deadline - time.time()
        if remain <= 0.05:
            break
        _sleep(min(MAX_WAIT, remain), logs, "数据未就绪")
        if on_progress and logs:
            on_progress(logs[-1])
    _log(logs, "本段轮询结束，数据尚未就绪")
    if on_progress:
        on_progress(logs[-1])
    return {"success": True, "ready": False, "logs": logs}


# 导出点击与轮询之间共享的目录快照
_export_before: dict[str, tuple[float, int]] | None = None


def _download_snapshot(download_dir: Path) -> dict[str, tuple[float, int]]:
    out: dict[str, tuple[float, int]] = {}
    for root in (download_dir, Path.home() / "Downloads"):
        if not root.is_dir():
            continue
        for p in root.iterdir():
            if not p.is_file() or p.name.endswith((".crdownload", ".tmp", ".partial")):
                continue
            try:
                st = p.stat()
                out[str(p.resolve()).lower()] = (st.st_mtime, st.st_size)
            except OSError:
                continue
    return out


def _pick_new_download(
    before: dict[str, tuple[float, int]],
    download_dir: Path,
    pattern: str = "*",
) -> Path | None:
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


def _flux_click_header_select_all(page, logs: list[str] | None = None) -> bool:
    """DHTMLX 表头第一列勾选格（收料厂区左侧），不是 el-table checkbox。"""
    try:
        hit = page.evaluate(
            """() => {
              const vis = (el) => {
                if (!el || !el.getBoundingClientRect) return false;
                const r = el.getBoundingClientRect();
                if (r.width < 4 || r.height < 4) return false;
                const st = window.getComputedStyle(el);
                return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
              };
              const isCheckish = (el) => {
                const tag = (el.tagName || '').toLowerCase();
                const cls = (el.className || '').toString().toLowerCase();
                const role = (el.getAttribute && (el.getAttribute('role') || '')) || '';
                if (tag === 'input' && (el.type || '').toLowerCase() === 'checkbox') return true;
                if (role === 'checkbox') return true;
                if (/chbx|checkbox|dhx_cell_chbx|dhxcombo_checkbox/.test(cls)) return true;
                return false;
              };
              const boxOf = (el) => {
                const r = el.getBoundingClientRect();
                return {x: r.x + r.width / 2, y: r.y + r.height / 2, w: r.width, h: r.height, cls: (el.className||'').toString().slice(0,60)};
              };

              // 1) 找含「收料厂区」的表头行，取其左侧第一个勾选格
              const all = Array.from(document.querySelectorAll('td, th, div, span, label'));
              let plantHdr = null;
              for (const el of all) {
                if (!vis(el)) continue;
                const t = (el.innerText || el.textContent || '').replace(/\\s+/g, '');
                if (t === '收料厂区' || t.startsWith('收料厂区') || t === '当前厂区' || t.startsWith('当前厂区')) {
                  plantHdr = el; break;
                }
              }
              if (plantHdr) {
                let row = plantHdr.parentElement;
                for (let i = 0; i < 4 && row; i++) {
                  const cands = Array.from(row.querySelectorAll('input[type=checkbox], [class*=chbx], [class*=checkbox], [role=checkbox]'));
                  const visCands = cands.filter(vis);
                  if (visCands.length) {
                    const first = visCands.sort((a,b) => a.getBoundingClientRect().left - b.getBoundingClientRect().left)[0];
                    first.click();
                    return {ok:true, how:'header-row', ...boxOf(first)};
                  }
                  row = row.parentElement;
                }
                // 收料厂区单元格左侧邻近格子
                const pr = plantHdr.getBoundingClientRect();
                let best = null;
                let bestDx = 80;
                for (const el of document.querySelectorAll('td, th, div, span')) {
                  if (!vis(el) || el === plantHdr) continue;
                  const r = el.getBoundingClientRect();
                  if (Math.abs(r.top - pr.top) > 18) continue;
                  if (r.right > pr.left + 2) continue;
                  const dx = pr.left - r.right;
                  if (dx >= -4 && dx < bestDx && (isCheckish(el) || r.width <= 36)) {
                    best = el; bestDx = dx;
                  }
                }
                if (best) {
                  const inner = best.querySelector('input[type=checkbox], [class*=chbx], [class*=checkbox]') || best;
                  inner.click();
                  return {ok:true, how:'left-of-plant', ...boxOf(inner)};
                }
              }

              // 2) 网格表头区域最左侧勾选
              const hdrRoots = Array.from(document.querySelectorAll(
                '.dhx_grid_hdr, .hdr, [class*=\"grid_hdr\"], [class*=\"dhx_sshdr\"], thead'
              )).filter(vis);
              for (const root of hdrRoots) {
                const cands = Array.from(root.querySelectorAll(
                  'input[type=checkbox], [class*=chbx], [class*=checkbox], [role=checkbox]'
                )).filter(vis);
                if (!cands.length) continue;
                const first = cands.sort((a,b) => a.getBoundingClientRect().left - b.getBoundingClientRect().left)[0];
                first.click();
                return {ok:true, how:'grid-hdr', ...boxOf(first)};
              }
              return {ok:false, reason:'no_header_checkbox'};
            }"""
        )
    except Exception as exc:
        _log(logs, f"表头全选脚本异常：{exc}")
        return False

    if (hit or {}).get("ok"):
        _log(logs, f"已点表头全选（{hit.get('how')} cls={hit.get('cls') or ''}）")
        return True

    # 坐标兜底：表头第一列常见位置（相对工作台内容区左侧）
    try:
        page.mouse.click(268, 118)
        _log(logs, "已点表头全选（坐标兜底 268,118）")
        return True
    except Exception as exc:
        _log(logs, f"表头全选失败：{(hit or {}).get('reason') or exc}")
        return False


def flux_poll_export_download(
    page,
    download_dir: Path,
    pattern: str = "*",
    timeout: float = 2.0,
    logs: list[str] | None = None,
) -> dict[str, Any]:
    """瞬时检查下载是否落地（不做长睡），依赖 click 阶段写入的目录快照。"""
    global _export_before
    logs = logs if logs is not None else []
    download_dir = Path(download_dir)
    before = _export_before or {}
    hit = _pick_new_download(before, download_dir, pattern)
    if hit is None:
        _log(logs, "下载未落地")
        return {"success": True, "path": None, "filename": None, "logs": logs}
    size = hit.stat().st_size
    _log(logs, f"发现下载候选：{hit.name} ({size} bytes)")
    if size <= 0:
        return {"success": True, "path": None, "filename": None, "logs": logs}
    # 再读一次 size，避免半截文件
    time.sleep(0.25)
    try:
        size2 = hit.stat().st_size
    except OSError:
        return {"success": True, "path": None, "filename": None, "logs": logs}
    if size2 != size or size2 <= 0:
        _log(logs, f"文件仍在写入 {size}->{size2}，暂不确认")
        return {"success": True, "path": None, "filename": None, "logs": logs}
    _log(logs, f"下载完成：{hit}")
    return {"success": True, "path": str(hit.resolve()), "filename": hit.name, "logs": logs}


def _flux_click_confirm_all_pages(page, logs: list[str] | None = None) -> bool:
    """图4：信息弹窗「确认对所有页进行此项操作？」→ 点确认。"""
    try:
        hit = page.evaluate(
            """() => {
              const vis = (el) => {
                if (!el || !el.getBoundingClientRect) return false;
                const r = el.getBoundingClientRect();
                if (r.width < 2 || r.height < 2) return false;
                const st = window.getComputedStyle(el);
                return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
              };
              const txt = (el) => String((el && (el.innerText || el.textContent)) || '').replace(/\\s+/g, '');
              const isAsk = (s) => /所有页|此项操作/.test(s);
              const isConfirm = (s) => /^(确认|确定|OK|Yes)$/i.test(String(s || '').replace(/\\s+/g, ''));
              let dialog = null;
              for (const el of document.querySelectorAll(
                '.el-message-box, .el-dialog, [class*=\"message-box\"], [class*=\"dialog\"], [role=\"dialog\"]'
              )) {
                if (!vis(el)) continue;
                if (isAsk(txt(el))) { dialog = el; break; }
              }
              if (!dialog) return {ok:false, reason:'no_all_pages_dialog'};
              let btn = null;
              for (const b of dialog.querySelectorAll('button, .el-button')) {
                if (!vis(b)) continue;
                if (isConfirm(b.innerText || b.textContent || '')) { btn = b; break; }
              }
              if (!btn) return {ok:false, reason:'no_confirm'};
              btn.click();
              return {ok:true, text: txt(dialog).slice(0, 40)};
            }"""
        )
    except Exception as exc:
        _log(logs, f"检查「所有页」确认弹窗异常：{exc}")
        return False
    if not (hit or {}).get("ok"):
        return False
    _log(logs, f"已确认对所有页操作（{hit.get('text') or ''}）")
    _sleep(0.4, logs, "关闭所有页确认弹窗")
    return True


def _flux_click_export_dialog_export(page, logs: list[str] | None = None) -> bool:
    """图5：导出配置弹窗右下角蓝色「导出」。"""
    for sel in (
        "xpath=//*[contains(@class,'el-dialog') or contains(@class,'dialog')][.//*[contains(normalize-space(),'导出格式') or contains(normalize-space(),'导出列')]]//button[normalize-space()='导出']",
        "xpath=//div[contains(@class,'el-dialog')]//button[normalize-space()='导出']",
        "xpath=//*[contains(@class,'dialog')]//button[normalize-space()='导出']",
    ):
        try:
            loc = page.locator(sel)
            n = min(int(loc.count() or 0), 8)
            for i in range(n - 1, -1, -1):
                item = loc.nth(i)
                if item.is_visible(timeout=400):
                    item.click(timeout=2500)
                    _log(logs, f"已点导出配置弹窗「导出」（{sel}#{i}）")
                    return True
        except Exception:
            continue
    return False


def _flux_click_bg_download_start(page, logs: list[str] | None = None) -> bool:
    """图6：后台下载提示弹窗 → 点红色「下载」启动后台任务。"""
    try:
        hit = page.evaluate(
            """() => {
              const vis = (el) => {
                if (!el || !el.getBoundingClientRect) return false;
                const r = el.getBoundingClientRect();
                if (r.width < 2 || r.height < 2) return false;
                const st = window.getComputedStyle(el);
                return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
              };
              const txt = (el) => String((el && (el.innerText || el.textContent)) || '');
              let dialog = null;
              for (const el of document.querySelectorAll(
                '.el-dialog, .el-message-box, [class*=\"dialog\"], [role=\"dialog\"]'
              )) {
                if (!vis(el)) continue;
                const t = txt(el);
                if (/后台下载|转为后台|并行下载|文件名称/.test(t)) { dialog = el; break; }
              }
              if (!dialog) return {ok:false, reason:'no_bg_dialog'};
              let btn = null;
              for (const b of dialog.querySelectorAll('button, .el-button, a')) {
                if (!vis(b)) continue;
                const t = String(b.innerText || b.textContent || '').replace(/\\s+/g, '');
                if (t === '下载' || t === 'Download') { btn = b; break; }
              }
              if (!btn) return {ok:false, reason:'no_download_btn'};
              btn.click();
              return {ok:true, text: txt(dialog).replace(/\\s+/g,' ').slice(0, 50)};
            }"""
        )
    except Exception as exc:
        _log(logs, f"检查后台下载启动弹窗异常：{exc}")
        return False
    if not (hit or {}).get("ok"):
        return False
    _log(logs, f"已点后台下载「下载」启动（{hit.get('text') or ''}）")
    _sleep(0.5, logs, "启动后台下载")
    return True


def _flux_wait_bg_download_and_click_file(
    page,
    timeout: float = 600.0,
    logs: list[str] | None = None,
    on_progress: Callable[[str], None] | None = None,
) -> bool:
    """图7：等待后台下载进度完成，再点文件旁的「下载」。"""
    deadline = time.time() + max(60.0, float(timeout))
    round_i = 0
    while time.time() < deadline:
        round_i += 1
        try:
            hit = page.evaluate(
                """() => {
                  const vis = (el) => {
                    if (!el || !el.getBoundingClientRect) return false;
                    const r = el.getBoundingClientRect();
                    if (r.width < 2 || r.height < 2) return false;
                    const st = window.getComputedStyle(el);
                    return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
                  };
                  const roots = [];
                  for (const el of document.querySelectorAll(
                    '.el-dialog, [class*=\"download\"], [class*=\"Download\"], [class*=\"progress\"], [role=\"dialog\"]'
                  )) {
                    if (!vis(el)) continue;
                    const t = (el.innerText || el.textContent || '');
                    if (/后台下载|\\.xlsx|材料库存|%/.test(t)) roots.push(el);
                  }
                  if (!roots.length) {
                    // 右下角浮动面板
                    for (const el of document.querySelectorAll('div, section')) {
                      if (!vis(el)) continue;
                      const r = el.getBoundingClientRect();
                      if (r.bottom < window.innerHeight - 280 || r.right < window.innerWidth - 420) continue;
                      const t = (el.innerText || '');
                      if (/后台下载|\\.xlsx|材料库存/.test(t)) roots.push(el);
                    }
                  }
                  let bestPct = -1;
                  let readyBtn = null;
                  let status = '';
                  for (const root of roots) {
                    const t = (root.innerText || root.textContent || '').replace(/\\u00a0/g, ' ');
                    const m = t.match(/(\\d{1,3})\\s*%/);
                    if (m) bestPct = Math.max(bestPct, parseInt(m[1], 10));
                    if (/完成|成功|100\\s*%/.test(t)) bestPct = Math.max(bestPct, 100);
                    status = t.replace(/\\s+/g, ' ').slice(0, 80);
                    for (const b of root.querySelectorAll('button, .el-button, a, span, i')) {
                      if (!vis(b)) continue;
                      const bt = String(b.innerText || b.textContent || b.getAttribute('title') || '').replace(/\\s+/g, '');
                      const cls = (b.className || '').toString().toLowerCase();
                      const looksDownload = bt === '下载' || /download|下载/.test(cls) || /download/.test(bt.toLowerCase());
                      if (!looksDownload) continue;
                      // 进度未完成时，启动下载按钮可能仍在；优先点带文件名附近、或进度已完的
                      if (bestPct >= 100 || /完成|成功/.test(t) || /\\.xlsx/.test(t)) {
                        readyBtn = b;
                      } else if (!readyBtn) {
                        readyBtn = b;
                      }
                    }
                  }
                  // 进度完成，或已出现 xlsx 且无进行中百分比时，点文件下载
                  const done = bestPct >= 100 || (/完成|成功/.test(status) && bestPct < 0);
                  const idleFile = bestPct < 0 && /\\.xlsx/.test(status) && !/\\d+%/.test(status);
                  if (readyBtn && (done || idleFile)) {
                    readyBtn.click();
                    return {ok:true, clicked:true, pct: bestPct, status};
                  }
                  return {ok:false, pct: bestPct, status, hasBtn: !!readyBtn};
                }"""
            )
        except Exception as exc:
            _log(logs, f"轮询后台下载异常：{exc}")
            hit = {"ok": False}

        pct = (hit or {}).get("pct")
        status = (hit or {}).get("status") or ""
        msg = f"后台下载等待… pct={pct if pct is not None else '-'} round={round_i}"
        if status:
            msg += f" | {status[:60]}"
        _log(logs, msg)
        if on_progress:
            on_progress(logs[-1])
        if (hit or {}).get("ok") and (hit or {}).get("clicked"):
            _log(logs, f"已点后台下载文件按钮（pct={pct}）")
            _sleep(0.5, logs, "触发文件下载")
            return True

        # 进度到 100% 但脚本未点到：再试文本点击
        if isinstance(pct, int) and pct >= 100:
            if _click_text(page, "下载", exact=True, timeout=1500):
                _log(logs, "已点「下载」（文本兜底，进度100%）")
                return True

        remain = deadline - time.time()
        if remain <= 0.05:
            break
        _sleep(min(2.0, remain), logs, "等后台下载进度")

    _log(logs, "后台下载等待超时，未点到文件下载按钮")
    return False


def flux_select_all_and_export_download(
    page,
    download_dir: Path,
    pattern: str = "*",
    timeout: float = 120.0,
    logs: list[str] | None = None,
    on_progress: Callable[[str], None] | None = None,
    *,
    click_only: bool = False,
) -> dict[str, Any]:
    """数据加载后导出链路（对应操作图）：

    2.1 表头全选 → 2.2 导出 → 2.4 导出所选数据 → 2.5 确认所有页
    → 2.7 导出配置弹窗「导出」→ 2.9 后台下载「下载」→ 3.1 等待完成后点文件下载
    """
    global _export_before
    logs = logs if logs is not None else []
    download_dir = Path(download_dir)
    download_dir.mkdir(parents=True, exist_ok=True)

    def _emit(msg: str) -> None:
        _log(logs, msg)
        if on_progress:
            on_progress(logs[-1])

    # 正常尺寸：导出前强制 100% 缩放，避免点错控件
    try:
        page.evaluate(
            """() => {
              try { document.documentElement.style.zoom = '1'; } catch (e) {}
              try { if (document.body) document.body.style.zoom = '1'; } catch (e) {}
            }"""
        )
        _emit("页面缩放已恢复为正常尺寸（100%）")
    except Exception as exc:
        _emit(f"恢复缩放失败（继续）：{exc}")

    _flux_dismiss_current_module_dialog(page, logs)
    for _ in range(8):
        st = _flux_loading_state(page)
        if not st.get("loading"):
            break
        _emit(f"导出前仍在加载：{st.get('text') or '数据加载中'}，暂缓全选")
        _sleep(0.5, logs, "等加载结束")
    else:
        raise LookupError("表格仍在「数据加载中」，不能全选导出")

    # 2.1 表头全选
    _emit("2.1 勾选表头行全选框")
    selected = _flux_click_header_select_all(page, logs)
    if not selected:
        # Element UI 表头兜底（部分主题仍是 el-table）
        try:
            page.locator(
                ".el-table__header input[type='checkbox'], "
                ".el-table__header .el-checkbox, "
                "thead input[type='checkbox']"
            ).first.click(timeout=3000)
            selected = True
            _emit("已全选（el-table 表头兜底）")
        except Exception:
            pass
    if not selected:
        raise LookupError("找不到表头全选勾选框")
    _sleep(0.4, logs, "全选后")

    # 2.2 工具栏导出
    _emit("2.2 点击工具栏「导出」")
    if not _click_text(page, "导出", exact=True, timeout=2500):
        raise LookupError("找不到工具栏「导出」")
    _sleep(0.45, logs, "导出下拉菜单")

    # 2.4 导出所选数据
    _emit("2.4 点击「导出所选数据」")
    if not _click_text(page, "导出所选数据", exact=False, timeout=2500):
        raise LookupError("找不到「导出所选数据」")
    _sleep(0.6, logs, "导出所选后等确认弹窗")

    # 2.5 确认对所有页操作
    _emit("2.5 确认「对所有页进行此项操作」")
    if not _flux_click_confirm_all_pages(page, logs):
        # 有时确认很快/偶发未弹出，再等一轮
        _sleep(0.8, logs, "再等所有页确认弹窗")
        if not _flux_click_confirm_all_pages(page, logs):
            _emit("未出现「所有页」确认弹窗，继续尝试导出配置窗")
    _sleep(0.6, logs, "等导出配置弹窗")

    # 2.7 导出配置弹窗右下角「导出」
    _export_before = _download_snapshot(download_dir)
    before = _export_before
    _emit("2.7 点击导出配置弹窗右下角「导出」")
    if not _flux_click_export_dialog_export(page, logs):
        raise LookupError("导出配置弹窗中找不到「导出」按钮")
    _sleep(0.8, logs, "等后台下载提示弹窗")

    # 2.9 后台下载弹窗点「下载」启动
    _emit("2.9 点击后台下载提示弹窗「下载」")
    if not _flux_click_bg_download_start(page, logs):
        _sleep(1.0, logs, "再等后台下载弹窗")
        if not _flux_click_bg_download_start(page, logs):
            _emit("未识别后台下载启动弹窗，继续轮询进度/文件")

    # 3.1 等待后台完成并点文件下载
    bg_wait = max(180.0, float(timeout))
    _emit(f"3.1 等待后台下载完成并点击文件「下载」（最长 {bg_wait:.0f}s）")
    clicked_file = _flux_wait_bg_download_and_click_file(
        page, timeout=bg_wait, logs=logs, on_progress=on_progress
    )
    if not clicked_file:
        _emit("未点到后台文件下载按钮，仍轮询本机下载目录")

    if click_only:
        _emit("导出链路已点完，下载由上层轮询落地文件")
        return {"success": True, "path": None, "filename": None, "logs": logs, "clicked": True}

    deadline = time.time() + max(60.0, float(timeout))
    stable = None
    hits = 0
    round_i = 0
    while time.time() < deadline:
        round_i += 1
        hit = _pick_new_download(before, download_dir, pattern)
        if hit is not None:
            size = hit.stat().st_size
            _emit(f"发现下载候选：{hit.name} ({size} bytes) round={round_i}")
            if hit == stable and size > 0:
                hits += 1
                if hits >= 2:
                    _emit(f"下载完成：{hit}")
                    return {"success": True, "path": str(hit.resolve()), "filename": hit.name, "logs": logs}
            else:
                stable = hit
                hits = 0
        else:
            _emit(f"等待下载文件落地… round={round_i}")
        _sleep(MAX_WAIT, logs, "等下载")
    raise TimeoutError(f"点击导出后未在目录发现新文件；logs={logs}")
