from __future__ import annotations

import fnmatch
import os
import re
import shutil
import sys
import threading
import time
from pathlib import Path
from typing import Any, Iterator

from config.settings import settings
from app.launcher import is_running, start_app
from security.credentials import get_secret
from security.guard import assert_safe_path

_DESKTOP_ROOT = Path(__file__).resolve().parents[2]
if str(_DESKTOP_ROOT) not in sys.path:
    sys.path.insert(0, str(_DESKTOP_ROOT))

from common.text_match import (  # noqa: E402
    best_candidate,
    login_name_candidates,
    rank_registered_names,
    text_variants,
)

_playwright = None
_browser = None
_context = None
_page = None
_download_dir: Path | None = None
_download_lock = threading.Lock()


def _import_playwright():
    from playwright.sync_api import sync_playwright

    return sync_playwright


def available() -> bool:
    try:
        _import_playwright()
        return True
    except Exception:
        return False


def _default_download_dir() -> Path:
    configured = getattr(settings, "browser_download_dir", "") or ""
    if configured.strip():
        return Path(configured)
    base = os.environ.get("USERPROFILE") or os.environ.get("HOME") or os.path.expanduser("~")
    return Path(base) / "Downloads"


def _chrome_user_downloads() -> Path:
    """Chrome 默认下载目录（Linux/Windows 均用用户 Downloads）。"""
    base = os.environ.get("USERPROFILE") or os.environ.get("HOME") or os.path.expanduser("~")
    return Path(base) / "Downloads"


def _watch_download_dirs(primary: Path) -> list[Path]:
    """监控目录：任务目录 + Chrome 默认 Downloads（CDP/无头常落到这里）。"""
    out: list[Path] = []
    for p in (primary, _download_dir, _default_download_dir(), _chrome_user_downloads()):
        if p is None:
            continue
        try:
            path = Path(p)
            path.mkdir(parents=True, exist_ok=True)
        except Exception:
            continue
        try:
            key = str(path.resolve()).lower()
        except Exception:
            key = str(path).lower()
        if any(str(x.resolve()).lower() == key for x in out):
            continue
        out.append(path)
    return out


def _enable_cdp_downloads(page, download_dir: Path, logs: list[str] | None = None) -> None:
    """CDP/无头下显式允许下载并指定目录，否则文件进 Downloads 且 Playwright 捕不到。"""
    try:
        download_dir = Path(download_dir)
        download_dir.mkdir(parents=True, exist_ok=True)
        abs_path = str(download_dir.resolve())
        client = page.context.new_cdp_session(page)
        try:
            client.send(
                "Browser.setDownloadBehavior",
                {
                    "behavior": "allow",
                    "downloadPath": abs_path,
                    "eventsEnabled": True,
                },
            )
        except Exception:
            client.send(
                "Page.setDownloadBehavior",
                {"behavior": "allow", "downloadPath": abs_path},
            )
        if logs is not None:
            logs.append(f"CDP downloadPath={abs_path}")
    except Exception as exc:
        if logs is not None:
            logs.append(f"CDP setDownloadBehavior 失败（将回退轮询 Downloads）：{exc}")


def _normalize_downloaded_file(path: Path, preferred_dir: Path) -> Path:
    """无扩展名 UUID 文件补 .xlsx，并复制到任务下载目录便于暂存。"""
    src = Path(path)
    if not src.is_file():
        return src
    name = src.name
    target = src
    if "." not in name:
        suffix = ".xlsx"
        try:
            head = src.read_bytes()[:8]
            if head.startswith(b"PK"):
                suffix = ".xlsx"
            elif head[:2] in (b"\xd0\xcf", b"\x09\x08"):
                suffix = ".xls"
        except Exception:
            suffix = ".xlsx"
        renamed = src.with_name(f"{name}{suffix}")
        if not renamed.exists():
            try:
                src.rename(renamed)
                target = renamed
            except Exception:
                target = src
        else:
            target = renamed if renamed.is_file() else src
    try:
        preferred_dir = Path(preferred_dir)
        preferred_dir.mkdir(parents=True, exist_ok=True)
        if target.resolve().parent != preferred_dir.resolve():
            dest = preferred_dir / target.name
            if not dest.exists() or dest.stat().st_size != target.stat().st_size:
                shutil.copy2(str(target), str(dest))
            return dest
    except Exception:
        pass
    return target


def _profile_dir() -> Path:
    return Path(settings.chrome_profile_dir)


def _headless() -> bool:
    return bool(getattr(settings, "headless", False))


def _channel() -> str | None:
    channel = (getattr(settings, "browser_channel", "") or "").strip()
    return channel or None


def _viewport() -> dict[str, int]:
    return dict(settings.viewport)


def _window_size_arg() -> str:
    vp = _viewport()
    return f"--window-size={vp['width']},{vp['height']}"


def _ensure_viewport(page) -> None:
    vp = _viewport()
    try:
        current = page.viewport_size or {}
        if int(current.get("width") or 0) == vp["width"] and int(current.get("height") or 0) == vp["height"]:
            pass
        else:
            page.set_viewport_size(vp)
    except Exception:
        try:
            page.set_viewport_size(vp)
        except Exception:
            pass
    try:
        page.evaluate(
            """([w, h]) => {
              try { window.moveTo(0, 0); } catch (e) {}
              try { window.resizeTo(w, h); } catch (e) {}
            }""",
            [vp["width"], vp["height"]],
        )
    except Exception:
        pass
    _ensure_zoom(page)


def _ensure_zoom(page) -> None:
    zoom = float(settings.zoom)
    try:
        page.evaluate(
            """(z) => {
              try { document.documentElement.style.zoom = String(z); } catch (e) {}
              try { document.body.style.zoom = String(z); } catch (e) {}
            }""",
            zoom,
        )
    except Exception:
        pass
    try:
        session = page.context.new_cdp_session(page)
        session.send("Emulation.setPageScaleFactor", {"pageScaleFactor": zoom})
    except Exception:
        pass


def _launch_kwargs() -> dict[str, Any]:
    kwargs: dict[str, Any] = {
        "headless": _headless(),
        "ignore_https_errors": True,
        "viewport": _viewport(),
        "screen": _viewport(),
        "args": [
            "--ignore-certificate-errors",
            "--disable-web-security",
            _window_size_arg(),
            "--disable-save-password-bubble",
            "--password-store=basic",
            "--disable-features=PasswordLeakDetection,PasswordManagerOnboarding,PasswordCheck,AutofillServerCommunication",
        ],
    }
    if not _headless():
        kwargs["args"].append("--start-maximized")
    channel = _channel()
    if channel:
        kwargs["channel"] = channel
    return kwargs


def screenshot_png() -> bytes | None:
    """Return current page PNG bytes, or None if no page."""
    if not _page_alive():
        return None
    try:
        return _page.screenshot(full_page=False, type="png")
    except Exception:
        return None


def _reset_session() -> None:
    global _playwright, _browser, _context, _page, _download_dir
    _page = None
    if _context is not None:
        try:
            _context.close()
        except Exception:
            pass
    _context = None
    if _browser is not None:
        try:
            _browser.close()
        except Exception:
            pass
    _browser = None
    _download_dir = None
    if _playwright is not None:
        try:
            _playwright.stop()
        except Exception:
            pass
    _playwright = None


def _page_alive() -> bool:
    if _page is None:
        return False
    try:
        _ = _page.url
        return True
    except Exception:
        return False


def _ensure_chrome_debug() -> None:
    running = is_running("chrome")
    if running.get("running"):
        return
    exe_args = [
        f"--remote-debugging-port={settings.chrome_cdp_port}",
        "--ignore-certificate-errors",
        "--disable-web-security",
        _window_size_arg(),
        "--start-maximized",
    ]
    start_app("chrome", exe_args)
    time.sleep(1.5)


def _new_context(browser, *, reuse_default: bool = False):
    global _download_dir
    _download_dir = _default_download_dir()
    _download_dir.mkdir(parents=True, exist_ok=True)
    if reuse_default and browser.contexts:
        context = browser.contexts[0]
        try:
            context.set_default_timeout(30000)
        except Exception:
            pass
        return context
    return browser.new_context(
        ignore_https_errors=True,
        accept_downloads=True,
        viewport=_viewport(),
        screen=_viewport(),
    )


def _launch_persistent() -> dict[str, Any]:
    global _playwright, _browser, _context, _page, _download_dir
    pw_cls = _import_playwright()
    _download_dir = _default_download_dir()
    _download_dir.mkdir(parents=True, exist_ok=True)
    profile = _profile_dir()
    profile.mkdir(parents=True, exist_ok=True)
    _playwright = pw_cls().start()
    launch_kwargs = _launch_kwargs()
    _context = _playwright.chromium.launch_persistent_context(
        user_data_dir=str(profile),
        accept_downloads=True,
        downloads_path=str(_download_dir),
        **launch_kwargs,
    )
    _browser = None
    _page = _context.pages[0] if _context.pages else _context.new_page()
    _ensure_viewport(_page)
    return {
        "success": True,
        "mode": "persistent",
        "playwright": True,
        "headless": _headless(),
        "viewport": _viewport(),
        "profile": str(profile),
        "downloadDir": str(_download_dir),
        "url": _page.url,
    }


def connect_or_launch(force: bool = False) -> dict[str, Any]:
    global _playwright, _browser, _context, _page
    if not available():
        if sys.platform.startswith("win"):
            _ensure_chrome_debug()
            return {"success": True, "mode": "os-launch", "playwright": False}
        raise RuntimeError("playwright is not installed")
    if force or not _page_alive():
        _reset_session()
    if _page is not None:
        _ensure_viewport(_page)
        return {"success": True, "mode": "reuse", "playwright": True, "url": _page.url, "viewport": _viewport()}
    try:
        return _launch_persistent()
    except Exception:
        _reset_session()
        pw_cls = _import_playwright()
        _playwright = pw_cls().start()
        try:
            launch_kwargs = {k: v for k, v in _launch_kwargs().items() if k != "ignore_https_errors"}
            # chromium.launch 不接受 viewport；viewport 在 context
            launch_only = {k: v for k, v in launch_kwargs.items() if k not in {"viewport", "screen"}}
            _browser = _playwright.chromium.launch(**launch_only)
            _context = _new_context(_browser)
            _page = _context.new_page()
            _ensure_viewport(_page)
            return {"success": True, "mode": "launch", "playwright": True, "headless": _headless(), "viewport": _viewport()}
        except Exception:
            if not sys.platform.startswith("win"):
                raise
            _ensure_chrome_debug()
            cdp = f"http://127.0.0.1:{settings.chrome_cdp_port}"
            _browser = _playwright.chromium.connect_over_cdp(cdp)
            _context = _new_context(_browser, reuse_default=True)
            _page = _context.pages[0] if _context.pages else _context.new_page()
            _ensure_viewport(_page)
            return {"success": True, "mode": "cdp-default", "playwright": True, "url": _page.url, "viewport": _viewport()}


def _require_page(force: bool = False):
    if force or not _page_alive():
        connect_or_launch(force=True)
    if _page is None:
        raise RuntimeError("browser page is not available")
    _ensure_viewport(_page)
    return _page


def _roots(page) -> Iterator[Any]:
    # 业务内容优先：main 框架放前面（WMS ASP.NET frameset），避免点到左侧 MENU
    frames = list(page.frames)
    mainish = [f for f in frames if (f.name or "").lower() == "main"]
    others = [f for f in frames if f not in mainish and f != page.main_frame]
    for fr in mainish:
        yield fr
    yield page
    for frame in others:
        yield frame


def _first_locator_in_roots(page, selector: str, *, timeout: float = 10000):
    """在顶层页与各 iframe 中找第一个可见 locator（优先 main）。"""
    last_exc: Exception | None = None
    for root in _roots(page):
        try:
            root_name = (getattr(root, "name", None) or "").lower()
            if root_name == "menu" and any(k in selector for k in ("Part", "料号", "Item", "fac", "Fac")):
                continue
            loc = root.locator(selector).first
            loc.wait_for(state="visible", timeout=timeout)
            try:
                el_id = (loc.get_attribute("id") or "").lower()
                el_name = (loc.get_attribute("name") or "").lower()
                if el_id == "txtsearch" or el_name == "txtsearch":
                    continue
            except Exception:
                pass
            return loc, getattr(root, "name", None) or getattr(root, "url", "") or "page"
        except Exception as exc:
            last_exc = exc
            continue
    raise LookupError(f"selector not visible in page/frames: {selector}") from last_exc


def _find_text_locator(root: Any, text: str, exact: bool = False, fuzzy: bool = True):
    candidates = [text] if exact else text_variants(text)
    for candidate in candidates:
        try:
            loc = root.get_by_text(candidate, exact=exact)
            if loc.count() > 0:
                return loc.first, candidate
        except Exception:
            pass
        try:
            loc = root.locator(f"text={candidate}")
            if loc.count() > 0:
                return loc.first, candidate
        except Exception:
            pass
    if exact or not fuzzy:
        return None, None
    try:
        texts = root.evaluate(
            """() => {
              const out = [];
              const seen = new Set();
              const push = (el) => {
                const r = el.getBoundingClientRect();
                if (r.width < 2 || r.height < 2) return;
                const t = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim();
                if (!t || t.length > 80) return;
                const key = t.slice(0, 80);
                if (seen.has(key)) return;
                seen.add(key);
                out.push(key);
              };
              document.querySelectorAll('a,button,li,span,div,label,[role=\"button\"],[role=\"menuitem\"],td,th').forEach(push);
              return out.slice(0, 500);
            }"""
        )
    except Exception:
        texts = []
    matched, _sim = best_candidate(text, list(texts or []), min_similarity=0.72)
    if matched:
        try:
            loc = root.get_by_text(matched, exact=False)
            if loc.count() > 0:
                return loc.first, matched
        except Exception:
            pass
        try:
            loc = root.locator(f"text={matched}")
            if loc.count() > 0:
                return loc.first, matched
        except Exception:
            pass
    return None, None



def _append_log(logs: list[str], message: str) -> None:
    text = (message or "").strip()
    if text:
        logs.append(text)


def _sidebar_scroll_targets(page) -> list[Any]:
    selectors = [
        "aside",
        "nav",
        "[class*='sidebar' i]",
        "[class*='side-menu' i]",
        "[class*='SideBar' i]",
        "[class*='sider' i]",
        "[class*='menu-wrap' i]",
        "[class*='el-menu' i]",
        "[class*='ant-menu' i]",
        "[class*='n-menu' i]",
    ]
    found: list[Any] = []
    for root in _roots(page):
        for selector in selectors:
            try:
                loc = root.locator(selector)
                count = min(loc.count(), 6)
            except Exception:
                continue
            for i in range(count):
                item = loc.nth(i)
                try:
                    box = item.bounding_box(timeout=800)
                    if not box:
                        continue
                    if box["x"] > 420 or box["width"] > 520:
                        continue
                    if box["height"] < 80:
                        continue
                    found.append(item)
                except Exception:
                    continue
    return found


def _mouse_wheel_sidebar(page, delta_y: int) -> None:
    try:
        page.mouse.move(120, 360)
        page.mouse.wheel(0, int(delta_y))
    except Exception:
        pass


def _reveal_sidebar_text(page, text: str, exact: bool = False, sidebar_only: bool = True):
    for root in _roots(page):
        loc, matched = _find_text_locator(root, text, exact=exact)
        if loc is None:
            continue
        try:
            loc.scroll_into_view_if_needed(timeout=4000)
            box = loc.bounding_box(timeout=2000)
            if box and (not sidebar_only or box["x"] <= 500):
                return loc, matched
        except Exception:
            pass

    containers = _sidebar_scroll_targets(page)

    def _reset_top() -> None:
        for c in containers:
            try:
                c.evaluate("el => { el.scrollTop = 0; }")
            except Exception:
                continue
        _mouse_wheel_sidebar(page, -4000)

    def _scan_once():
        for root in _roots(page):
            loc, matched = _find_text_locator(root, text, exact=exact)
            if loc is None:
                continue
            try:
                loc.scroll_into_view_if_needed(timeout=1500)
                box = loc.bounding_box(timeout=1500)
                if not box:
                    continue
                if sidebar_only and box["x"] > 500:
                    continue
                if loc.is_visible(timeout=800):
                    return loc, matched
            except Exception:
                continue
        return None, None

    _reset_top()
    loc, matched = _scan_once()
    if loc is not None:
        return loc, matched

    for _ in range(18):
        scrolled = False
        for c in containers:
            try:
                c.evaluate("el => { el.scrollTop = Math.min(el.scrollTop + 220, el.scrollHeight); }")
                scrolled = True
            except Exception:
                continue
        if not scrolled:
            _mouse_wheel_sidebar(page, 280)
        time.sleep(0.12)
        loc, matched = _scan_once()
        if loc is not None:
            return loc, matched

    for c in containers:
        try:
            c.evaluate("el => { el.scrollTop = el.scrollHeight; }")
        except Exception:
            continue
    _mouse_wheel_sidebar(page, 4000)
    for _ in range(12):
        scrolled = False
        for c in containers:
            try:
                c.evaluate("el => { el.scrollTop = Math.max(el.scrollTop - 220, 0); }")
                scrolled = True
            except Exception:
                continue
        if not scrolled:
            _mouse_wheel_sidebar(page, -280)
        time.sleep(0.12)
        loc, matched = _scan_once()
        if loc is not None:
            return loc, matched
    return None, None


def _click_text_in_roots(page, text: str, exact: bool = False, sidebar_only: bool = False, logs: list[str] | None = None) -> dict[str, Any]:
    last_error: Exception | None = None

    if sidebar_only:
        revealed, matched = _reveal_sidebar_text(page, text, exact=exact, sidebar_only=True)
        if revealed is not None:
            try:
                revealed.scroll_into_view_if_needed(timeout=3000)
                box = revealed.bounding_box(timeout=3000)
                label = matched or text
                if logs is not None:
                    _append_log(logs, f"侧栏滚动后找到「{label}」")
                    _append_log(logs, f"模拟鼠标点击「{label}」")
                revealed.click(timeout=10000)
                return {
                    "success": True,
                    "text": label,
                    "bbox": [box["x"], box["y"], box["x"] + box["width"], box["y"] + box["height"]] if box else None,
                    "frame": page.url,
                    "scrolled": True,
                }
            except Exception as exc:
                last_error = exc

    for root in _roots(page):
        loc, matched = _find_text_locator(root, text, exact=exact)
        if loc is None:
            continue
        try:
            try:
                loc.scroll_into_view_if_needed(timeout=4000)
            except Exception:
                pass
            loc.wait_for(state="visible", timeout=5000)
            box = loc.bounding_box(timeout=5000)
            if sidebar_only and box and box["x"] > 500:
                continue
            label = matched or text
            if logs is not None:
                _append_log(logs, f"在页面上找到了「{label}」")
                _append_log(logs, f"模拟鼠标点击「{label}」")
            loc.click(timeout=10000)
            return {
                "success": True,
                "text": label,
                "bbox": [box["x"], box["y"], box["x"] + box["width"], box["y"] + box["height"]] if box else None,
                "frame": getattr(root, "url", page.url),
            }
        except Exception as exc:
            last_error = exc
            continue
    raise LookupError(f"text not clickable: {text} ({last_error})")


def goto(url: str, force: bool = False) -> dict[str, Any]:
    page = _require_page(force=force)
    logs = [f"正在打开网址：{url}"]
    page.goto(url, wait_until="domcontentloaded", timeout=45000)
    try:
        page.wait_for_load_state("networkidle", timeout=10000)
    except Exception:
        pass
    title = page.title()
    logs.append(f"页面加载完成：{title or url}")
    return {"success": True, "url": page.url, "title": title, "logs": logs}


def prepare_initial_state(home_url: str | None = None) -> dict[str, Any]:
    """停止/重跑前恢复初始浏览器状态：关掉导出/黄页标签，保留一页，可选打开登录页。"""
    logs: list[str] = []
    if not _page_alive():
        connect_or_launch(force=True)
    page = _require_page()
    closed = 0
    try:
        pages = list(page.context.pages)
    except Exception:
        pages = [page]
    keep = None
    for cand in pages:
        try:
            url = cand.url or ""
        except Exception:
            url = ""
        bad = (
            _page_looks_like_aspnet_error(cand)
            or _url_looks_like_export_tab(url)
            or "about:blank" in url.lower()
        )
        if bad and len(pages) - closed > 1:
            try:
                cand.close()
                closed += 1
                logs.append(f"已关闭标签：{url[:120]}")
            except Exception as exc:
                logs.append(f"关闭标签失败：{exc}")
            continue
        if keep is None and not _page_looks_like_aspnet_error(cand):
            keep = cand
    if keep is None:
        try:
            keep = page.context.new_page()
            logs.append("新建空白标签作为起始页")
        except Exception:
            connect_or_launch(force=True)
            keep = _require_page()
    _focus_browser_page(keep, logs)
    target = (home_url or "").strip()
    if target:
        try:
            keep.goto(target, wait_until="domcontentloaded", timeout=45000)
            logs.append(f"已打开起始页：{keep.url}")
        except Exception as exc:
            logs.append(f"打开起始页失败：{exc}")
    try:
        _enable_cdp_downloads(keep, _download_dir or _default_download_dir(), logs)
    except Exception:
        pass
    return {
        "success": True,
        "closedTabs": closed,
        "url": getattr(keep, "url", ""),
        "logs": logs,
    }


def open_url(url: str) -> dict[str, Any]:
    """与 Windows executor 对齐：软恢复初始标签后 goto（停止后重跑不杀浏览器）。"""
    prep = prepare_initial_state(None)
    result = goto(url, force=False)
    logs = list(prep.get("logs") or []) + list(result.get("logs") or [])
    page = _require_page()
    aspnet = False
    try:
        aspnet = _page_looks_like_aspnet_error(page)
    except Exception as exc:
        logs.append(f"黄页检测异常：{exc}")
    if aspnet:
        cur = (page.url or "").lower()
        title = ""
        try:
            title = page.title() or ""
        except Exception:
            pass
        logs.append(
            f"打开后出现 ASP.NET 黄页 title={title!r} url={page.url} "
            "（Ubuntu 无会话时 Default.aspx 也可能直接黄页；本地有 Cookie 时常见不到）"
        )
        # Default.aspx 黄页时必须再试真正的登录页；业务页黄页同样回退登录
        if "qmcslogin" not in cur:
            login_url = "http://server21/QMCSLogin.aspx"
            try:
                logs.append(f"黄页后改开登录页：{login_url}")
                page.goto(login_url, wait_until="domcontentloaded", timeout=45000)
                time.sleep(0.5)
                result["url"] = page.url
                try:
                    result["title"] = page.title()
                except Exception:
                    result["title"] = ""
                still_bad = _page_looks_like_aspnet_error(page)
                if still_bad:
                    logs.append("QMCSLogin 仍是黄页，标记 aspnetError 供上层换备选 URL")
                    result["aspnetError"] = True
                    result["success"] = False
                else:
                    logs.append(f"黄页后已进入登录页：{page.url}")
                    result["aspnetRecovered"] = True
                    aspnet = False
            except Exception as exc:
                logs.append(f"黄页后打开 QMCSLogin 失败：{exc}")
                result["aspnetError"] = True
                result["success"] = False
        else:
            result["aspnetError"] = True
            result["success"] = False
    result["prepared"] = prep
    result["logs"] = logs
    if aspnet and not result.get("aspnetRecovered"):
        result["aspnetError"] = True
        # 不抛错：让 skill 多 URL 备选 / 后续 wms_login 处理；success=False 供上层识别
        result["success"] = False
    return result


def page_screenshot(image_format: str = "png") -> dict[str, Any]:
    """截取当前 Playwright 标签页（不是桌面），用于失败现场。"""
    import base64

    page = _require_page()
    fmt = "jpeg" if str(image_format or "").lower() in {"jpg", "jpeg"} else "png"
    raw = page.screenshot(type=fmt, full_page=False)
    return {
        "success": True,
        "image": base64.b64encode(raw).decode("ascii"),
        "format": fmt,
        "url": page.url,
        "title": page.title(),
        "timestamp": int(time.time() * 1000),
    }


def list_frames() -> dict[str, Any]:
    page = _require_page()
    frames = []
    for fr in page.frames:
        info: dict[str, Any] = {
            "name": fr.name,
            "url": fr.url,
            "isMain": fr == page.main_frame,
        }
        try:
            info["inputs"] = fr.evaluate(
                """() => Array.from(document.querySelectorAll('input,select,textarea,button,a'))
                  .slice(0, 80)
                  .map(el => ({
                    tag: el.tagName.toLowerCase(),
                    type: el.getAttribute('type') || '',
                    name: el.getAttribute('name') || '',
                    id: el.id || '',
                    value: (el.value || '').toString().slice(0, 40),
                    text: ((el.innerText || el.textContent || el.value || '') + '').trim().slice(0, 60),
                    href: el.getAttribute('href') || ''
                  }))"""
            )
        except Exception as exc:
            info["inputsError"] = str(exc)
        try:
            info["links"] = fr.evaluate(
                """() => Array.from(document.querySelectorAll('a'))
                  .map(a => ({
                    text: ((a.innerText || a.textContent || '') + '').replace(/\\s+/g,' ').trim().slice(0, 80),
                    href: a.getAttribute('href') || '',
                    id: a.id || ''
                  }))
                  .filter(x => x.text || x.href)
                  .slice(0, 200)"""
            )
        except Exception as exc:
            info["linksError"] = str(exc)
        try:
            info["bodyText"] = fr.evaluate(
                "() => (document.body && (document.body.innerText || '')) ? document.body.innerText.slice(0, 2500) : ''"
            )
        except Exception as exc:
            info["bodyTextError"] = str(exc)
        frames.append(info)
    return {"success": True, "url": page.url, "title": page.title(), "frames": frames}


def fill(selector: str, text: str) -> dict[str, Any]:
    page = _require_page()
    loc, where = _first_locator_in_roots(page, selector, timeout=8000)
    try:
        loc.fill(text, timeout=10000)
    except Exception:
        loc.click(timeout=5000)
        loc.fill(text, timeout=10000)
    return {"success": True, "selector": selector, "frame": str(where)}


def fill_credential(selector: str, credential_id: str) -> dict[str, Any]:
    secret = get_secret(credential_id)
    page = _require_page()
    loc, where = _first_locator_in_roots(page, selector, timeout=8000)
    loc.fill(secret, timeout=10000)
    return {"success": True, "selector": selector, "frame": str(where), "credential_id": credential_id}


def click_selector(selector: str) -> dict[str, Any]:
    page = _require_page()
    loc, where = _first_locator_in_roots(page, selector, timeout=8000)
    box = None
    try:
        box = loc.bounding_box(timeout=5000)
    except Exception:
        pass
    try:
        loc.click(timeout=10000)
    except Exception:
        loc.click(timeout=10000, force=True)
    return {
        "success": True,
        "selector": selector,
        "frame": str(where),
        "bbox": [box["x"], box["y"], box["x"] + box["width"], box["y"] + box["height"]] if box else None,
    }


def click_text(text: str, exact: bool = False) -> dict[str, Any]:
    global _page
    page = _require_page()
    logs: list[str] = []
    try:
        with page.context.expect_page(timeout=10000) as pinfo:
            result = _click_text_in_roots(page, text, exact=exact, sidebar_only=False, logs=logs)
        new_page = pinfo.value
        new_page.wait_for_load_state("domcontentloaded", timeout=30000)
        _page = new_page
        try:
            new_page.wait_for_load_state("networkidle", timeout=10000)
        except Exception:
            pass
        logs.append(f"已切换到新标签页：{new_page.title() or new_page.url}")
        return {"success": True, "text": text, "url": new_page.url, "title": new_page.title(), "newTab": True, "logs": logs, **result}
    except Exception:
        result = _click_text_in_roots(page, text, exact=exact, sidebar_only=False, logs=logs)
        try:
            page.wait_for_load_state("networkidle", timeout=8000)
        except Exception:
            pass
        return {"success": True, "url": page.url, "title": page.title(), "newTab": False, "logs": logs, **result}


def press(key: str) -> dict[str, Any]:
    page = _require_page()
    page.keyboard.press(key)
    return {"success": True, "key": key}


def locator_box(selector: str) -> dict[str, Any]:
    page = _require_page()
    loc = page.locator(selector).first
    loc.wait_for(state="visible", timeout=10000)
    box = loc.bounding_box(timeout=10000)
    if not box:
        raise LookupError(f"selector not visible: {selector}")
    return {
        "success": True,
        "selector": selector,
        "bbox": [box["x"], box["y"], box["x"] + box["width"], box["y"] + box["height"]],
        "center": [int(box["x"] + box["width"] / 2), int(box["y"] + box["height"] / 2)],
    }


def _collect_snapshot(page) -> list[dict[str, Any]]:
    items: list[dict[str, Any]] = []
    for root in _roots(page):
        try:
            chunk = root.evaluate(
                """() => {
                  const nodes = [];
                  const seen = new Set();
                  const push = (el) => {
                    const r = el.getBoundingClientRect();
                    if (r.width < 2 || r.height < 2) return;
                    const text = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim().slice(0, 120);
                    if (!text) return;
                    const key = [el.tagName, el.id, text, r.x, r.y].join('|');
                    if (seen.has(key)) return;
                    seen.add(key);
                    nodes.push({
                      tag: el.tagName.toLowerCase(),
                      id: el.id || '',
                      name: el.getAttribute('name') || '',
                      type: el.getAttribute('type') || '',
                      placeholder: el.getAttribute('placeholder') || '',
                      text,
                      href: el.getAttribute('href') || '',
                      role: el.getAttribute('role') || '',
                      bbox: [r.x, r.y, r.x + r.width, r.y + r.height]
                    });
                  };
                  document.querySelectorAll('input, textarea, button, a, [role=\"button\"], li, span, div, label').forEach(el => push(el));
                  return nodes.slice(0, 300);
                }"""
            )
            items.extend(chunk or [])
        except Exception:
            continue
    return items[:400]


def snapshot() -> dict[str, Any]:
    page = _require_page()
    items = _collect_snapshot(page)
    return {"success": True, "url": page.url, "title": page.title(), "elements": items}


def current() -> dict[str, Any]:
    if not _page_alive():
        return {"success": True, "open": False}
    page = _require_page()
    return {"success": True, "open": True, "url": page.url, "title": page.title()}


def _visible_password_count(page) -> int:
    n = 0
    try:
        loc = page.locator("input[type='password']")
        total = loc.count()
        for i in range(total):
            try:
                if loc.nth(i).is_visible(timeout=400):
                    n += 1
            except Exception:
                continue
    except Exception:
        pass
    return n


def _dismiss_chrome_password_ui(page, logs: list[str] | None = None) -> None:
    """关掉 Chrome「密码出现在数据泄露中 / 检查已保存的所有密码」等挡页面的提示。"""
    try:
        page.keyboard.press("Escape")
    except Exception:
        pass
    clicked = False
    for name in ("关闭", "Close", "Not now", "以后再说", "确定", "OK"):
        try:
            btn = page.get_by_role("button", name=name)
            if btn.count() <= 0:
                continue
            btn.first.click(timeout=800)
            clicked = True
            if logs is not None:
                logs.append(f"已关闭浏览器提示「{name}」")
            break
        except Exception:
            continue
    if not clicked:
        try:
            page.locator("text=检查已保存的所有密码").locator("xpath=ancestor::*[self::div or self::dialog][1]").locator("text=关闭").first.click(timeout=800)
            clicked = True
            if logs is not None:
                logs.append("已关闭 Chrome 密码泄露提示")
        except Exception:
            pass
    if clicked:
        time.sleep(0.3)


def _blocking_login_ui(page) -> bool:
    """仅管理中心/文件库遮罩才算挡业务；不要仅凭 password 输入框误判 iPortal 首页。"""
    for selector in (".auth-panel", ".auth-mask", ".fv-auth-shell .auth-panel-main"):
        try:
            loc = page.locator(selector).first
            if loc.count() > 0 and loc.is_visible(timeout=400):
                return True
        except Exception:
            continue
    for marker in (
        "管理中心登录",
        "文件库登录",
        "请输入真实姓名与密码",
        "正在恢复登录",
        "已注册用户",
    ):
        if _is_visible_text(page, marker):
            return True
    return False


def _outth_business_ready(page) -> bool:
    """外发泰国台账已经打开、没有登录框时，登录步骤应直接通过。"""
    url = (page.url or "").lower()
    if "/outth" not in url:
        return False
    if _has_mgmt_auth_panel(page):
        return False
    try:
        if _visible_password_count(page) > 0 and _is_visible_text(page, "请输入密码"):
            return False
    except Exception:
        pass
    return True


def _has_mgmt_auth_panel(page) -> bool:
    for selector in (".auth-panel", ".auth-mask", ".fv-auth-shell .auth-panel-main"):
        try:
            loc = page.locator(selector).first
            if loc.count() > 0 and loc.is_visible(timeout=400):
                return True
        except Exception:
            continue
    return False


def _has_classic_login_form(page) -> bool:
    selectors = [
        "input[name='j_username']",
        "input[name='username']",
        "input[id='username']",
        "input[placeholder*='账号']",
        "input[placeholder*='用户名']",
    ]
    user, _ = _first_visible(page, selectors)
    if user is None:
        return False
    pwd, _ = _first_visible(page, ["input[type='password']"])
    return pwd is not None


def _looks_like_portal_home(page) -> bool:
    title = page.title() or ""
    url = page.url or ""
    t = title.lower()
    u = url.lower()
    if "portal.innolight" not in u and ":50001" not in u:
        return False
    if _has_mgmt_auth_panel(page) or _has_classic_login_form(page):
        return False
    if "home" in t or "首页" in title or "iportal" in t:
        return True
    return _visible_password_count(page) == 0


def _wait_session_restore(page, logs: list[str], timeout: float = 15.0) -> None:
    deadline = time.time() + timeout
    saw = False
    while time.time() < deadline:
        if not _is_visible_text(page, "正在恢复登录"):
            if saw:
                logs.append("会话恢复结束")
            return
        saw = True
        time.sleep(0.4)
    logs.append("等待「正在恢复登录」超时，继续检测登录表单")


def _side_filter_loc(page):
    filter_selectors = [
        ".auth-panel-side input",
        "aside.auth-panel-side input",
        "input[placeholder*='模糊搜索']",
        "input[placeholder*='快速搜索']",
        "input[placeholder*='拼音']",
        "input[placeholder*='首字母']",
    ]
    loc, _ = _first_visible(page, filter_selectors)
    return loc


def _set_side_filter(page, keyword: str, logs: list[str] | None = None) -> bool:
    loc = _side_filter_loc(page)
    if loc is None:
        return False
    try:
        loc.click(timeout=2000)
        loc.fill(keyword or "", timeout=3000)
        time.sleep(0.2)
        if logs is not None:
            logs.append(f"侧栏搜索关键字：「{keyword or '(清空)'}」")
        return True
    except Exception:
        return False


def _collect_side_usernames(page) -> list[str]:
    try:
        names = page.evaluate(
            """() => {
              const nodes = document.querySelectorAll('button.side-item, .auth-panel-side .side-item, .side-list .side-item');
              const out = [];
              const seen = new Set();
              for (const n of nodes) {
                const t = (n.textContent || '').trim();
                if (!t || seen.has(t)) continue;
                seen.add(t);
                out.push(t);
              }
              return out;
            }"""
        )
        return [str(x) for x in (names or []) if str(x).strip()]
    except Exception:
        return []


def _click_side_username(page, name: str) -> bool:
    if not name:
        return False
    item_selectors = [
        f"button.side-item:text-is('{name}')",
        f".auth-panel-side button.side-item:text-is('{name}')",
        f"button.side-item >> text={name}",
        f".side-item:text-is('{name}')",
    ]
    for selector in item_selectors:
        try:
            loc = page.locator(selector).first
            if loc.count() > 0 and loc.is_visible(timeout=1000):
                loc.click(timeout=5000)
                return True
        except Exception:
            continue
    return False


def _read_username_field(user_loc) -> str:
    try:
        return (user_loc.input_value(timeout=1500) or "").strip()
    except Exception:
        return ""


def _username_field_matches(user_loc, expected_names: list[str]) -> bool:
    got = _read_username_field(user_loc)
    if not got:
        return False
    for name in expected_names:
        if not name:
            continue
        if got == name:
            return True
        hit, sim = best_candidate(got, [name], min_similarity=0.85)
        if hit and sim >= 0.85:
            return True
    return False


def _auth_panel_error(page) -> str:
    try:
        loc = page.locator(".auth-panel-main .auth-error").first
        if loc.count() > 0 and loc.is_visible(timeout=400):
            return (loc.inner_text(timeout=800) or "").strip()
    except Exception:
        return ""
    return ""


def _fill_el_input(loc, value: str) -> None:
    """写入 Element Plus 输入框，并触发 input/change，让 v-model 跟上。"""
    text = value or ""
    loc.click(timeout=3000)
    try:
        loc.fill("", timeout=2000)
    except Exception:
        pass
    loc.fill(text, timeout=8000)
    loc.evaluate(
        """(el, v) => {
          el.focus();
          const proto = Object.getPrototypeOf(el);
          const desc = Object.getOwnPropertyDescriptor(proto, 'value');
          if (desc && desc.set) desc.set.call(el, v);
          else el.value = v;
          el.dispatchEvent(new Event('input', { bubbles: true }));
          el.dispatchEvent(new Event('change', { bubbles: true }));
        }""",
        text,
    )


def _fill_login_field_simple(loc, value: str, label: str, logs: list[str]) -> None:
    text = (value or "").strip()
    if not text:
        raise ValueError(f"{label} 为空，无法登录")
    _fill_el_input(loc, text)
    time.sleep(0.15)
    got = _read_username_field(loc) if label != "密码" else text
    if label != "密码":
        if got != text:
            loc.click(timeout=3000)
            page = loc.page
            page.keyboard.press("Control+A")
            page.keyboard.press("Backspace")
            page.keyboard.type(text, delay=25)
            time.sleep(0.15)
            got = _read_username_field(loc)
        if got != text:
            raise RuntimeError(f"{label} 填写失败：期望「{text}」，实际「{got or '(空)'}」")
    logs.append(f"已填写{label}：{text if label != '密码' else '******'}")


def _fill_username_with_decisions(page, user_loc, candidates: list[str], logs: list[str]) -> str:
    logs.append(f"登录姓名候选决策链：{' → '.join(candidates)}")
    _set_side_filter(page, "", logs)
    time.sleep(0.15)
    all_names = _collect_side_usernames(page)
    if all_names:
        logs.append(f"已注册用户可见 {len(all_names)} 人")

    for cand in candidates:
        logs.append(f"—— 决策目标姓名「{cand}」——")
        ranked = rank_registered_names(cand, all_names, min_similarity=0.62) if all_names else []
        if ranked:
            preview = ", ".join(f"{n}({s:.2f})" for n, s in ranked[:3])
            logs.append(f"列表模糊排序 Top：{preview}")
        click_targets = []
        for n, _s in ranked:
            if n not in click_targets:
                click_targets.append(n)
        if cand not in click_targets:
            click_targets.insert(0, cand)

        for target in click_targets[:4]:
            logs.append(f"策略A 精确点选「{target}」")
            _set_side_filter(page, "", None)
            if _click_side_username(page, target):
                time.sleep(0.15)
                if _username_field_matches(user_loc, [target, cand]):
                    logs.append(f"策略A 成功：点选「{target}」")
                    return _read_username_field(user_loc) or target
                logs.append("策略A 点选后姓名框未同步，回退")
            else:
                logs.append("策略A 未找到该按钮，回退")

        filter_keys = [cand]
        if len(cand) >= 2:
            filter_keys.extend([cand[-2:], cand[:2]])
        for key in filter_keys:
            logs.append(f"策略B 侧栏搜索「{key}」后再点选")
            _set_side_filter(page, key, logs)
            time.sleep(0.2)
            filtered = _collect_side_usernames(page)
            ranked_f = rank_registered_names(cand, filtered, min_similarity=0.55) if filtered else []
            targets = [n for n, _ in ranked_f] or filtered[:3] or [cand]
            for target in targets[:4]:
                if _click_side_username(page, target):
                    time.sleep(0.15)
                    if _username_field_matches(user_loc, [target, cand]):
                        logs.append(f"策略B 成功：搜索「{key}」点选「{target}」")
                        return _read_username_field(user_loc) or target
                    logs.append(f"策略B 点选「{target}」后未同步，回退")
            logs.append(f"策略B 关键字「{key}」失败，回退")

        logs.append("策略C 全量列表模糊重扫")
        _set_side_filter(page, "", logs)
        time.sleep(0.15)
        all_names = _collect_side_usernames(page) or all_names
        ranked = rank_registered_names(cand, all_names, min_similarity=0.58)
        for target, sim in ranked[:5]:
            logs.append(f"策略C 尝试「{target}」(sim={sim:.2f})")
            if _click_side_username(page, target):
                time.sleep(0.15)
                if _username_field_matches(user_loc, [target, cand]):
                    logs.append(f"策略C 成功：模糊点选「{target}」")
                    return _read_username_field(user_loc) or target
        logs.append("策略C 失败，回退到手填")

        fill_name = ranked[0][0] if ranked else cand
        logs.append(f"策略D 左侧手填「{fill_name}」")
        try:
            _fill_login_field_simple(user_loc, fill_name, "姓名/账号", logs)
            if _username_field_matches(user_loc, [fill_name, cand]):
                logs.append(f"策略D 成功：手填「{fill_name}」")
                return fill_name
        except Exception as exc:
            logs.append(f"策略D 失败：{exc}")
            continue

    raise LookupError(f"所有姓名策略均失败，候选={candidates}")


def page_state() -> dict[str, Any]:
    page = _require_page()
    title = page.title() or ""
    url = page.url or ""
    items = _collect_snapshot(page)
    texts = " ".join(str(el.get("text") or "") for el in items)
    blob = f"{title} {url} {texts}".lower()
    login_markers = ("登录", "login", "用户名", "password", "密码")
    app_markers = (
        "icord",
        "iportal",
        "退出",
        "logout",
        "首页",
        "home",
        "生产",
        "工单",
        "外发泰国",
        "outth",
        "管理中心",
        "文件库",
        "清单操作",
        "加入至待办",
    )
    blocking = _blocking_login_ui(page)
    looks_like_app = (not blocking) and any(x.lower() in blob for x in app_markers)
    looks_like_login = blocking or (
        (not looks_like_app) and any(x.lower() in blob for x in login_markers) and _visible_password_count(page) > 0
    )
    looks_logged_in = (not blocking) and (
        looks_like_app or (any(x.lower() in blob for x in ("已登录",)) and not looks_like_login)
    )
    return {
        "success": True,
        "url": url,
        "title": title,
        "loggedIn": looks_logged_in,
        "loginRequired": looks_like_login and not looks_logged_in,
        "elementCount": len(items),
    }


def _first_visible(page, selectors: list[str]):
    for selector in selectors:
        loc = page.locator(selector).first
        try:
            if loc.count() > 0 and loc.is_visible(timeout=1500):
                return loc, selector
        except Exception:
            continue
    return None, None


def login_if_needed(username: str, password_credential_id: str) -> dict[str, Any]:
    page = _require_page()
    logs: list[str] = []
    candidates = login_name_candidates(username)
    _dismiss_chrome_password_ui(page, logs)

    if _looks_like_portal_home(page):
        state = page_state()
        logs.append(f"检测到 iPortal 已登录首页（title={state.get('title')}），跳过登录")
        return {"success": True, "skipped": True, "reason": "portal home already", "logs": logs, **state}

    _wait_session_restore(page, logs)
    if _looks_like_portal_home(page):
        state = page_state()
        logs.append("会话恢复后已是 iPortal 首页，跳过登录")
        return {"success": True, "skipped": True, "reason": "portal home after restore", "logs": logs, **state}

    state = page_state()
    if _outth_business_ready(page) or (state.get("loggedIn") and not state.get("loginRequired")):
        logs.append("检测到已登录（台账已打开或无登录遮罩），跳过登录")
        return {"success": True, "skipped": True, "reason": "already logged in", "logs": logs, **state}

    mgmt = _has_mgmt_auth_panel(page)
    logs.append("检测到需要登录（" + ("管理中心/文件库遮罩" if mgmt else "传统登录表单") + "）")
    if mgmt:
        try:
            _reset_chrome_zoom_100(page, logs)
        except Exception:
            pass
        # 只认左侧姓名/密码。右侧搜索框文案含「姓名」，不能用宽选择器，否则会把账号填进用户列表。
        user_selectors = [
            ".auth-panel-main input[placeholder='姓名']",
            ".auth-panel-main input[placeholder*='真实姓名']",
        ]
        pass_selectors = [
            ".auth-panel-main input[placeholder='请输入密码']",
            ".auth-panel-main input[type='password']",
        ]
    else:
        user_selectors = [
            "input[name='j_username']",
            "input[name='username']",
            "input[name='user']",
            "input[id*='user' i]",
            "input[placeholder*='账号']",
            "input[placeholder*='用户']",
            "input[type='text']",
            "input[type='email']",
        ]
        pass_selectors = ["input[type='password']"]

    user_loc = pass_loc = None
    user_sel = pass_sel = None
    form_deadline = time.time() + 6.0
    while time.time() < form_deadline:
        if _looks_like_portal_home(page):
            refreshed = page_state()
            logs.append("等待登录表单时页面已进入 iPortal 首页，跳过登录")
            return {"success": True, "skipped": True, "reason": "portal home while waiting form", "logs": logs, **refreshed}
        user_loc, user_sel = _first_visible(page, user_selectors)
        pass_loc, pass_sel = _first_visible(page, pass_selectors)
        if user_loc is not None and pass_loc is not None:
            break
        refreshed = page_state()
        if refreshed.get("loggedIn") and not refreshed.get("loginRequired"):
            logs.append("等待表单时确认已登录，跳过登录")
            return {"success": True, "skipped": True, "reason": "already logged in", "logs": logs, **refreshed}
        time.sleep(0.35)
    if user_loc is None or pass_loc is None:
        refreshed = page_state()
        if _looks_like_portal_home(page) or _outth_business_ready(page) or (refreshed.get("loggedIn") and not refreshed.get("loginRequired")):
            logs.append("未找到登录表单，但页面已是业务页，跳过登录")
            return {"success": True, "skipped": True, "reason": "no form but logged in", "logs": logs, **refreshed}
        raise LookupError("login form not found")

    password = get_secret(password_credential_id)

    if mgmt:
        fixed_user = (username or "").strip() or "赖金荣"
        logs.append(f"管理中心登录：只填左侧姓名「{fixed_user}」，不点右侧用户列表")
        _fill_login_field_simple(user_loc, fixed_user, "姓名/账号", logs)
        got = _read_username_field(user_loc)
        if got != fixed_user:
            logs.append(f"姓名框被改成「{got}」，强制改回「{fixed_user}」")
            _fill_login_field_simple(user_loc, fixed_user, "姓名/账号", logs)
        _fill_login_field_simple(pass_loc, password, "密码", logs)
        submit_loc = page.locator(".auth-panel-main button.auth-btn").first
        submit_sel = ".auth-panel-main button.auth-btn"
        try:
            if submit_loc.count() <= 0:
                submit_loc = None
        except Exception:
            submit_loc = None
        if submit_loc is not None:
            logs.append("点击左侧「登录」（脚本点击，避免点到右侧用户）")
            submit_loc.evaluate("el => el.click()")
        else:
            logs.append("未找到左侧登录按钮，回退 Enter")
            pass_loc.press("Enter")
        try:
            page.wait_for_load_state("networkidle", timeout=12000)
        except Exception:
            pass
        time.sleep(1.0)
        _dismiss_chrome_password_ui(page, logs)
        if _blocking_login_ui(page):
            again = _read_username_field(user_loc)
            panel_error = _auth_panel_error(page)
            if again != fixed_user:
                logs.append(f"提交后姓名变成「{again}」，再次只填左侧「{fixed_user}」")
                _fill_login_field_simple(user_loc, fixed_user, "姓名/账号", logs)
                _fill_login_field_simple(pass_loc, password, "密码", logs)
                if submit_loc is not None:
                    submit_loc.evaluate("el => el.click()")
                time.sleep(1.0)
                panel_error = _auth_panel_error(page) or panel_error
            if _blocking_login_ui(page):
                detail = f"：{panel_error}" if panel_error else ""
                raise RuntimeError(f"管理中心登录失败 user={fixed_user}{detail}")
        after = page_state()
        if _blocking_login_ui(page):
            panel_error = _auth_panel_error(page)
            detail = f"：{panel_error}" if panel_error else ""
            raise RuntimeError(f"管理中心登录后仍见登录遮罩 user={fixed_user}{detail}")
        logs.append(f"登录成功（固定账号「{fixed_user}」）")
        return {
            "success": True,
            "skipped": False,
            "username": fixed_user,
            "usernameSelector": user_sel,
            "passwordSelector": pass_sel,
            "submitSelector": submit_sel,
            "logs": logs,
            **after,
        }

    chosen_name = (username or "").strip() or (candidates[0] if candidates else "")
    logs.append(f"传统登录表单：填写账号「{chosen_name}」")
    _fill_login_field_simple(user_loc, chosen_name, "姓名/账号", logs)
    _fill_login_field_simple(pass_loc, password, "密码", logs)
    submit_loc, submit_sel = _first_visible(
        page,
        [
            "button[type='submit']",
            "input[type='submit']",
            "button:has-text('登录')",
            "button:has-text('Login')",
            "input[value='登录']",
        ],
    )
    if submit_loc is not None:
        logs.append("点击「登录」提交")
        submit_loc.click(timeout=10000)
    else:
        page.keyboard.press("Enter")
    try:
        page.wait_for_load_state("networkidle", timeout=12000)
    except Exception:
        pass
    time.sleep(1.0)
    _dismiss_chrome_password_ui(page, logs)
    wait_until = time.time() + 10.0
    while time.time() < wait_until:
        if _looks_like_portal_home(page) or (page_state().get("loggedIn") and not page_state().get("loginRequired")):
            break
        if _has_classic_login_form(page):
            time.sleep(0.35)
            continue
        break
    after = page_state()
    if after.get("loginRequired") and not _looks_like_portal_home(page):
        raise RuntimeError("login still required after submit")
    logs.append("登录提交完成")
    return {
        "success": True,
        "skipped": False,
        "username": chosen_name,
        "usernameSelector": user_sel,
        "passwordSelector": pass_sel,
        "submitSelector": submit_sel,
        "logs": logs,
        **after,
    }


def _is_visible_text(page, text: str, fuzzy: bool = True) -> bool:
    for root in _roots(page):
        loc, _ = _find_text_locator(root, text, exact=False, fuzzy=fuzzy)
        if loc is None:
            continue
        try:
            if loc.is_visible(timeout=600 if not fuzzy else 1000):
                return True
        except Exception:
            continue
    return False


def navigate_sidebar_menu(parent_text: str, child_text: str) -> dict[str, Any]:
    page = _require_page()
    logs: list[str] = []
    expanded = False
    if not _is_visible_text(page, child_text):
        logs.append(f"子菜单「{child_text}」未展开，侧栏滚动查找并点击「{parent_text}」")
        _click_text_in_roots(page, parent_text, exact=False, sidebar_only=True, logs=logs)
        expanded = True
        time.sleep(1.0)
    else:
        logs.append(f"子菜单「{child_text}」已在页面上可见")
    # 子项优先侧栏滚动；失败再全页点（兼容新标签/非侧栏入口）
    try:
        result = _click_text_in_roots(page, child_text, exact=False, sidebar_only=True, logs=logs)
    except LookupError:
        result = _click_text_in_roots(page, child_text, exact=False, sidebar_only=False, logs=logs)
    try:
        page.wait_for_load_state("networkidle", timeout=10000)
    except Exception:
        pass
    time.sleep(1.0)
    logs.append(f"已进入菜单页面：{page.title() or child_text}")
    return {"success": True, "parent": parent_text, "child": child_text, "expanded": expanded, "logs": logs, **result}


def switch_tab_by_url(url_fragment: str) -> dict[str, Any]:
    """切到 URL 含片段的标签；WMS 场景下拒绝退回查询页，优先导出/新标签。"""
    page = _require_page()
    logs: list[str] = []
    fragment = (url_fragment or "").strip().lower()
    if not fragment:
        raise ValueError("url fragment required")
    frags = [f.strip() for f in fragment.replace("|", ",").split(",") if f.strip()]

    def _match_by_frag() -> Any | None:
        for candidate in reversed(list(page.context.pages)):
            try:
                current = (candidate.url or "").lower()
            except Exception:
                continue
            if any(f in current for f in frags):
                return candidate
            if _page_has_export_button(candidate):
                return candidate
        return None

    matched = _match_by_frag()
    if matched is None:
        deadline = time.time() + 10.0
        while time.time() < deadline and matched is None:
            matched = _match_by_frag()
            if matched is not None:
                break
            picked = _pick_export_or_newest_tab(page, logs=logs)
            if picked is not None:
                try:
                    purl = (picked.url or "").lower()
                except Exception:
                    purl = ""
                if not _url_looks_like_query_or_home(purl) or _page_has_export_button(picked):
                    matched = picked
                    break
            time.sleep(0.35)

    if matched is None:
        raise LookupError(f"no browser tab contains: {url_fragment}")
    try:
        murl = (matched.url or "").lower()
    except Exception:
        murl = ""
    if _url_looks_like_query_or_home(murl) and not _page_has_export_button(matched):
        better = _pick_export_or_newest_tab(page, exclude={matched}, logs=logs)
        if better is not None and better != matched:
            logs.append("拒绝切回查询页，改选导出/新标签")
            matched = better

    _focus_browser_page(matched, logs)
    try:
        matched.wait_for_load_state("domcontentloaded", timeout=10000)
    except Exception:
        pass
    logs.append(f"已切换到标签页：{matched.title() or matched.url}")
    return {"success": True, "url": matched.url, "title": matched.title(), "fragment": url_fragment, "logs": logs}


def click_and_download(text: str, directory: str | None = None, pattern: str = "*.xlsx", timeout: float = 90.0) -> dict[str, Any]:
    with _download_lock:
        return _click_and_download_locked(text, directory, pattern, timeout)


def _click_and_download_locked(text: str, directory: str | None, pattern: str, timeout: float) -> dict[str, Any]:
    """点击导出并拿文件。

    WMS「导出All库存」常走 ASP.NET postback：Playwright 的 download 事件可能不触发，
    但文件会落到用户 Downloads（常为 UUID 无扩展名）。因此：
    1) CDP 强制 downloadPath 到任务目录；
    2) 只点一次按钮；
    3) 短等 download 事件；
    4) 同时轮询任务目录 + 用户 Downloads（不依赖扩展名）。
    外发泰国等文案按钮仍走文案变体匹配。
    """
    logs: list[str] = []
    page = _ensure_on_export_tab(logs)
    download_dir = Path(directory) if directory else (_download_dir or _default_download_dir())
    download_dir.mkdir(parents=True, exist_ok=True)
    assert_safe_path(download_dir)
    watch_dirs = _watch_download_dirs(download_dir)
    _enable_cdp_downloads(page, download_dir, logs)
    logs.append("watch_dirs=" + ";".join(str(d) for d in watch_dirs))

    def _file_key(p: Path) -> str:
        try:
            return str(p.resolve()).lower()
        except Exception:
            return str(p).lower()

    def _snapshot() -> dict[str, tuple[float, int]]:
        out: dict[str, tuple[float, int]] = {}
        for root in watch_dirs:
            try:
                it = root.iterdir()
            except Exception:
                continue
            for p in it:
                if not p.is_file():
                    continue
                name = p.name
                if name.endswith(".crdownload") or name.endswith(".tmp") or name.endswith(".partial"):
                    continue
                try:
                    st = p.stat()
                    out[_file_key(p)] = (st.st_mtime, st.st_size)
                except OSError:
                    continue
        return out

    def _pick_new(before: dict[str, tuple[float, int]]) -> Path | None:
        candidates: list[Path] = []
        for root in watch_dirs:
            try:
                it = root.iterdir()
            except Exception:
                continue
            for p in it:
                if not p.is_file():
                    continue
                name = p.name
                if name.endswith(".crdownload") or name.endswith(".tmp") or name.endswith(".partial"):
                    continue
                try:
                    st = p.stat()
                except OSError:
                    continue
                if st.st_size <= 0:
                    continue
                key = _file_key(p)
                prev = before.get(key)
                if prev is None or st.st_mtime > prev[0] + 0.05 or st.st_size != prev[1]:
                    candidates.append(p)
        if not candidates:
            return None
        pat = (pattern or "*").lower()
        matched = [p for p in candidates if fnmatch.fnmatch(p.name.lower(), pat)]
        if not matched and pat not in {"*", "*.*"}:
            matched = [
                p
                for p in candidates
                if ("." not in p.name)
                or p.name.lower().startswith("store_")
                or p.suffix.lower() in {".xlsx", ".xls", ".csv", ".bin"}
            ]
        pool = matched or candidates
        return max(pool, key=lambda p: (p.stat().st_mtime, p.stat().st_size))

    def _wait_new_file(before: dict[str, tuple[float, int]], wait_s: float) -> Path | None:
        deadline = time.time() + max(wait_s, 1.0)
        stable: Path | None = None
        stable_size = -1
        stable_hits = 0
        while time.time() < deadline:
            hit = _pick_new(before)
            if hit is not None:
                try:
                    size = hit.stat().st_size
                except OSError:
                    size = -1
                if hit == stable and size == stable_size and size > 0:
                    stable_hits += 1
                    need = 2 if size < 1_000_000 else 3
                    if stable_hits >= need:
                        return hit
                else:
                    stable = hit
                    stable_size = size
                    stable_hits = 0
            time.sleep(0.4)
        return _pick_new(before)

    needle = (text or "").strip()
    logs.append(f"download_dir={download_dir}")
    logs.append(f"pattern={pattern}")
    try:
        logs.append(f"export_tab={page.url}")
    except Exception:
        pass

    loc = None
    used_selector = ""
    preferred_selectors = [
        "#btnExportSpecial",
        "input#btnExportSpecial",
        "input[name='btnExportSpecial']",
        "input[value='导出All库存']",
        "input[value*='导出'][value*='库存']",
        "xpath=//input[@id='btnExportSpecial' or @name='btnExportSpecial']",
        f"xpath=//input[@value='{needle}']" if needle else "",
        "xpath=//input[contains(@value,'导出') and contains(@value,'库存')]",
        f"xpath=//button[normalize-space()='{needle}']" if needle else "",
        f"xpath=//a[normalize-space()='{needle}']" if needle else "",
        f"xpath=//*[normalize-space()='{needle}']" if needle else "",
    ]
    preferred_selectors = [s for s in preferred_selectors if s]

    find_deadline = time.time() + 8.0
    while time.time() < find_deadline and loc is None:
        if _page_looks_like_aspnet_error(page):
            page = _recover_export_tab_from_error(page, logs)
        for root in _roots(page):
            for sel in preferred_selectors:
                try:
                    cand = root.locator(sel).first
                    if cand.count() > 0 and cand.is_visible(timeout=500):
                        loc = cand
                        used_selector = sel
                        break
                except Exception:
                    continue
            if loc is not None:
                break
            if needle:
                try:
                    exact = root.get_by_text(needle, exact=True)
                    if exact.count() > 0:
                        loc = exact.first
                        used_selector = f"get_by_text:{needle}"
                        break
                except Exception:
                    pass
        if loc is None:
            time.sleep(0.4)

    # 外发泰国等：文案变体
    if loc is None:
        variants: list[str] = []
        for item in [text, "开始导出", "Excel导出", "导出Excel", "Excel 导出", "导出"]:
            if item and item not in variants:
                variants.append(item)
        for button_text in variants:
            for root in _roots(page):
                found, matched = _find_text_locator(root, button_text, exact=False, fuzzy=True)
                if found is not None:
                    loc = found
                    used_selector = f"text:{matched or button_text}"
                    needle = matched or button_text
                    break
            if loc is not None:
                break

    if loc is None:
        for root in _roots(page):
            found, _matched = _find_text_locator(root, needle, exact=False, fuzzy=False)
            if found is not None:
                loc = found
                used_selector = "fuzzy_text"
                break
    if loc is None:
        if _page_looks_like_aspnet_error(page):
            raise RuntimeError(
                "找不到导出按钮：当前是 ASP.NET 黄页（服务端 Temp xlsx 被占用），"
                "请关闭占用后重试；与 OCR/「All」无关"
            )
        raise RuntimeError(f"找不到导出按钮：{text}")
    logs.append(f"定位导出按钮：{used_selector or needle}")

    before = _snapshot()
    event_timeout_ms = int(min(max(8.0, min(float(timeout), 12.0)), 12.0) * 1000)
    last_error: Exception | None = None
    clicked = False

    try:
        with page.expect_download(timeout=event_timeout_ms) as download_info:
            loc.click(timeout=8000)
            clicked = True
        download = download_info.value
        suggested = download.suggested_filename or f"export_{int(time.time())}.xls"
        target = download_dir / suggested
        download.save_as(str(target))
        logs.append(f"download_event -> {target.name}")
        return {
            "success": True,
            "path": str(target.resolve()),
            "filename": suggested,
            "method": "download_event",
            "logs": logs,
        }
    except Exception as exc:
        last_error = exc
        logs.append(f"download_event 未捕获（仅目录轮询，不再点击）：{exc}")
        if not clicked:
            try:
                loc.click(timeout=8000)
                clicked = True
                logs.append("首次补点导出按钮")
            except Exception as exc2:
                last_error = exc2
                logs.append(f"首次点击失败：{exc2}")

    poll_wait = min(max(float(timeout) - 8.0, 20.0), 60.0)
    newest = _wait_new_file(before, poll_wait)
    if newest is not None:
        final = _normalize_downloaded_file(newest, download_dir)
        logs.append(f"directory_poll -> {newest} ({newest.stat().st_size} bytes) => {final}")
        return {
            "success": True,
            "path": str(final.resolve()),
            "filename": final.name,
            "method": "directory_poll",
            "logs": logs,
        }

    if _page_looks_like_aspnet_error(page):
        raise RuntimeError(
            "导出后出现 ASP.NET 黄页：服务端 Temp xlsx 正被另一进程占用"
            f"（请勿并发点导出）。logs={logs}"
        )
    raise RuntimeError(
        f"download failed for button {text}: 已点击但未在监控目录发现新文件"
        f"；{last_error}; logs={logs}"
    )


def open_downloaded_file(path: str) -> dict[str, Any]:
    target = assert_safe_path(path)
    if not target.is_file():
        raise FileNotFoundError(f"file not found: {target}")
    if sys.platform.startswith("win"):
        os.startfile(str(target))
        return {"success": True, "path": str(target), "opened": True, "logs": [f"已用系统默认程序打开文件：{target.name}"]}
    # Linux Scheme B：无桌面时不强制打开，仅记录路径
    try:
        import subprocess

        subprocess.Popen(["xdg-open", str(target)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        return {"success": True, "path": str(target), "opened": True, "logs": [f"已尝试用 xdg-open 打开：{target.name}"]}
    except Exception:
        return {
            "success": True,
            "path": str(target),
            "opened": False,
            "logs": [f"文件已就绪（未打开桌面程序）：{target}"],
        }


def fetch_icord_cookies(
    username: str = "jinrong.lai",
    password_credential_id: str = "IPORTAL_PASSWORD",
    portal_url: str = "https://portal.innolight.com:50001/go/iCoRD",
) -> dict[str, Any]:
    import sys
    from pathlib import Path

    root = Path(__file__).resolve().parents[2]
    if str(root) not in sys.path:
        sys.path.insert(0, str(root))
    from common.icord_cookie_fetch import fetch_icord_cookies as _fetch_shared

    return _fetch_shared(username, get_secret(password_credential_id), portal_url)


def _click_xy(page, x: float, y: float) -> None:
    page.mouse.click(float(x), float(y))


def _set_page_zoom(page, zoom: float, logs: list[str] | None = None) -> dict[str, Any]:
    z = float(zoom)
    pct = int(round(z * 100))
    result: dict[str, Any] = {"zoom": z}
    try:
        page.evaluate(
            """(zv) => {
              try { document.documentElement.style.zoom = String(zv); } catch (e) {}
              try { document.body.style.zoom = String(zv); } catch (e) {}
            }""",
            z,
        )
        result["cssZoom"] = True
    except Exception as exc:
        result["cssZoom"] = False
        result["cssError"] = str(exc)
    try:
        session = page.context.new_cdp_session(page)
        session.send("Emulation.setPageScaleFactor", {"pageScaleFactor": z})
        result["cdpScale"] = True
    except Exception as exc:
        result["cdpScale"] = False
        result["cdpError"] = str(exc)
    try:
        page.keyboard.press("Control+0")
        time.sleep(0.1)
        steps = 5 if abs(z - 0.5) < 0.03 else (3 if abs(z - 0.75) < 0.03 else 0)
        for _ in range(steps):
            page.keyboard.press("Control+-")
            time.sleep(0.08)
        result["keyboardZoom"] = True
        result["keyboardSteps"] = steps
    except Exception as exc:
        result["keyboardZoom"] = False
        result["keyboardError"] = str(exc)
    if logs is not None:
        logs.append(f"页面缩放调整为 {pct}%")
    return result


def _maximize_via_cdp(page) -> dict[str, Any]:
    try:
        session = page.context.new_cdp_session(page)
        window_id = None
        try:
            target = session.send("Target.getTargetInfo")
            target_id = (target.get("targetInfo") or {}).get("targetId")
            if target_id:
                info = session.send("Browser.getWindowForTarget", {"targetId": target_id})
                window_id = info.get("windowId")
        except Exception:
            pass
        if window_id is None:
            try:
                info = session.send("Browser.getWindowForTarget")
                window_id = info.get("windowId")
            except Exception:
                window_id = None
        if window_id is None:
            return {"success": False, "method": "cdp_maximized", "error": "no windowId"}
        session.send(
            "Browser.setWindowBounds",
            {"windowId": window_id, "bounds": {"windowState": "maximized"}},
        )
        return {"success": True, "method": "cdp_maximized", "windowId": window_id}
    except Exception as exc:
        return {"success": False, "method": "cdp_maximized", "error": str(exc)}


def _collapse_all_sidebar_menus(page, logs: list[str]) -> int:
    collapsed = 0
    js = """
() => {
  const SIDEBAR_MAX_X = 520;
  const visible = (el) => {
    const r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) return false;
    const st = window.getComputedStyle(el);
    if (st.display === 'none' || st.visibility === 'hidden') return false;
    return r.left <= SIDEBAR_MAX_X;
  };
  const isExpandedHost = (host) => {
    const aria = (host.getAttribute('aria-expanded') || '').toLowerCase();
    if (aria === 'true') return true;
    if (aria === 'false') return false;
    const cls = String(host.className || '');
    if (/is-opened|is-open|is-expanded|expanded/i.test(cls) && !/collapsed/i.test(cls)) return true;
    return false;
  };
  const rows = [];
  const nodes = document.querySelectorAll(
    '.el-sub-menu.is-opened, .el-submenu.is-opened, .ant-menu-submenu-open, [aria-expanded="true"], [class*="sub-menu" i].is-opened, [class*="submenu" i].is-opened'
  );
  nodes.forEach((host) => {
    if (!visible(host)) return;
    if (!isExpandedHost(host) && host.getAttribute('aria-expanded') !== 'true') return;
    const title = host.querySelector(
      '.el-sub-menu__title, .el-submenu__title, .ant-menu-submenu-title, [class*="sub-menu__title" i], [class*="submenu-title" i]'
    ) || host;
    const arrow = title.querySelector('[class*="arrow" i], [class*="caret" i], i, svg');
    const target = arrow || title;
    const r = target.getBoundingClientRect();
    if (r.width < 2 || r.height < 2 || r.left > SIDEBAR_MAX_X) return;
    rows.push({ x: r.left + r.width / 2, y: r.top + r.height / 2 });
  });
  return rows;
}
"""
    for root in _roots(page):
        try:
            points = root.evaluate(js) or []
        except Exception:
            continue
        for pt in reversed(points):
            try:
                _click_xy(page, pt["x"], pt["y"])
                collapsed += 1
                time.sleep(0.25)
            except Exception:
                continue
        if points:
            break
    if collapsed:
        logs.append(f"侧栏已全部折叠（点击 {collapsed} 个展开项）")
        time.sleep(0.35)
    else:
        logs.append("侧栏无需折叠或已是全折叠")
    return collapsed


def prepare_icord_home() -> dict[str, Any]:
    """与 Windows executor 对齐：切到 iCoRD 标签、最大化、折叠侧栏、缩放到 50%。"""
    global _page
    page = _require_page()
    logs: list[str] = []
    try:
        for candidate in page.context.pages:
            title = (candidate.title() or "").lower()
            url = (candidate.url or "").lower()
            if "icord" in title or "icord" in url:
                _page = candidate
                page = candidate
                try:
                    candidate.bring_to_front()
                except Exception:
                    pass
                logs.append(f"已切到 iCoRD 标签：{candidate.title() or candidate.url}")
                break
    except Exception:
        pass

    r0 = _maximize_via_cdp(page)
    if r0.get("success"):
        logs.append("自动化窗口已最大化（未操作其它浏览器）")
    else:
        logs.append(f"最大化跳过/失败：{r0.get('error') or r0.get('method')}")
    time.sleep(0.12)
    _collapse_all_sidebar_menus(page, logs)
    zoom_info = _set_page_zoom(page, 0.5, logs)
    time.sleep(0.3)
    return {
        "success": True,
        "logs": logs,
        "zoom": 0.5,
        "zoomDetail": zoom_info,
        "url": getattr(page, "url", None),
        "title": page.title() if hasattr(page, "title") else None,
    }


# ---------- WMS server21（与 windows-executor 对齐，供 Scheme B Ubuntu 本机跑）----------


def _url_looks_like_query_or_home(url: str) -> bool:
    u = (url or "").lower()
    return any(
        x in u
        for x in (
            "default.aspx",
            "qmcslogin",
            "whpartstorequery",
            "warehouse management",
        )
    )


def _url_looks_like_export_tab(url: str) -> bool:
    u = (url or "").lower()
    return any(
        x in u
        for x in (
            "partstraceability",
            "parts_traceability",
            "traceability",
            "shopfloormanage",
            "shopfloor",
            "materialdetail",
            "partstoreinfo",
        )
    )


def _page_has_export_button(candidate) -> bool:
    try:
        selectors = [
            "#btnExportSpecial",
            "input#btnExportSpecial",
            "input[name='btnExportSpecial']",
            "input[value='导出All库存']",
            "input[value*='导出'][value*='库存']",
            "xpath=//input[@value='导出All库存']",
            "xpath=//input[contains(@value,'导出') and contains(@value,'库存')]",
            "xpath=//*[normalize-space()='导出All库存']",
        ]
        for root in [candidate] + list(getattr(candidate, "frames", []) or []):
            for sel in selectors:
                try:
                    loc = root.locator(sel).first
                    if loc.count() > 0 and loc.is_visible(timeout=350):
                        return True
                except Exception:
                    continue
    except Exception:
        return False
    return False


def _page_looks_like_aspnet_error(candidate) -> bool:
    """WMS 导出失败时常整页变成 ASP.NET 黄页，此时已无导出按钮。"""
    try:
        title = ""
        try:
            title = (candidate.title() or "").lower()
        except Exception:
            pass
        if "server error" in title or "runtime error" in title:
            return True
        body = ""
        try:
            body = (candidate.locator("body").inner_text(timeout=1500) or "")[:4000]
        except Exception:
            try:
                body = (candidate.content() or "")[:6000]
            except Exception:
                body = ""
        blob = body.lower()
        markers = (
            "server error in '/' application",
            "server error in '/'",
            "runtime error",
            "system.io.ioexception",
            "正由另一进程使用",
            "无法访问该文件",
            "btnexportspecial_click",
            "未将对象引用设置到对象的实例",
            "object reference not set",
        )
        return any(m in blob for m in markers)
    except Exception:
        return False


def _recover_export_tab_from_error(page, logs: list[str] | None = None) -> Any:
    """黄页时回退/刷新，恢复到带「导出All库存」的物料追溯页。"""
    if page is None or not _page_looks_like_aspnet_error(page):
        return page
    if logs is not None:
        logs.append("检测到 ASP.NET 黄页（上次导出可能文件占用），尝试恢复")
    for action in ("back", "reload"):
        try:
            if action == "back":
                page.go_back(wait_until="domcontentloaded", timeout=15000)
            else:
                page.reload(wait_until="domcontentloaded", timeout=15000)
            time.sleep(0.8)
            if _page_has_export_button(page) and not _page_looks_like_aspnet_error(page):
                if logs is not None:
                    logs.append(f"黄页已恢复（{action}），导出按钮可见")
                return page
        except Exception as exc:
            if logs is not None:
                logs.append(f"黄页恢复 {action} 失败：{exc}")
    picked = _pick_export_or_newest_tab(page, exclude={page}, logs=logs)
    if picked is not None and picked != page and _page_has_export_button(picked):
        return _focus_browser_page(picked, logs)
    return page


def _ensure_on_export_tab(logs: list[str] | None = None) -> Any:
    """下载前确保停在「导出All库存」所在标签，绝不退回查询页。"""
    page = _require_page()
    if _page_looks_like_aspnet_error(page):
        page = _recover_export_tab_from_error(page, logs)
    if _page_has_export_button(page):
        if logs is not None:
            logs.append("当前标签已有「导出All库存」，保持不动")
        return page
    picked = _pick_export_or_newest_tab(page, logs=logs)
    if picked is None:
        return page
    page = _focus_browser_page(picked, logs)
    if _page_looks_like_aspnet_error(page):
        page = _recover_export_tab_from_error(page, logs)
    return page


def _focus_browser_page(candidate, logs: list[str] | None = None) -> Any:
    global _page
    if candidate is None:
        raise RuntimeError("target page is None")
    try:
        candidate.bring_to_front()
    except Exception:
        pass
    _page = candidate
    if logs is not None:
        try:
            logs.append(f"已聚焦标签：{candidate.url}")
        except Exception:
            logs.append("已聚焦标签")
    return candidate


def _pick_export_or_newest_tab(anchor_page, *, exclude=None, logs: list[str] | None = None):
    exclude = exclude or set()
    try:
        pages = list(anchor_page.context.pages)
    except Exception:
        pages = []
    if not pages and _page is not None:
        try:
            pages = list(_page.context.pages)
        except Exception:
            pages = []

    scored: list[tuple[int, Any]] = []
    for cand in pages:
        if cand in exclude:
            continue
        try:
            url = cand.url or ""
        except Exception:
            continue
        score = 0
        if _page_has_export_button(cand):
            score += 100
        if _url_looks_like_export_tab(url):
            score += 50
        if not _url_looks_like_query_or_home(url):
            score += 10
        if "about:blank" in (url or "").lower():
            score -= 20
        scored.append((score, cand))

    if not scored:
        return None
    scored.sort(key=lambda x: x[0], reverse=True)
    best_score, best = scored[0]
    if best_score <= 0:
        for cand in reversed(pages):
            if cand in exclude:
                continue
            try:
                url = cand.url or ""
            except Exception:
                continue
            if not _url_looks_like_query_or_home(url):
                best = cand
                break
        else:
            best = pages[-1]
    if logs is not None:
        try:
            logs.append(f"选中标签 score={best_score} url={best.url}")
        except Exception:
            pass
    return best


def frame_goto(frame_name: str, url: str) -> dict[str, Any]:
    """在指定 iframe（如 main）内打开 URL，保持 frameset 登录态。"""
    page = _require_page()
    name = (frame_name or "").strip() or "main"
    target = (url or "").strip()
    if not target:
        raise ValueError("url required")
    frame = page.frame(name=name)
    if frame is None:
        for fr in page.frames:
            if (fr.name or "").lower() == name.lower():
                frame = fr
                break
    if frame is None:
        raise LookupError(f"frame not found: {name}; frames={[f.name for f in page.frames]}")
    frame.goto(target, wait_until="domcontentloaded", timeout=45000)
    try:
        frame.wait_for_load_state("networkidle", timeout=8000)
    except Exception:
        pass
    time.sleep(0.5)
    return {
        "success": True,
        "frame": name,
        "url": frame.url,
        "logs": [f"已在 frame「{name}」打开 {frame.url}"],
    }


def _find_select_near_label(page, label: str):
    label = (label or "").strip()
    if not label:
        return None, ""
    selectors = [
        f"xpath=//*[normalize-space()='{label}' or normalize-space()='{label}：' or normalize-space()='{label}:']"
        f"/following::select[1]",
        f"xpath=//*[contains(normalize-space(),'{label}')]/following::select[1]",
        f"xpath=//td[contains(normalize-space(),'{label}')]/following-sibling::td[1]//select",
        f"xpath=//label[contains(normalize-space(),'{label}')]/following::select[1]",
        f"select[name*='{label}' i]",
        f"select[id*='{label}' i]",
    ]
    if label.lower() in {"fac", "factory", "plant"}:
        selectors = [
            "select[name*='fac' i]",
            "select[id*='fac' i]",
            "xpath=//*[normalize-space()='fac' or normalize-space()='Fac' or normalize-space()='FAC']"
            "/following::select[1]",
        ] + selectors
    for root in _roots(page):
        for selector in selectors:
            try:
                loc = root.locator(selector).first
                if loc.count() > 0 and loc.is_visible(timeout=600):
                    return loc, selector
            except Exception:
                continue
    return None, ""


def _select_current_text(loc) -> str:
    try:
        return (
            loc.evaluate(
                """(el) => {
              if (!el || el.tagName !== 'SELECT') return '';
              const opt = el.options[el.selectedIndex];
              return ((opt && (opt.text || opt.label || opt.value)) || '').trim();
            }"""
            )
            or ""
        ).strip()
    except Exception:
        return ""


def ensure_select_option(label: str, option: str) -> dict[str, Any]:
    """若下拉当前值已是目标则跳过，否则按可见文本/value 选中。"""
    page = _require_page()
    label = (label or "").strip()
    option = (option or "").strip()
    if not label or not option:
        raise ValueError("label/option required for ensure_select_option")
    logs: list[str] = []
    loc, selector = _find_select_near_label(page, label)
    if loc is None:
        raise LookupError(f"找不到「{label}」旁的下拉框")
    current = _select_current_text(loc)
    logs.append(f"「{label}」当前值：{current or '(空)'}")
    if current == option or option in current or current in option:
        logs.append(f"已是「{option}」，跳过选择")
        return {
            "success": True,
            "skipped": True,
            "label": label,
            "option": option,
            "current": current,
            "selector": selector,
            "logs": logs,
        }
    try:
        loc.select_option(label=option, timeout=5000)
    except Exception:
        try:
            loc.select_option(value=option, timeout=5000)
        except Exception:
            loc.select_option(label=re.compile(re.escape(option), re.I), timeout=8000)
    after = _select_current_text(loc)
    logs.append(f"已选择「{option}」，当前：{after or option}")
    return {
        "success": True,
        "skipped": False,
        "label": label,
        "option": option,
        "current": after,
        "selector": selector,
        "logs": logs,
    }


def _first_visible_in_roots(page, selectors: list[str], *, timeout: float = 1500):
    """在顶层页与各 iframe 中找第一个可见元素（WMS 登录表单可能不在顶层）。"""
    for selector in selectors:
        for root in _roots(page):
            try:
                loc = root.locator(selector).first
                if loc.count() <= 0:
                    continue
                if loc.is_visible(timeout=timeout):
                    return loc, selector
            except Exception:
                continue
    return None, None


def _visible_password_count_all(page) -> int:
    n = 0
    for root in _roots(page):
        try:
            loc = root.locator("input[type='password']")
            total = loc.count()
            for i in range(min(total, 8)):
                try:
                    if loc.nth(i).is_visible(timeout=400):
                        n += 1
                except Exception:
                    continue
        except Exception:
            continue
    return n


def _wms_frame_names(page) -> list[str]:
    names: list[str] = []
    try:
        for fr in page.frames:
            names.append((fr.name or "").strip() or "(unnamed)")
    except Exception:
        pass
    return names


def _wms_looks_logged_in(page) -> bool:
    """已进入 frameset / 业务页且无密码框 → 视为已登录。"""
    try:
        if _visible_password_count_all(page) > 0:
            return False
    except Exception:
        pass
    try:
        if (
            _is_visible_text(page, "原料仓管理")
            or _is_visible_text(page, "材料库存查询")
            or _is_visible_text(page, "Warehouse")
            or _is_visible_text(page, "退出")
        ):
            return True
    except Exception:
        pass
    names = [n.lower() for n in _wms_frame_names(page)]
    return ("main" in names) or ("menu" in names)


def wms_login(username: str, password_credential_id: str, plant: str = "苏州") -> dict[str, Any]:
    """
    server21 WMS 登录页：厂区下拉（已是目标则跳过）→ 用户名 → 密码 → 登录。
    Ubuntu 无头环境会跨 iframe 找表单；找不到时回退 QMCSLogin.aspx。
    """
    page = _require_page()
    logs: list[str] = []
    username = (username or "").strip()
    plant = (plant or "苏州").strip()
    if not username:
        raise ValueError("username required")
    password = get_secret(password_credential_id)
    _dismiss_chrome_password_ui(page, logs)

    try:
        page.wait_for_load_state("domcontentloaded", timeout=8000)
    except Exception:
        pass
    time.sleep(0.35)

    if _wms_looks_logged_in(page):
        logs.append("已在系统内（业务页/frameset），跳过登录")
        return {"success": True, "skipped": True, "logs": logs, "url": page.url}

    user_selectors = [
        "xpath=//*[normalize-space()='用户名' or normalize-space()='用户名：' or contains(normalize-space(),'用户名')]/following::input[1]",
        "xpath=//td[contains(normalize-space(),'用户名')]/following-sibling::td[1]//input",
        "input[name*='user' i]",
        "input[id*='user' i]",
        "input[name*='User' i]",
        "input[id*='User' i]",
        "input[type='text']",
    ]
    pass_selectors = [
        "input[type='password']",
        "xpath=//*[normalize-space()='密码' or normalize-space()='密码：' or contains(normalize-space(),'密码')]/following::input[1]",
    ]

    def _find_login_fields():
        u, us = _first_visible_in_roots(page, user_selectors)
        p, ps = _first_visible_in_roots(page, pass_selectors)
        return u, us, p, ps

    user_loc, user_sel, pass_loc, pass_sel = _find_login_fields()
    if user_loc is None or pass_loc is None:
        # 再等一会（慢网/无头首次渲染）
        time.sleep(1.0)
        try:
            page.wait_for_load_state("networkidle", timeout=5000)
        except Exception:
            pass
        user_loc, user_sel, pass_loc, pass_sel = _find_login_fields()

    if user_loc is None or pass_loc is None:
        # Default.aspx 可能不是登录表单：直开 QMCSLogin 再试
        fallback = "http://server21/QMCSLogin.aspx"
        try:
            cur = (page.url or "").lower()
            if "qmcslogin" not in cur:
                logs.append(f"登录表单未出现，尝试直开 {fallback}")
                page.goto(fallback, wait_until="domcontentloaded", timeout=45000)
                time.sleep(0.6)
                user_loc, user_sel, pass_loc, pass_sel = _find_login_fields()
        except Exception as exc:
            logs.append(f"直开 QMCSLogin 失败: {exc}")

    if user_loc is None or pass_loc is None:
        # 最后再判断一次：可能已是已登录态
        if _wms_looks_logged_in(page):
            logs.append("回退后检测为已登录，跳过")
            return {"success": True, "skipped": True, "logs": logs, "url": page.url}
        title = ""
        try:
            title = page.title() or ""
        except Exception:
            pass
        raise LookupError(
            "找不到用户名或密码输入框"
            f" | url={page.url} title={title!r} frames={_wms_frame_names(page)} logs={logs}"
        )

    # 厂区（已是目标则跳过）；下拉也可能在 iframe
    loc, _sel = _first_visible_in_roots(
        page,
        [
            "xpath=//*[normalize-space()='厂区' or contains(normalize-space(),'厂区')]/following::select[1]",
            "select[name*='Plant' i]",
            "select[id*='Plant' i]",
            "select[name*='Fac' i]",
            "select",
        ],
        timeout=800,
    )
    # 优先靠近「厂区」标签的 select
    plant_loc, _ = _find_select_near_label(page, "厂区")
    if plant_loc is not None:
        loc = plant_loc
    if loc is not None:
        current = _select_current_text(loc)
        if plant and (plant == current or plant in current or current in plant):
            logs.append(f"厂区已是「{current}」，跳过")
        else:
            try:
                loc.select_option(label=plant, timeout=5000)
            except Exception:
                try:
                    loc.select_option(value=plant, timeout=5000)
                except Exception:
                    loc.select_option(label=re.compile(re.escape(plant), re.I), timeout=8000)
            logs.append(f"厂区已选「{plant}」")
    else:
        logs.append("未找到厂区下拉，继续填账密")

    _fill_login_field_simple(user_loc, username, "用户名", logs)
    _fill_login_field_simple(pass_loc, password, "密码", logs)
    _dismiss_chrome_password_ui(page, logs)

    submit_selectors = [
        "xpath=//input[@type='submit' and (contains(@value,'登录') or contains(@value,'Login'))]",
        "xpath=//button[normalize-space()='登录' or contains(normalize-space(),'登录')]",
        "xpath=//input[@type='button' and (contains(@value,'登录') or contains(@value,'Login'))]",
        "xpath=//a[normalize-space()='登录']",
        "input[type='submit']",
    ]
    submit_loc, submit_sel = _first_visible_in_roots(page, submit_selectors)
    if submit_loc is None:
        raise LookupError(
            f"找不到「登录」按钮 | url={page.url} frames={_wms_frame_names(page)} logs={logs}"
        )
    submit_loc.click(timeout=10000)
    logs.append("已点击登录")
    try:
        page.wait_for_load_state("networkidle", timeout=8000)
    except Exception:
        pass
    time.sleep(1.0)
    return {
        "success": True,
        "skipped": False,
        "username": username,
        "plant": plant,
        "usernameSelector": user_sel,
        "passwordSelector": pass_sel,
        "submitSelector": submit_sel,
        "logs": logs,
        "url": page.url,
    }


def page_has_any_text(needles: list[str], exact: bool = True) -> dict[str, Any]:
    page = _require_page()
    found = []
    for needle in needles or []:
        n = str(needle or "").strip()
        if not n:
            continue
        # 结果校验默认精确，避免「1070000」误匹配下拉选项
        if _is_visible_text(page, n, fuzzy=not exact):
            found.append(n)
    # 额外：main 框结果表特征（旧 WMS 材料库存查询）
    table_hit = _wms_main_table_result_signal(page)
    if table_hit.get("ok") and "table" not in found:
        found.append(str(table_hit.get("signal") or "table"))
    return {
        "success": True,
        "found": found,
        "hasAny": bool(found),
        "exact": exact,
        "table": table_hit,
    }


def _wms_main_table_result_signal(page) -> dict[str, Any]:
    """旧 WMS 材料库存：结果在 frame=main 的表格里（品名/料号/total/storloc）。"""
    try:
        frame = page.frame(name="main") or page.frame(name="Main")
        root = frame if frame is not None else page
        return dict(
            root.evaluate(
                """() => {
                  const text = (el) => ((el && (el.innerText || el.textContent)) || '').replace(/\\s+/g, ' ').trim();
                  const body = text(document.body).slice(0, 4000);
                  if (/(暂无数据|没有数据|无记录|查询无结果|未找到)/.test(body) && !/\\b(品名|料号|total|storloc)\\b/i.test(body)) {
                    return {ok:false, empty:true, signal:'empty'};
                  }
                  const tables = Array.from(document.querySelectorAll('table'));
                  for (const tb of tables) {
                    const head = text(tb.querySelector('tr') || tb).slice(0, 200);
                    const headOk = /(品名|料号|名称|规格|total|storloc|StoreID|库存)/i.test(head);
                    if (!headOk) continue;
                    const rows = tb.querySelectorAll('tr');
                    let dataRows = 0;
                    for (const tr of rows) {
                      const tds = tr.querySelectorAll('td');
                      if (tds.length < 2) continue;
                      const rowText = text(tr);
                      if (!rowText || rowText.length < 4) continue;
                      if (/(暂无|没有数据|无记录)/.test(rowText)) continue;
                      if (/\\d{2,4}-\\d{3,5}/.test(rowText) || /\\b\\d{4,}\\b/.test(rowText) || /storloc|原料仓|电容/i.test(rowText)) {
                        dataRows += 1;
                      }
                    }
                    if (dataRows >= 1) {
                      return {ok:true, empty:false, signal:'table-rows', rows:dataRows, head:head.slice(0,60)};
                    }
                  }
                  const links = document.querySelectorAll(\"a[id*='lnkMaterialDetail' i], a[href*='MaterialDetail' i]\");
                  for (const a of links) {
                    const t = text(a);
                    if (/^[\\d,]+$/.test(t) && parseInt(t.replace(/,/g,''),10) > 0) {
                      return {ok:true, empty:false, signal:'total-link', text:t};
                    }
                  }
                  return {ok:false, empty:false, signal:''};
                }"""
            )
            or {"ok": False}
        )
    except Exception as exc:
        return {"ok": False, "error": str(exc)[:120]}


def js_click(selector: str, frame_name: str = "main") -> dict[str, Any]:
    """在指定 frame 内用 DOM click 触发（适合 ASP.NET ImageButton 回发）。"""
    page = _require_page()
    name = (frame_name or "main").strip() or "main"
    frame = page.frame(name=name)
    if frame is None:
        for fr in page.frames:
            if (fr.name or "").lower() == name.lower():
                frame = fr
                break
    if frame is None:
        raise LookupError(f"frame not found: {name}")
    ok = frame.evaluate(
        """(sel) => {
          const el = document.querySelector(sel);
          if (!el) return false;
          el.focus();
          el.click();
          return true;
        }""",
        selector,
    )
    if not ok:
        raise LookupError(f"js_click element not found: {selector}")
    try:
        frame.wait_for_load_state("networkidle", timeout=15000)
    except Exception:
        pass
    time.sleep(0.8)
    return {"success": True, "selector": selector, "frame": name, "method": "js_click"}


def click_search_near_label(label: str = "每页显示") -> dict[str, Any]:
    """点击筛选区搜索图标（放大镜），优先 #imgSearch（WMS）。"""
    page = _require_page()
    label = (label or "每页显示").strip()
    logs: list[str] = []
    for preferred in ("#imgSearch", "input#imgSearch", "input[name='imgSearch']"):
        try:
            frame = page.frame(name="main")
            if frame is not None:
                ok = frame.evaluate(
                    """(sel) => { const el = document.querySelector(sel); if (!el) return false; el.focus(); el.click(); return true; }""",
                    preferred,
                )
                if ok:
                    logs.append(f"JS 已点击搜索控件：{preferred}")
                    try:
                        frame.wait_for_load_state("networkidle", timeout=15000)
                    except Exception:
                        pass
                    time.sleep(0.8)
                    return {"success": True, "selector": preferred, "logs": logs, "method": "js"}
            loc, where = _first_locator_in_roots(page, preferred, timeout=2000)
            loc.click(timeout=8000)
            logs.append(f"已点击搜索控件：{preferred} @ {where}")
            try:
                page.wait_for_load_state("networkidle", timeout=12000)
            except Exception:
                pass
            time.sleep(0.8)
            return {"success": True, "selector": preferred, "logs": logs}
        except Exception as exc:
            logs.append(f"优先选择器 {preferred} 失败：{exc}")
    selectors = [
        f"xpath=//*[contains(normalize-space(),'{label}')]/following::input[@type='image'][1]",
        f"xpath=//*[contains(normalize-space(),'{label}')]/following::img[1]",
        f"xpath=//*[contains(normalize-space(),'{label}')]/following::a[1]",
        "xpath=//img[contains(@src,'search') or contains(@src,'Search') or contains(@title,'查询') or contains(@alt,'Search') or contains(@alt,'查询')]",
        "xpath=//input[@type='image' and (contains(@src,'search') or contains(@title,'查询') or contains(@id,'Search') or contains(@name,'Search'))]",
        "xpath=//a[contains(@href,'Search') or contains(@onclick,'Search') or contains(@title,'查询')]",
    ]
    for root in _roots(page):
        for selector in selectors:
            try:
                loc = root.locator(selector).first
                if loc.count() <= 0 or not loc.is_visible(timeout=800):
                    continue
                loc.click(timeout=8000)
                logs.append(f"已点击搜索控件：{selector}")
                try:
                    page.wait_for_load_state("networkidle", timeout=12000)
                except Exception:
                    pass
                time.sleep(0.8)
                return {"success": True, "selector": selector, "logs": logs}
            except Exception as exc:
                logs.append(f"尝试 {selector} 失败：{exc}")
                continue
    raise LookupError(f"找不到「{label}」旁的搜索图标：" + " | ".join(logs[-5:]))


def click_total_link() -> dict[str, Any]:
    """点击结果表 Total 数量链接，并切到新开的物料追溯/ShopFloor 标签。"""
    page = _require_page()
    origin = page
    logs: list[str] = []
    selectors = [
        "a[id*='lnkMaterialDetail' i]",
        "xpath=//a[contains(@id,'lnkMaterialDetail')]",
        "xpath=//a[contains(@href,'lnkMaterialDetail')]",
        "xpath=//th[normalize-space()='Total' or contains(normalize-space(),'Total')]/ancestor::table[1]//tr[td]//a[contains(@id,'lnkMaterialDetail') or contains(@href,'MaterialDetail')]",
        "xpath=(//table[contains(@id,'gvQueryResult')]//tr[td]//a[contains(@id,'lnk') or number(translate(normalize-space(),',',''))=number(translate(normalize-space(),',',''))])[1]",
        "xpath=(//a[translate(normalize-space(),'0123456789,','')='' and string-length(normalize-space())>0])[1]",
    ]

    def _wait_and_focus_new_tab() -> bool:
        deadline = time.time() + 12.0
        while time.time() < deadline:
            picked = _pick_export_or_newest_tab(origin, exclude={origin}, logs=logs)
            if picked is not None and picked != origin:
                _focus_browser_page(picked, logs)
                try:
                    picked.wait_for_load_state("domcontentloaded", timeout=8000)
                except Exception:
                    pass
                wait_btn = time.time() + 6.0
                while time.time() < wait_btn:
                    if _page_has_export_button(picked):
                        logs.append("新标签已出现「导出All库存」")
                        return True
                    time.sleep(0.35)
                logs.append("已切到新标签（暂未看到导出按钮，后续步骤再认）")
                return True
            time.sleep(0.35)
        logs.append("未检测到新标签，仍停留在查询页")
        return False

    frame = page.frame(name="main")
    if frame is not None:
        try:
            clicked = frame.evaluate(
                """() => {
                  const a = document.querySelector(\"a[id*='lnkMaterialDetail']\")
                    || document.querySelector(\"a[href*='lnkMaterialDetail']\");
                  if (!a) return null;
                  const text = (a.innerText || a.textContent || '').trim();
                  a.click();
                  return { id: a.id || '', text, href: a.getAttribute('href') || '' };
                }"""
            )
            if clicked:
                logs.append(f"JS 已点击 Total 链接 id={clicked.get('id')} text={clicked.get('text')}")
                switched = _wait_and_focus_new_tab()
                return {
                    "success": True,
                    "selector": "a[id*='lnkMaterialDetail']",
                    "text": clicked.get("text"),
                    "logs": logs,
                    "method": "js",
                    "switched": switched,
                    "url": (_page.url if _page is not None else ""),
                }
        except Exception as exc:
            logs.append(f"JS Total 点击失败：{exc}")

    for root in _roots(page):
        for selector in selectors:
            try:
                loc = root.locator(selector).first
                if loc.count() <= 0 or not loc.is_visible(timeout=800):
                    continue
                text = ""
                try:
                    text = (loc.inner_text(timeout=1000) or "").strip()
                except Exception:
                    pass
                try:
                    loc.click(timeout=10000)
                except Exception:
                    loc.click(timeout=5000, force=True)
                logs.append(f"已点击 Total 链接「{text or selector}」")
                switched = _wait_and_focus_new_tab()
                return {
                    "success": True,
                    "selector": selector,
                    "text": text,
                    "logs": logs,
                    "method": "locator",
                    "switched": switched,
                    "url": (_page.url if _page is not None else ""),
                }
            except Exception as exc:
                logs.append(f"尝试 Total 链接失败：{exc}")
                continue
    raise LookupError("找不到 Total 列下的链接（可能无查询结果）")


def _reset_chrome_zoom_100(page, logs: list[str] | None = None) -> dict[str, Any]:
    """FLUX 勾选/导出前恢复 100%，避免缩放导致点击偏移。"""
    try:
        page.evaluate(
            """() => {
              try { document.documentElement.style.zoom = '1'; } catch (e) {}
              try { document.body.style.zoom = '1'; } catch (e) {}
            }"""
        )
    except Exception:
        pass
    try:
        session = page.context.new_cdp_session(page)
        session.send("Emulation.setPageScaleFactor", {"pageScaleFactor": 1})
    except Exception:
        pass
    if logs is not None:
        logs.append("已恢复页面缩放 100%")
    return {"success": True, "zoom": 1}


def _score_flux_page_url(url: str) -> int:
    """给 FLUX 标签打分：材料库存查询/工作台优先；纯登录入口与本机页打负分。"""
    u = (url or "").lower()
    avoid = ("localhost", "127.0.0.1", "agentcommand", ":8091", ":8081")
    if any(a in u for a in avoid):
        return -1000
    if "portal.innolight.com" in u:
        return -50
    if "logincenter" in u or "/wmslogin" in u or (
        "login" in u and "wms" in u and "workplace" not in u
    ):
        return -800
    score = 0
    if "c0104_asn_invpmc" in u:
        score += 200
    if "wms_workplace" in u:
        score += 120
    if "wms.apps.innolight.com" in u:
        score += 40
    if "ssoclient=wms" in u and "wms_workplace" not in u and "c0104" not in u:
        score -= 60
    elif "ssoclient=wms" in u:
        score += 20
    return score


def _pick_existing_flux_page(anchor_page, logs: list[str] | None = None):
    """只在已有标签里选最优 FLUX 页，绝不新建/跳转。"""
    try:
        pages = list(anchor_page.context.pages)
    except Exception:
        pages = [anchor_page] if anchor_page is not None else []
    best = None
    best_score = -10_000
    for cand in pages:
        try:
            url = cand.url or ""
        except Exception:
            continue
        sc = _score_flux_page_url(url)
        if sc > best_score:
            best_score = sc
            best = cand
    if best is not None and logs is not None:
        try:
            logs.append(f"选用已有 FLUX 标签 score={best_score} url={best.url}")
        except Exception:
            logs.append(f"选用已有 FLUX 标签 score={best_score}")
    return best, best_score


def _close_extra_flux_tabs(keep_page, logs: list[str] | None = None) -> int:
    """只保留当前查询标签，关掉其余 FLUX 标签。"""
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
            url = (cand.url or "").lower()
        except Exception:
            continue
        is_flux = "wms.apps.innolight.com" in url or "ssoclient=wms" in url
        if not is_flux:
            continue
        try:
            cand.close()
            closed += 1
        except Exception:
            continue
    if closed and logs is not None:
        logs.append(f"已关闭多余 FLUX 标签 {closed} 个（只保留当前查询页）")
    return closed


def _ensure_flux_workplace_page(
    logs: list[str] | None = None,
    *,
    create_if_missing: bool = True,
    focus: bool = True,
):
    """切到 FLUX WMS 工作台标签。等待库存时禁止再开登录页。"""
    global _page
    page = _require_page()
    best, best_score = _pick_existing_flux_page(page, logs)

    if best is not None and best_score > 0:
        if focus:
            if best is not page:
                _focus_browser_page(best, logs)
            else:
                try:
                    best.bring_to_front()
                except Exception:
                    pass
                _page = best
        else:
            _page = best
        try:
            _close_extra_flux_tabs(best, logs)
        except Exception:
            pass
        return best

    if not create_if_missing:
        fallback = best if best is not None else page
        if logs is not None:
            try:
                logs.append(
                    f"等待模式不新建标签，沿用当前页 score={best_score} url={getattr(fallback, 'url', '')}"
                )
            except Exception:
                logs.append("等待模式不新建标签，沿用当前页")
        _page = fallback
        return fallback

    target = "https://wms.apps.innolight.com:18888/wms_workplace#/C0104_ASN_INVPMC"
    avoid = ("localhost", "127.0.0.1", "agentcommand", ":8091", ":8081")
    try:
        cur = (page.url or "").lower()
    except Exception:
        cur = ""
    use_page = best if best is not None else page
    if best is None and (any(a in cur for a in avoid) or not cur or cur.startswith("about:")):
        try:
            use_page = page.context.new_page()
            if logs is not None:
                logs.append("新建标签打开 FLUX 工作台")
        except Exception:
            use_page = page
            if logs is not None:
                logs.append("无法新建标签，复用当前页打开 FLUX")
    else:
        if logs is not None:
            if best is not None:
                logs.append(f"复用已有 FLUX 标签跳转工作台：{getattr(best, 'url', '')}")
            else:
                logs.append(f"当前无 FLUX 工作台，从本页跳转：{page.url}")
    try:
        use_page.goto(target, wait_until="domcontentloaded", timeout=25000)
    except Exception as exc:
        if logs is not None:
            logs.append(f"打开 FLUX 失败：{exc}")
    try:
        _close_extra_flux_tabs(use_page, logs)
    except Exception:
        pass
    if focus:
        _focus_browser_page(use_page, logs)
    else:
        _page = use_page
    return use_page


def flux_open_wms_entry() -> dict[str, Any]:
    from browser.flux_wms import open_wms_new_or_direct, _close_other_flux_tabs

    global _page
    page = _require_page()
    logs: list[str] = []
    result = open_wms_new_or_direct(page, logs)
    new_page = result.pop("page", None)
    if new_page is not None:
        _page = new_page
        try:
            _close_other_flux_tabs(_page, logs)
        except Exception:
            pass
        try:
            _enable_cdp_downloads(_page, _download_dir or _default_download_dir(), logs)
        except Exception:
            pass
    result["logs"] = logs
    result["url"] = getattr(_page, "url", "") if _page is not None else result.get("url")
    return result


def flux_wms_login(username: str, credential_id: str) -> dict[str, Any]:
    from browser.flux_wms import flux_login, _pick_flux_tab, _close_other_flux_tabs

    global _page
    logs: list[str] = []
    page = _require_page()
    picked = _pick_flux_tab(page)
    if picked is not None:
        page = picked
        _page = page
        try:
            page.bring_to_front()
        except Exception:
            pass
        logs.append(f"登录使用已有 FLUX 标签：{getattr(page, 'url', '')}")
    else:
        page = _ensure_flux_workplace_page(logs, create_if_missing=True, focus=True)
    try:
        _close_other_flux_tabs(page, logs)
    except Exception as exc:
        logs.append(f"登录前清理多余标签失败：{exc}")
    password = get_secret(credential_id)
    result = flux_login(page, username, password, logs)
    try:
        keep = _pick_flux_tab(page) or page
        _page = keep
        _close_other_flux_tabs(keep, logs)
    except Exception:
        pass
    result["logs"] = logs + list(result.get("logs") or [])
    return result


def flux_open_pmc_query() -> dict[str, Any]:
    from browser.flux_wms import flux_open_pmc_material_query

    logs: list[str] = []
    page = _ensure_flux_workplace_page(logs)
    return flux_open_pmc_material_query(page, logs)


def flux_query_plants(plants: str | None = None) -> dict[str, Any]:
    from browser.flux_wms import flux_select_plants_and_query, _open_pmc_via_hash, _is_pmc_inv_page

    logs: list[str] = []
    page = _ensure_flux_workplace_page(logs)
    try:
        _reset_chrome_zoom_100(page, logs)
    except Exception:
        pass
    url = (page.url or "").lower()
    logs.append(f"厂区勾选前页面：{page.url}")
    if "c0104_asn_invpmc" not in url or not _is_pmc_inv_page(page, require_url=False):
        if not _open_pmc_via_hash(page, logs):
            page = _ensure_flux_workplace_page(logs)
            _open_pmc_via_hash(page, logs)
        page = _require_page()
        try:
            _reset_chrome_zoom_100(page, logs)
        except Exception:
            pass
    url2 = (page.url or "").lower()
    if "logincenter" in url2 or ("login" in url2 and "workplace" not in url2):
        raise RuntimeError(f"FLUX 未登录，无法勾选厂区：{page.url}")
    if "c0104_asn_invpmc" not in url2 and not _is_pmc_inv_page(page, require_url=False):
        raise RuntimeError(f"不在材料库存查询页，无法勾选厂区：{page.url}")
    wanted = [p.strip() for p in (plants or "1000,2000,5000,5001").split(",") if p.strip()]
    try:
        result = flux_select_plants_and_query(page, wanted, logs)
        result["logs"] = logs + list(result.get("logs") or [])
        return result
    except LookupError as exc:
        shot = None
        try:
            from browser.flux_wms import _save_page_shot

            shot = _save_page_shot(page, "query_plants_fail", logs)
        except Exception:
            pass
        return {
            "success": False,
            "error": str(exc),
            "selected": [],
            "display": "",
            "screenshot": shot,
            "logs": logs,
        }


def flux_wait_inventory(timeout: float = 2.0) -> dict[str, Any]:
    from browser.flux_wms import flux_check_table_ready, _save_wait_shot

    del timeout  # 单次只做一次截图识别，等待节奏由 Agent 控制
    logs: list[str] = []
    page = _ensure_flux_workplace_page(logs, create_if_missing=False, focus=False)
    try:
        _reset_chrome_zoom_100(page, logs)
    except Exception:
        pass
    try:
        _close_extra_flux_tabs(page, logs)
    except Exception as exc:
        logs.append(f"清理多余 FLUX 标签失败：{exc}")
    shot = _save_wait_shot(page, logs)
    result = flux_check_table_ready(page, logs=logs, interact=True)
    if shot:
        result["screenshot"] = shot
    return result


def flux_export_selected(
    directory: str | None = None,
    pattern: str = "*",
    timeout: float = 120.0,
    *,
    click_only: bool = False,
    poll_only: bool = False,
) -> dict[str, Any]:
    from browser.flux_wms import flux_select_all_and_export_download, flux_poll_export_download

    logs: list[str] = []
    page = _ensure_flux_workplace_page(logs, create_if_missing=not poll_only, focus=not poll_only)
    if not poll_only:
        try:
            _reset_chrome_zoom_100(page, logs)
        except Exception:
            pass
    download_dir = Path(directory) if directory else (_download_dir or _default_download_dir())
    download_dir.mkdir(parents=True, exist_ok=True)
    assert_safe_path(download_dir)
    if poll_only:
        raw = flux_poll_export_download(
            page,
            download_dir,
            pattern=pattern,
            timeout=min(2.0, float(timeout or 2.0)),
            logs=logs,
        )
        if not raw.get("path"):
            return {"success": True, "path": None, "filename": None, "logs": logs, "method": "flux_export_poll"}
        path = Path(raw["path"])
        final = _normalize_downloaded_file(path, download_dir)
        return {
            "success": True,
            "path": str(final.resolve()),
            "filename": final.name,
            "logs": logs + list(raw.get("logs") or []),
            "method": "flux_export_poll",
        }
    try:
        _enable_cdp_downloads(page, download_dir, logs)
    except Exception:
        pass
    raw = flux_select_all_and_export_download(
        page,
        download_dir,
        pattern=pattern,
        timeout=timeout,
        logs=logs,
        click_only=click_only,
    )
    if click_only or not raw.get("path"):
        return {
            "success": True,
            "path": raw.get("path"),
            "filename": raw.get("filename"),
            "logs": logs + list(raw.get("logs") or []),
            "method": "flux_export_click",
            "clicked": True,
        }
    path = Path(raw["path"])
    final = _normalize_downloaded_file(path, download_dir)
    return {
        "success": True,
        "path": str(final.resolve()),
        "filename": final.name,
        "logs": logs + list(raw.get("logs") or []),
        "method": "flux_export_selected",
    }
