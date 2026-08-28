from __future__ import annotations

import os
import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Any, Callable, Iterator, TypeVar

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

# Playwright sync API 只能在同一线程使用；FastAPI 同步路由会换线程，必须串到单线程
_pw_pool = ThreadPoolExecutor(max_workers=1, thread_name_prefix="playwright-owner")
_pw_owner_ident: int | None = None
_T = TypeVar("_T")


def _on_pw_thread(fn: Callable[..., _T]) -> Callable[..., _T]:
    def wrapper(*args: Any, **kwargs: Any) -> _T:
        global _pw_owner_ident
        if _pw_owner_ident is not None and threading.get_ident() == _pw_owner_ident:
            return fn(*args, **kwargs)

        def run() -> _T:
            global _pw_owner_ident
            _pw_owner_ident = threading.get_ident()
            return fn(*args, **kwargs)

        return _pw_pool.submit(run).result(timeout=300)

    return wrapper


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
    base = os.environ.get("USERPROFILE") or os.path.expanduser("~")
    return Path(base) / "Downloads"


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


def _viewport() -> dict[str, int]:
    return dict(settings.viewport)


def _window_size_arg() -> str:
    vp = _viewport()
    return f"--window-size={vp['width']},{vp['height']}"


def _ensure_zoom(page, zoom: float | None = None) -> None:
    """页面 CSS zoom：只作用于当前 Playwright page。"""
    z = float(settings.zoom if zoom is None else zoom)
    if z > 2.5:
        z = z / 100.0
    z = max(0.25, min(1.5, z))
    try:
        page.evaluate(
            """(zoom) => {
              try { document.documentElement.style.zoom = String(zoom); } catch (e) {}
              try { if (document.body) document.body.style.zoom = String(zoom); } catch (e) {}
            }""",
            z,
        )
    except Exception:
        pass


def _set_page_zoom(page, zoom: float, logs: list[str] | None = None) -> dict[str, Any]:
    """
    将当前自动化 page 缩放到指定比例（0.5=50%、0.75=75%、1.0=100%）。
    优先 CSS + CDP；键盘缩放作辅助。只作用于 Playwright 控制的标签。
    """
    z = float(zoom)
    if z > 2.5:
        z = z / 100.0
    z = max(0.4, min(1.5, z))
    pct = int(round(z * 100))
    result: dict[str, Any] = {"target": z, "percent": pct}
    try:
        page.bring_to_front()
    except Exception:
        pass
    try:
        session = page.context.new_cdp_session(page)
        session.send("Emulation.setPageScaleFactor", {"pageScaleFactor": z})
        result["cdpScale"] = True
    except Exception as exc:
        result["cdpScale"] = False
        result["cdpError"] = str(exc)
    # 键盘：先重置 100%，再按 Chrome 档位靠近目标
    # 100→90→80→75→67→50
    try:
        page.keyboard.press("Control+0")
        time.sleep(0.1)
        steps_to_50 = 5
        steps_to_75 = 3
        if abs(z - 1.0) < 0.02:
            steps = 0
        elif abs(z - 0.75) < 0.03:
            steps = steps_to_75
        elif abs(z - 0.5) < 0.03:
            steps = steps_to_50
        elif z < 1.0:
            # 其它缩小：按差值粗估
            steps = max(1, min(6, int(round((1.0 - z) / 0.1))))
        else:
            steps = 0
            for _ in range(max(1, min(4, int(round((z - 1.0) / 0.1))))):
                page.keyboard.press("Control+=")
                time.sleep(0.08)
        for _ in range(steps):
            page.keyboard.press("Control+-")
            time.sleep(0.08)
        result["keyboardZoom"] = True
        result["keyboardSteps"] = steps
    except Exception as exc:
        result["keyboardZoom"] = False
        result["keyboardError"] = str(exc)
    _ensure_zoom(page, z)
    result["cssZoom"] = z
    if logs is not None:
        logs.append(f"页面缩放调整为 {pct}%")
    return result


def _set_chrome_zoom_50(page, logs: list[str] | None = None) -> dict[str, Any]:
    return _set_page_zoom(page, 0.5, logs)


def _reset_chrome_zoom_100(page, logs: list[str] | None = None) -> dict[str, Any]:
    """登录/填表前恢复 100%，避免登录框缩成一团看不清、点不准。"""
    result = _set_page_zoom(page, 1.0, None)
    if logs is not None:
        logs.append("已恢复页面缩放 100%（便于登录）")
    return result


def _automation_chrome_hwnds() -> list[int]:
    """只找自动化 Chrome；绝不碰用户 localhost:8091 等工作台窗口。"""
    try:
        import win32gui
        import win32process
        import psutil
    except Exception:
        return []

    profile_hint = str(settings.chrome_profile_dir or "").replace("/", "\\").lower()
    port_hint = f"remote-debugging-port={settings.chrome_cdp_port}".lower()
    auto_pids: set[int] = set()
    for proc in psutil.process_iter(["pid", "name", "cmdline"]):
        try:
            name = (proc.info.get("name") or "").lower()
            if "chrome" not in name and "chromium" not in name:
                continue
            cmd = " ".join(proc.info.get("cmdline") or []).lower()
            if port_hint in cmd or (profile_hint and profile_hint in cmd):
                auto_pids.add(int(proc.info["pid"]))
        except Exception:
            continue
    if not auto_pids:
        return []

    found: list[int] = []

    def callback(hwnd: int, _: Any) -> bool:
        try:
            if not win32gui.IsWindowVisible(hwnd):
                return True
            title = (win32gui.GetWindowText(hwnd) or "").strip()
            if not title:
                return True
            low = title.lower()
            if "agentcommand" in low or ":8091" in low or "localhost:8091" in low:
                return True
            _, pid = win32process.GetWindowThreadProcessId(hwnd)
            if int(pid) not in auto_pids:
                return True
            left, top, right, bottom = win32gui.GetWindowRect(hwnd)
            if right - left > 200 and bottom - top > 200:
                found.append(int(hwnd))
        except Exception:
            return True
        return True

    try:
        win32gui.EnumWindows(callback, None)
    except Exception:
        return []
    return found


def _chrome_hwnds() -> list[int]:
    return _automation_chrome_hwnds()


def _is_window_maximized(hwnd: int) -> bool:
    try:
        import win32gui
        import win32con

        return bool(win32gui.IsZoomed(hwnd)) or bool(win32gui.GetWindowPlacement(hwnd)[1] == win32con.SW_SHOWMAXIMIZED)
    except Exception:
        return False


def _maximize_via_win32() -> dict[str, Any]:
    """仅最大化自动化 Chrome。"""
    try:
        import win32con
        import win32gui
    except Exception as exc:
        return {"success": False, "method": "win32", "error": str(exc)}

    hwnds = _automation_chrome_hwnds()
    if not hwnds:
        return {"success": False, "method": "win32", "error": "automation chrome hwnd not found"}
    done = []
    for hwnd in hwnds:
        try:
            win32gui.ShowWindow(hwnd, win32con.SW_RESTORE)
            win32gui.ShowWindow(hwnd, win32con.SW_MAXIMIZE)
            done.append({"hwnd": hwnd, "maximized": _is_window_maximized(hwnd)})
        except Exception:
            continue
    ok = any(x.get("maximized") for x in done) or bool(done)
    return {"success": ok, "method": "win32_maximize_button", "windows": done}


def _maximize_via_titlebar_double_click() -> dict[str, Any]:
    """仅对自动化 Chrome 双击标题栏。"""
    try:
        import win32gui
        import pyautogui
    except Exception as exc:
        return {"success": False, "method": "titlebar_dblclick", "error": str(exc)}

    hwnds = _automation_chrome_hwnds()
    if not hwnds:
        return {"success": False, "method": "titlebar_dblclick", "error": "automation chrome hwnd not found"}
    hwnd = hwnds[0]
    try:
        left, top, right, bottom = win32gui.GetWindowRect(hwnd)
        x = int(left + (right - left) * 0.45)
        y = int(top + 12)
        pyautogui.doubleClick(x, y)
        time.sleep(0.25)
        return {
            "success": _is_window_maximized(hwnd),
            "method": "titlebar_dblclick",
            "point": [x, y],
            "hwnd": hwnd,
        }
    except Exception as exc:
        return {"success": False, "method": "titlebar_dblclick", "error": str(exc)}


def _maximize_via_cdp(page) -> dict[str, Any]:
    """只最大化当前 Playwright page 所属窗口。"""
    try:
        session = page.context.new_cdp_session(page)
        try:
            target = session.send("Target.getTargetInfo")
            target_id = (target.get("targetInfo") or {}).get("targetId")
        except Exception:
            target_id = None
        window_id = None
        if target_id:
            try:
                info = session.send("Browser.getWindowForTarget", {"targetId": target_id})
                window_id = info.get("windowId")
            except Exception:
                window_id = None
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


def _ensure_maximized_and_zoom(page, zoom: float | None = None) -> None:
    """
    只操作自动化浏览器：
    1) 优先 CDP（当前 page）
    2) 再 Win32（仅 automation chrome）
    3) 应用缩放
    """
    results: list[dict[str, Any]] = []
    r0 = _maximize_via_cdp(page)
    results.append(r0)
    time.sleep(0.12)
    if not r0.get("success"):
        r1 = _maximize_via_win32()
        results.append(r1)
        time.sleep(0.12)
        if not r1.get("success"):
            results.append(_maximize_via_titlebar_double_click())
            time.sleep(0.12)
    z = settings.zoom if zoom is None else float(zoom)
    if abs(float(z) - 0.5) < 0.02:
        _set_chrome_zoom_50(page)
    else:
        _ensure_zoom(page, z)
    try:
        page._last_maximize_trace = results  # type: ignore[attr-defined]
    except Exception:
        pass


def _ensure_viewport(page) -> None:
    # 兼容旧调用名：最大化 + 缩放
    _ensure_maximized_and_zoom(page)


def _ensure_chrome_debug() -> None:
    running = is_running("chrome")
    if running.get("running"):
        return
    exe_args = [
        f"--remote-debugging-port={settings.chrome_cdp_port}",
        "--ignore-certificate-errors",
        "--disable-web-security",
        "--start-maximized",
        "--window-position=0,0",
        _window_size_arg(),
    ]
    start_app("chrome", exe_args)
    time.sleep(1.5)


def _new_context(browser):
    global _download_dir
    _download_dir = _default_download_dir()
    _download_dir.mkdir(parents=True, exist_ok=True)
    # no_viewport=True：配合 --start-maximized，页面跟真实窗口一样大
    return browser.new_context(
        ignore_https_errors=True,
        accept_downloads=True,
        no_viewport=True,
    )


def connect_or_launch(force: bool = False) -> dict[str, Any]:
    return _connect_or_launch_impl(force=force)


@_on_pw_thread
def _connect_or_launch_impl(force: bool = False) -> dict[str, Any]:
    global _playwright, _browser, _context, _page
    if not available():
        _ensure_chrome_debug()
        return {"success": True, "mode": "os-launch", "playwright": False}
    if force or not _page_alive():
        _reset_session()
    pw_cls = _import_playwright()
    if _page is not None:
        _ensure_maximized_and_zoom(_page)
        return {
            "success": True,
            "mode": "reuse",
            "playwright": True,
            "url": _page.url,
            "zoom": settings.zoom,
            "maximized": True,
        }
    _playwright = pw_cls().start()
    try:
        _browser = _playwright.chromium.launch(
            headless=False,
            channel="chrome",
            args=[
                "--start-maximized",
                "--window-position=0,0",
                _window_size_arg(),
                "--disable-infobars",
                "--disable-save-password-bubble",
                "--password-store=basic",
                "--disable-features=PasswordLeakDetection,PasswordManagerOnboarding,PasswordCheck,AutofillServerCommunication",
            ],
        )
        _context = _new_context(_browser)
        _page = _context.new_page()
        _ensure_maximized_and_zoom(_page)
        return {
            "success": True,
            "mode": "launch",
            "playwright": True,
            "zoom": settings.zoom,
            "maximized": True,
        }
    except Exception:
        _ensure_chrome_debug()
        cdp = f"http://127.0.0.1:{settings.chrome_cdp_port}"
        _browser = _playwright.chromium.connect_over_cdp(cdp)
        # 复用已有 context，避免再套一层固定 viewport
        if _browser.contexts:
            _context = _browser.contexts[0]
            _page = _context.pages[0] if _context.pages else _context.new_page()
        else:
            _context = _new_context(_browser)
            _page = _context.new_page()
        _ensure_maximized_and_zoom(_page)
        return {
            "success": True,
            "mode": "cdp",
            "playwright": True,
            "url": _page.url,
            "zoom": settings.zoom,
            "maximized": True,
        }


def _require_page(force: bool = False):
    # 仅允许在 playwright-owner 线程调用
    return _require_page_impl(force=force)


def _require_page_impl(force: bool = False):
    if force or not _page_alive():
        _connect_or_launch_impl(force=True)
    if _page is None:
        raise RuntimeError("browser page is not available")
    _ensure_maximized_and_zoom(_page)
    return _page


def _roots(page) -> Iterator[Any]:
    yield page
    for frame in page.frames:
        if frame != page.main_frame:
            yield frame


def _find_text_locator(root: Any, text: str, exact: bool = False, fuzzy: bool = True):
    """Try exact label, then variants, then optional fuzzy match against visible DOM text."""
    candidates = [text] if exact else text_variants(text)
    for candidate in candidates:
        try:
            loc = root.get_by_text(candidate, exact=exact)
            if loc.count() > 0:
                return loc.first
        except Exception:
            pass
        try:
            loc = root.locator(f"text={candidate}")
            if loc.count() > 0:
                return loc.first
        except Exception:
            pass
    if exact or not fuzzy:
        return None
    # Fuzzy: score visible texts in this root, then re-locate by best label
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
    matched, sim = best_candidate(text, list(texts or []), min_similarity=0.72)
    if matched:
        try:
            loc = root.get_by_text(matched, exact=False)
            if loc.count() > 0:
                return loc.first
        except Exception:
            pass
        try:
            loc = root.locator(f"text={matched}")
            if loc.count() > 0:
                return loc.first
        except Exception:
            pass
    return None


def _sidebar_scroll_targets(page) -> list[Any]:
    """左侧菜单可能的滚动容器（iCoRD 侧栏）。"""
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
                    # 只要偏左侧的容器
                    if box["x"] > 420 or box["width"] > 520:
                        continue
                    if box["height"] < 80:
                        continue
                    found.append(item)
                except Exception:
                    continue
    return found


def _mouse_wheel_sidebar(page, delta_y: int) -> None:
    # 在左侧菜单区域滚动（约 x=120）
    try:
        page.mouse.move(120, 360)
        page.mouse.wheel(0, int(delta_y))
    except Exception:
        pass


def _reveal_sidebar_text(page, text: str, exact: bool = False, sidebar_only: bool = True):
    """把侧栏目标滚进可视区：先 scrollIntoView，再上下滑动搜索（限次，避免卡死 60s）。"""
    # 1) DOM 里已有节点时，直接滚入视图
    for root in _roots(page):
        loc = _find_text_locator(root, text, exact=exact)
        if loc is None:
            continue
        try:
            loc.scroll_into_view_if_needed(timeout=2500)
            box = loc.bounding_box(timeout=1500)
            if box and (not sidebar_only or box["x"] <= 500):
                return loc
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
            loc = _find_text_locator(root, text, exact=exact)
            if loc is None:
                continue
            try:
                loc.scroll_into_view_if_needed(timeout=1000)
                box = loc.bounding_box(timeout=1000)
                if not box:
                    continue
                if sidebar_only and box["x"] > 500:
                    continue
                if loc.is_visible(timeout=500):
                    return loc
            except Exception:
                continue
        return None

    # 2) 从顶部向下滑，分段搜索（限 10 次）
    _reset_top()
    hit = _scan_once()
    if hit is not None:
        return hit

    for _ in range(10):
        scrolled = False
        for c in containers:
            try:
                c.evaluate("el => { el.scrollTop = Math.min(el.scrollTop + 260, el.scrollHeight); }")
                scrolled = True
            except Exception:
                continue
        if not scrolled:
            _mouse_wheel_sidebar(page, 300)
        time.sleep(0.08)
        hit = _scan_once()
        if hit is not None:
            return hit

    # 3) 再从底部向上滑一遍（限 8 次）
    for c in containers:
        try:
            c.evaluate("el => { el.scrollTop = el.scrollHeight; }")
        except Exception:
            continue
    _mouse_wheel_sidebar(page, 4000)
    for _ in range(8):
        scrolled = False
        for c in containers:
            try:
                c.evaluate("el => { el.scrollTop = Math.max(el.scrollTop - 260, 0); }")
                scrolled = True
            except Exception:
                continue
        if not scrolled:
            _mouse_wheel_sidebar(page, -300)
        time.sleep(0.08)
        hit = _scan_once()
        if hit is not None:
            return hit
    return None


def _click_text_in_roots(page, text: str, exact: bool = False, sidebar_only: bool = False) -> dict[str, Any]:
    last_error: Exception | None = None

    if sidebar_only:
        revealed = _reveal_sidebar_text(page, text, exact=exact, sidebar_only=True)
        if revealed is not None:
            try:
                revealed.scroll_into_view_if_needed(timeout=3000)
                box = revealed.bounding_box(timeout=3000)
                revealed.click(timeout=10000)
                return {
                    "success": True,
                    "text": text,
                    "bbox": [box["x"], box["y"], box["x"] + box["width"], box["y"] + box["height"]] if box else None,
                    "frame": page.url,
                    "scrolled": True,
                }
            except Exception as exc:
                last_error = exc

    for root in _roots(page):
        loc = _find_text_locator(root, text, exact=exact)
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
            loc.click(timeout=10000)
            return {
                "success": True,
                "text": text,
                "bbox": [box["x"], box["y"], box["x"] + box["width"], box["y"] + box["height"]] if box else None,
                "frame": getattr(root, "url", page.url),
            }
        except Exception as exc:
            last_error = exc
            continue
    raise LookupError(f"text not clickable: {text} ({last_error})")


@_on_pw_thread
def goto(url: str, force: bool = False) -> dict[str, Any]:
    page = _require_page(force=force)
    page.goto(url, wait_until="domcontentloaded", timeout=45000)
    try:
        page.wait_for_load_state("networkidle", timeout=10000)
    except Exception:
        pass
    return {"success": True, "url": page.url, "title": page.title()}


@_on_pw_thread
def fill(selector: str, text: str) -> dict[str, Any]:
    page = _require_page()
    loc = page.locator(selector).first
    loc.wait_for(state="visible", timeout=10000)
    loc.fill(text, timeout=10000)
    return {"success": True, "selector": selector}


@_on_pw_thread
def fill_credential(selector: str, credential_id: str) -> dict[str, Any]:
    secret = get_secret(credential_id)
    return fill(selector, secret)


@_on_pw_thread
def click_selector(selector: str) -> dict[str, Any]:
    page = _require_page()
    loc = page.locator(selector).first
    loc.wait_for(state="visible", timeout=10000)
    box = loc.bounding_box(timeout=10000)
    loc.click(timeout=10000)
    return {
        "success": True,
        "selector": selector,
        "bbox": [box["x"], box["y"], box["x"] + box["width"], box["y"] + box["height"]] if box else None,
    }


@_on_pw_thread
def click_text(text: str, exact: bool = False) -> dict[str, Any]:
    page = _require_page()
    return _click_text_in_roots(page, text, exact=exact, sidebar_only=False)


@_on_pw_thread
def press(key: str) -> dict[str, Any]:
    page = _require_page()
    page.keyboard.press(key)
    return {"success": True, "key": key}


@_on_pw_thread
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


@_on_pw_thread
def snapshot() -> dict[str, Any]:
    page = _require_page()
    items = _collect_snapshot(page)
    return {"success": True, "url": page.url, "title": page.title(), "elements": items}


@_on_pw_thread
def current() -> dict[str, Any]:
    if not _page_alive():
        return {"success": True, "open": False}
    page = _require_page()
    return {"success": True, "open": True, "url": page.url, "title": page.title()}


@_on_pw_thread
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
    """仅当管理中心/文件库遮罩或明确登录面板存在时，才视为「挡业务的登录 UI」。

    注意：不能仅凭页面上出现 password 输入框就判定——iPortal 首页也可能被误判，导致卡死在 login_if_needed。
    """
    if _has_mgmt_auth_panel(page):
        return True
    for marker in (
        "管理中心登录",
        "文件库登录",
        "请输入真实姓名与密码",
        "正在恢复登录",
        "已注册用户",
    ):
        if _is_visible_text(page, marker, fuzzy=False):
            return True
    return False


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
    """iPortal / 传统账号密码表单（非管理中心双栏）。"""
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
    # 已进门户但标题不一定带 Home：无密码框 + URL 在门户域
    return _visible_password_count(page) == 0


def _wait_session_restore(page, logs: list[str], timeout: float = 8.0) -> None:
    deadline = time.time() + timeout
    saw = False
    while time.time() < deadline:
        if not _is_visible_text(page, "正在恢复登录", fuzzy=False):
            if saw:
                logs.append("会话恢复结束")
            return
        saw = True
        time.sleep(0.35)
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
    for root in _roots(page):
        try:
            loc = root.get_by_role("button", name=name, exact=True)
            if loc.count() > 0 and loc.first.is_visible(timeout=600):
                loc.first.click(timeout=5000)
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


def _fill_username_with_decisions(page, user_loc, candidates: list[str], logs: list[str]) -> str:
    """
    多策略填姓名（失败自动回退）：
    A 清空搜索后精确点选
    B 用候选做侧栏模糊搜索后点选
    C 对当前列表做相似度排序后点选 Top-N
    D 左侧姓名框手填
    """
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

        # A: exact click without filter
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

        # B: filter then click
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

        # C: rescan full list fuzzy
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

        # D: manual fill
        fill_name = ranked[0][0] if ranked else cand
        logs.append(f"策略D 左侧手填「{fill_name}」")
        try:
            _fill_login_field(user_loc, fill_name, "姓名/账号", logs)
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
    portal_home = _looks_like_portal_home(page)
    classic_login = (not blocking) and _has_classic_login_form(page)
    looks_like_app = (not blocking) and (portal_home or any(x.lower() in blob for x in app_markers))
    looks_like_login = blocking or classic_login or (
        (not looks_like_app) and any(x.lower() in blob for x in login_markers) and _visible_password_count(page) > 0
    )
    looks_logged_in = (not blocking) and (not classic_login) and (
        portal_home or looks_like_app or (any(x.lower() in blob for x in ("已登录",)) and not looks_like_login)
    )
    return {
        "success": True,
        "url": url,
        "title": title,
        "loggedIn": looks_logged_in,
        "loginRequired": looks_like_login and not looks_logged_in,
        "elementCount": len(items),
        "portalHome": portal_home,
        "mgmtAuthPanel": blocking,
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


def _fill_login_field(loc, value: str, label: str, logs: list[str]) -> None:
    """点击 → 清空 → 填入，并校验值已写入（文件库「姓名」等自定义框更稳）。"""
    text = (value or "").strip()
    if not text:
        raise ValueError(f"{label} 为空，无法登录")
    loc.click(timeout=5000)
    try:
        loc.fill("", timeout=3000)
    except Exception:
        pass
    loc.fill(text, timeout=10000)
    time.sleep(0.15)
    try:
        got = (loc.input_value(timeout=2000) or "").strip()
    except Exception:
        got = ""
    if got != text:
        # ElementUI 等组件有时 fill 不生效，改键盘输入
        loc.click(timeout=3000)
        page = loc.page
        page.keyboard.press("Control+A")
        page.keyboard.press("Backspace")
        page.keyboard.type(text, delay=30)
        time.sleep(0.15)
        try:
            got = (loc.input_value(timeout=2000) or "").strip()
        except Exception:
            got = ""
    if got != text:
        raise RuntimeError(f"{label} 填写失败：期望「{text}」，实际「{got or '(空)'}」")
    logs.append(f"已填写{label}：{text if label != '密码' else '******'}")


@_on_pw_thread
def login_if_needed(username: str, password_credential_id: str) -> dict[str, Any]:
    page = _require_page()
    logs: list[str] = []
    candidates = login_name_candidates(username)
    # 菜单步骤可能缩到 50%；登录前必须放大，否则表单点不准
    _reset_chrome_zoom_100(page, logs)
    time.sleep(0.2)
    _dismiss_chrome_password_ui(page, logs)

    # iPortal 已进首页：直接跳过，避免误判后去点搜索框/跑管理中心策略而卡死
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
    if state.get("loggedIn") and not state.get("loginRequired"):
        logs.append("检测到已登录（无登录遮罩），跳过登录")
        return {"success": True, "skipped": True, "reason": "already logged in", "logs": logs, **state}

    mgmt = _has_mgmt_auth_panel(page)
    logs.append("检测到需要登录（" + ("管理中心/文件库遮罩" if mgmt else "传统登录表单") + "）")
    if mgmt:
        user_selectors = [
            ".auth-panel-main input[placeholder*='姓名']",
            ".auth-panel input[placeholder*='姓名']",
            "input[placeholder*='姓名']",
            "input[placeholder='姓名']",
            "input[placeholder*='真实姓名']",
        ]
        pass_selectors = [
            ".auth-panel-main input[type='password']",
            ".auth-panel input[type='password']",
            "input[placeholder*='请输入密码']",
            "input[type='password']",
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
        if _looks_like_portal_home(page) or (page_state().get("loggedIn") and not page_state().get("loginRequired")):
            refreshed = page_state()
            logs.append("未找到登录表单且页面已登录，跳过")
            return {"success": True, "skipped": True, "reason": "no form but logged in", "logs": logs, **refreshed}
        raise LookupError("login form not found")

    password = get_secret(password_credential_id)

    if mgmt:
        # 固定账号（admin）：只手填左侧姓名+密码，绝不点右侧「已注册用户」、不做模糊搜索
        fixed_user = (username or "").strip() or "admin"
        if fixed_user.lower() in {"admin", "administrator"}:
            fixed_user = "admin"
        logs.append(f"管理中心/文件库登录：固定手填账号「{fixed_user}」，禁止点选右侧列表")
        try:
            _set_side_filter(page, "", None)
        except Exception:
            pass
        _fill_login_field(user_loc, fixed_user, "姓名/账号", logs)
        got = _read_username_field(user_loc)
        if got != fixed_user:
            logs.append(f"姓名框被改成「{got}」，强制改回「{fixed_user}」")
            _fill_login_field(user_loc, fixed_user, "姓名/账号", logs)
        _fill_login_field(pass_loc, password, "密码", logs)
        submit_loc, submit_sel = _first_visible(
            page,
            [
                ".auth-panel-main button.auth-btn",
                ".auth-panel-main button:has-text('登录')",
                "button.auth-btn",
                "button[type='submit']",
                ".auth-panel-main button:has-text('登录')",
            ],
        )
        # 避免点到「没有账号？注册」：优先 primary 登录按钮
        if submit_loc is None:
            try:
                submit_loc = page.locator(".auth-panel-main .auth-btn, .auth-panel-main button.el-button--primary").first
                if submit_loc.count() <= 0:
                    submit_loc = None
            except Exception:
                submit_loc = None
        if submit_loc is not None:
            logs.append("点击「登录」提交（固定账号）")
            submit_loc.click(timeout=10000)
        else:
            logs.append("未找到登录按钮，回退 Enter")
            page.keyboard.press("Enter")
        try:
            page.wait_for_load_state("networkidle", timeout=12000)
        except Exception:
            pass
        time.sleep(1.0)
        _dismiss_chrome_password_ui(page, logs)
        # 若仍停在登录页且姓名被改掉，再强制填一次 admin
        if _blocking_login_ui(page):
            err_bits = []
            for tip in ("尚未注册", "密码不正确", "请填写姓名", "登录失败"):
                if _is_visible_text(page, tip, fuzzy=False):
                    err_bits.append(tip)
            again = _read_username_field(user_loc)
            if again != fixed_user:
                logs.append(f"提交后姓名变成「{again}」，再次强制「{fixed_user}」+密码重试一次")
                _fill_login_field(user_loc, fixed_user, "姓名/账号", logs)
                _fill_login_field(pass_loc, password, "密码", logs)
                if submit_loc is not None:
                    submit_loc.click(timeout=10000)
                time.sleep(1.0)
            if _blocking_login_ui(page):
                raise RuntimeError(
                    f"固定账号登录失败 user={fixed_user} tips={err_bits or ['仍在登录页']}"
                )
        after = page_state()
        # 登录后恢复缩放，避免后续菜单点不准；再确认遮罩已消失
        _reset_chrome_zoom_100(page, logs)
        time.sleep(0.4)
        if _blocking_login_ui(page):
            raise RuntimeError(f"固定账号登录后仍见登录遮罩 user={fixed_user}")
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

    # iPortal 等传统表单：直接填账号密码，不做右侧用户列表策略
    chosen_name = (username or "").strip() or (candidates[0] if candidates else "")
    logs.append(f"传统登录表单：填写账号「{chosen_name}」")
    _fill_login_field(user_loc, chosen_name, "姓名/账号", logs)
    _fill_login_field(pass_loc, password, "密码", logs)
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
        loc = _find_text_locator(root, text, exact=False, fuzzy=fuzzy)
        if loc is None:
            continue
        try:
            if loc.is_visible(timeout=600 if not fuzzy else 1000):
                return True
        except Exception:
            continue
    return False


def _find_menu_search_input(page):
    """定位侧栏「搜索菜单...」输入框（图2）。"""
    selectors = [
        "input[placeholder*='搜索菜单']",
        "input[placeholder='搜索菜单...']",
        "input[placeholder*='搜索菜单...']",
        "aside input[placeholder*='搜索']",
        "[class*='sidebar' i] input[placeholder*='搜索']",
        "[class*='sider' i] input[placeholder*='搜索']",
        "input[placeholder*='搜索']",
        "aside input[type='text']",
        "[class*='sidebar' i] input[type='text']",
        "[class*='sider' i] input[type='text']",
        ".el-menu input",
        "nav input[type='text']",
    ]
    for root in _roots(page):
        for selector in selectors:
            try:
                loc = root.locator(selector).first
                if loc.count() > 0 and loc.is_visible(timeout=800):
                    box = loc.bounding_box(timeout=800)
                    if box and box["x"] <= 480:
                        return loc
            except Exception:
                continue
    return None


# 用户图示：∨ 折叠 / ∧ 展开。用 aria / class / 箭头旋转综合判断。
_SIDEBAR_MENU_PROBE_JS = """
([keyword, childKeyword]) => {
  const SIDEBAR_MAX_X = 520;
  const norm = (s) => (s || '').replace(/\\s+/g, ' ').trim();
  const visible = (el) => {
    if (!el) return false;
    const r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) return false;
    const st = window.getComputedStyle(el);
    if (st.display === 'none' || st.visibility === 'hidden' || Number(st.opacity) === 0) return false;
    return r.left <= SIDEBAR_MAX_X && r.top < window.innerHeight && r.bottom > 0;
  };
  const inSidebar = (el) => {
    const r = el.getBoundingClientRect();
    return r.left <= SIDEBAR_MAX_X && r.width > 0 && r.width < 560;
  };
  const labelText = (el) => {
    const clone = el.cloneNode(true);
    clone.querySelectorAll('svg,i,[class*="icon" i],[class*="arrow" i],[class*="caret" i]').forEach(n => n.remove());
    return norm(clone.innerText || clone.textContent || '');
  };
  const candidates = Array.from(document.querySelectorAll(
    'aside *, nav *, [class*="sidebar" i] *, [class*="sider" i] *, [class*="el-menu" i] *, [class*="ant-menu" i] *, [class*="n-menu" i] *, li, a, span, div, p'
  )).filter(el => {
    try { return visible(el) && inSidebar(el); } catch (e) { return false; }
  });

  let best = null;
  let bestScore = 1e9;
  for (const el of candidates) {
    const t = labelText(el);
    if (!t || t.length > 40) continue;
    if (!(t === keyword || t.includes(keyword))) continue;
    // 优先短标签、接近精确匹配
    const score = Math.abs(t.length - keyword.length) + (t === keyword ? 0 : 5);
    if (score < bestScore) {
      best = el;
      bestScore = score;
    }
  }
  if (!best) return { found: false, keyword };

  // 找到可点击的菜单行（子菜单标题 / 菜单项）
  let row = best;
  for (let i = 0; i < 8 && row; i++) {
    const cls = (row.className && String(row.className)) || '';
    const role = (row.getAttribute && row.getAttribute('role')) || '';
    if (
      /sub-menu__title|submenu-title|menu-item|menu__item|el-menu-item|ant-menu-submenu-title|n-menu-item/i.test(cls) ||
      role === 'menuitem' ||
      row.tagName === 'A' ||
      row.tagName === 'BUTTON'
    ) break;
    if (row.parentElement) row = row.parentElement;
  }

  const host = row.closest(
    '.el-sub-menu, .el-submenu, .ant-menu-submenu, [class*="sub-menu" i], [class*="submenu" i], li, div'
  ) || row.parentElement || row;

  const aria = (host.getAttribute('aria-expanded')
    || row.getAttribute('aria-expanded')
    || (host.querySelector('[aria-expanded]') || {}).getAttribute?.('aria-expanded')
    || '').toLowerCase();

  const hostCls = ((host.className && String(host.className)) || '') + ' '
    + ((row.className && String(row.className)) || '');
  let expanded = null;
  if (aria === 'true') expanded = true;
  else if (aria === 'false') expanded = false;
  else if (/is-opened|is-open|is-expanded|expanded|open\\b/i.test(hostCls)
    && !/is-collapsed|collapsed/i.test(hostCls)) expanded = true;
  else if (/is-collapsed|collapsed/i.test(hostCls)) expanded = false;

  // 箭头：旋转角度接近 180 / -180 / 向上 ⇒ 展开；接近 0 / 向下 ⇒ 折叠
  const arrow = row.querySelector(
    '[class*="arrow" i], [class*="caret" i], [class*="expand" i], i, svg'
  );
  if (expanded === null && arrow) {
    const tr = window.getComputedStyle(arrow).transform || '';
    let rot = 0;
    const m = tr.match(/matrix\\(([^)]+)\\)/);
    if (m) {
      const p = m[1].split(',').map(Number);
      if (p.length >= 4) rot = Math.atan2(p[1], p[0]) * 180 / Math.PI;
    }
    const abs = Math.abs(((rot % 360) + 360) % 360);
    // ElementUI 常把箭头旋转 180° 表示展开
    if (abs > 90 && abs < 270) expanded = true;
    else expanded = false;
  }

  // 若子菜单文本已在侧栏可见，视为已展开
  if (childKeyword) {
    const childHit = candidates.some(el => {
      const t = labelText(el);
      return t === childKeyword || t.includes(childKeyword);
    });
    if (childHit) expanded = true;
  }
  if (expanded === null) expanded = false;

  const r = row.getBoundingClientRect();
  // 优先点右侧箭头区域（用户图示的展开/折叠图标），否则点整行
  let clickX = r.left + Math.min(r.width - 18, r.width * 0.88);
  let clickY = r.top + r.height / 2;
  if (arrow) {
    const ar = arrow.getBoundingClientRect();
    if (ar.width > 2 && ar.height > 2) {
      clickX = ar.left + ar.width / 2;
      clickY = ar.top + ar.height / 2;
    }
  }
  row.scrollIntoView({ block: 'center', inline: 'nearest' });
  return {
    found: true,
    keyword,
    expanded: !!expanded,
    text: labelText(row) || labelText(best),
    clickX,
    clickY,
    rowBox: [r.left, r.top, r.right, r.bottom],
  };
}
"""


def _probe_sidebar_menu_item(page, keyword: str, child_keyword: str | None = None) -> dict[str, Any]:
    last: dict[str, Any] = {"found": False, "keyword": keyword}
    for root in _roots(page):
        try:
            info = root.evaluate(_SIDEBAR_MENU_PROBE_JS, [keyword, child_keyword or ""])
            if info and info.get("found"):
                return info
            last = info or last
        except Exception:
            continue
    return last


def _click_xy(page, x: float, y: float) -> None:
    page.mouse.click(float(x), float(y))


def _expand_parent_by_chevron(page, parent_text: str, child_text: str, logs: list[str]) -> bool:
    """
    按展开/折叠箭头操作一级菜单：
    - ∨（折叠）→ 点击展开
    - ∧（已展开）→ 不重复点，直接去点子菜单
    """
    # 先滚一下侧栏，尽量把父菜单滚进视野
    try:
        _reveal_sidebar_text(page, parent_text, exact=False, sidebar_only=True)
    except Exception:
        pass

    info = _probe_sidebar_menu_item(page, parent_text, child_text)
    if not info.get("found"):
        logs.append(f"侧栏未定位到「{parent_text}」（箭头探测）")
        return False

    if info.get("expanded"):
        logs.append(f"「{parent_text}」已是展开态（∧），跳过再点")
        return True

    logs.append(f"「{parent_text}」为折叠态（∨），点击箭头/行展开")
    _click_xy(page, info["clickX"], info["clickY"])
    time.sleep(0.7)

    again = _probe_sidebar_menu_item(page, parent_text, child_text)
    if again.get("expanded") or _is_visible_text(page, child_text):
        logs.append(f"已展开「{parent_text}」")
        return True

    # 再点一次整行文字（有的主题箭头不可点）
    try:
        _click_text_in_roots(page, parent_text, exact=False, sidebar_only=True)
        time.sleep(0.7)
        logs.append(f"已点击「{parent_text}」文字行尝试展开")
        return True
    except Exception as exc:
        logs.append(f"展开「{parent_text}」失败：{exc}")
        return False


def _search_and_click_menu(page, keyword: str, logs: list[str]) -> dict[str, Any] | None:
    """优先用左侧「搜索菜单」定位，比滚动更稳。"""
    search = _find_menu_search_input(page)
    if search is None:
        logs.append("未找到侧栏搜索框，改用箭头/滚动查找")
        return None
    try:
        logs.append(f"使用侧栏搜索：{keyword}")
        search.click(timeout=3000)
        search.fill("")
        search.fill(keyword)
        time.sleep(0.6)
        # 搜索结果里点目标
        for root in _roots(page):
            loc = _find_text_locator(root, keyword, exact=False)
            if loc is None:
                continue
            try:
                loc.scroll_into_view_if_needed(timeout=2000)
                box = loc.bounding_box(timeout=2000)
                if box and box["x"] > 520:
                    continue
                loc.click(timeout=8000)
                logs.append(f"已点击搜索结果「{keyword}」")
                return {
                    "success": True,
                    "text": keyword,
                    "method": "menu_search",
                    "bbox": [box["x"], box["y"], box["x"] + box["width"], box["y"] + box["height"]] if box else None,
                }
            except Exception:
                continue
        # 回车选第一个
        search.press("Enter")
        time.sleep(0.5)
        logs.append(f"搜索后按下 Enter：{keyword}")
        return {"success": True, "text": keyword, "method": "menu_search_enter"}
    except Exception as exc:
        logs.append(f"侧栏搜索失败：{exc}")
        try:
            search.fill("")
        except Exception:
            pass
        return None


def _collapse_all_sidebar_menus(page, logs: list[str]) -> int:
    """
    只操作左侧侧栏：把已展开（∧）的一级菜单全部点成折叠（∨）。
    不点击页面主内容区，避免影响原业务页。
    """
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
        # 从下往上折，减少布局跳动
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


@_on_pw_thread
def prepare_icord_home() -> dict[str, Any]:
    """
    观察 iCoRD 首页时调用：
    1) 只最大化/操作自动化浏览器（不动用户 8091 工作台）
    2) 侧栏全部折叠
    3) 缩放到 50%
    """
    global _page
    page = _require_page_impl()
    logs: list[str] = []
    # 若当前不在 iCoRD，尽量切到含 icord 的标签（仍在同一自动化 browser 内）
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

    _ensure_maximized_and_zoom(page, zoom=0.5)
    logs.append("自动化窗口已最大化（未操作其它浏览器）")
    _collapse_all_sidebar_menus(page, logs)
    zoom_info = _set_chrome_zoom_50(page, logs)
    time.sleep(0.3)
    return {
        "success": True,
        "logs": logs,
        "zoom": 0.5,
        "zoomDetail": zoom_info,
        "url": getattr(page, "url", None),
        "title": page.title() if hasattr(page, "title") else None,
    }


def _try_navigate_at_current_zoom(
    page,
    parent_text: str,
    child_text: str,
    logs: list[str],
) -> dict[str, Any] | None:
    """在当前缩放下尝试：折叠 → 一级 → 二级 → 搜索。成功返回结果，失败返回 None。"""
    try:
        search = _find_menu_search_input(page)
        if search is not None:
            search.fill("")
            page.keyboard.press("Escape")
            time.sleep(0.15)
    except Exception:
        pass

    _collapse_all_sidebar_menus(page, logs)

    try:
        logs.append(f"定位一级菜单「{parent_text}」")
        expanded = _expand_parent_by_chevron(page, parent_text, child_text, logs)
        if not expanded:
            try:
                _click_text_in_roots(page, parent_text, exact=False, sidebar_only=True)
            except Exception:
                _click_text_in_roots(page, parent_text, exact=False, sidebar_only=False)
            expanded = True
            time.sleep(0.6)
            logs.append(f"已点击一级菜单「{parent_text}」")
        if not _is_visible_text(page, child_text):
            _reveal_sidebar_text(page, child_text, exact=False, sidebar_only=True)
        logs.append(f"定位二级菜单「{child_text}」")
        try:
            result = _click_text_in_roots(page, child_text, exact=False, sidebar_only=True)
        except Exception:
            result = _click_text_in_roots(page, child_text, exact=False, sidebar_only=False)
        try:
            page.wait_for_load_state("networkidle", timeout=6000)
        except Exception:
            pass
        time.sleep(0.5)
        logs.append(f"已进入「{child_text}」")
        return {
            "success": True,
            "parent": parent_text,
            "child": child_text,
            "expanded": bool(expanded),
            "method": "collapse_then_l1_l2",
            "logs": logs,
            **result,
        }
    except Exception as exc:
        logs.append(f"折叠/一级/二级失败：{exc}")

    logs.append(f"改用「搜索菜单...」搜索「{child_text}」")
    hit = _search_and_click_menu(page, child_text, logs)
    if hit:
        try:
            page.wait_for_load_state("networkidle", timeout=6000)
        except Exception:
            pass
        time.sleep(0.5)
        return {
            "success": True,
            "parent": parent_text,
            "child": child_text,
            "expanded": False,
            "method": "menu_search_fallback",
            "logs": logs,
            **hit,
        }

    logs.append(f"再搜索一级「{parent_text}」后点二级")
    parent_hit = _search_and_click_menu(page, parent_text, logs)
    if parent_hit:
        time.sleep(0.5)
        try:
            try:
                result = _click_text_in_roots(page, child_text, exact=False, sidebar_only=True)
            except Exception:
                result = _click_text_in_roots(page, child_text, exact=False, sidebar_only=False)
            try:
                page.wait_for_load_state("networkidle", timeout=6000)
            except Exception:
                pass
            time.sleep(0.5)
            logs.append(f"搜索一级后已进入「{child_text}」")
            return {
                "success": True,
                "parent": parent_text,
                "child": child_text,
                "expanded": True,
                "method": "menu_search_parent_then_child",
                "logs": logs,
                **result,
            }
        except Exception as exc:
            logs.append(f"搜索一级后点子菜单仍失败：{exc}")
    return None


@_on_pw_thread
def navigate_sidebar_menu(parent_text: str, child_text: str) -> dict[str, Any]:
    """
    统一找菜单（工单导出 / 外发泰国共用）：
    找不到时按 50% → 75% → 100% 切换缩放重试。
    每档：全部折叠 → 一级 → 二级 → 搜索菜单。
    """
    page = _require_page_impl()
    logs: list[str] = []
    parent_text = (parent_text or "").strip()
    child_text = (child_text or "").strip()
    if not parent_text or not child_text:
        raise ValueError("parent/child menu text required")

    try:
        _maximize_via_cdp(page)
    except Exception:
        pass

    zoom_levels = (0.5, 0.75, 1.0)  # 50% / 75% / 100%
    last_error: Exception | None = None
    logs.append(
        f"找菜单「{parent_text}」→「{child_text}」：找不到则依次尝试缩放 "
        + " / ".join(f"{int(z * 100)}%" for z in zoom_levels)
    )

    for zoom in zoom_levels:
        pct = int(round(zoom * 100))
        logs.append(f"—— 尝试缩放 {pct}% ——")
        try:
            _set_page_zoom(page, zoom, logs)
            time.sleep(0.25)
        except Exception as exc:
            logs.append(f"缩放 {pct}% 失败：{exc}")
            last_error = exc
            continue
        try:
            hit = _try_navigate_at_current_zoom(page, parent_text, child_text, logs)
            if hit:
                hit["zoom"] = zoom
                hit["zoomPercent"] = pct
                logs.append(f"在缩放 {pct}% 下找到并进入菜单")
                hit["logs"] = logs
                return hit
            logs.append(f"缩放 {pct}% 下未找到菜单，切换下一档")
        except Exception as exc:
            last_error = exc
            logs.append(f"缩放 {pct}% 尝试异常：{exc}")

    raise LookupError(
        f"找不到菜单「{parent_text}」→「{child_text}」"
        f"（已试缩放 {[int(z * 100) for z in zoom_levels]}%）：{last_error}"
    )


@_on_pw_thread
def switch_tab_by_url(url_fragment: str) -> dict[str, Any]:
    global _page
    page = _require_page()
    logs: list[str] = []
    fragment = (url_fragment or "").strip().lower()
    if not fragment:
        raise ValueError("url fragment required")
    matched = None
    for candidate in page.context.pages:
        current = (candidate.url or "").lower()
        if fragment in current:
            matched = candidate
            break
    if matched is None:
        raise LookupError(f"no browser tab contains: {url_fragment}")
    _page = matched
    try:
        matched.bring_to_front()
    except Exception:
        pass
    # 切到业务页后恢复 100%，避免菜单 50% 缩放带到登录/导出页
    _reset_chrome_zoom_100(matched, logs)
    logs.append(f"已切换到标签页：{matched.title() or matched.url}")
    return {"success": True, "url": matched.url, "title": matched.title(), "fragment": url_fragment, "logs": logs}



@_on_pw_thread
def click_and_download(text: str, directory: str | None = None, pattern: str = "*.xlsx", timeout: float = 90.0) -> dict[str, Any]:
    page = _require_page()
    download_dir = Path(directory) if directory else (_download_dir or _default_download_dir())
    download_dir.mkdir(parents=True, exist_ok=True)
    assert_safe_path(download_dir)

    before = {p.name for p in download_dir.glob(pattern)}
    clicked = False
    last_error: Exception | None = None

    for root in _roots(page):
        loc = _find_text_locator(root, text, exact=False)
        if loc is None:
            continue
        try:
            with page.expect_download(timeout=int(timeout * 1000)) as download_info:
                loc.click(timeout=10000)
            download = download_info.value
            suggested = download.suggested_filename or f"export_{int(time.time())}.xlsx"
            target = download_dir / suggested
            download.save_as(str(target))
            return {"success": True, "path": str(target.resolve()), "filename": suggested, "method": "download_event"}
        except Exception as exc:
            last_error = exc
            try:
                loc.click(timeout=10000)
                clicked = True
            except Exception:
                continue

    if clicked:
        deadline = time.time() + timeout
        while time.time() < deadline:
            files = [p for p in download_dir.glob(pattern) if p.name not in before]
            if files:
                newest = max(files, key=lambda p: p.stat().st_mtime)
                return {"success": True, "path": str(newest.resolve()), "filename": newest.name, "method": "directory_poll"}
            time.sleep(0.5)

    raise RuntimeError(f"download failed for button {text}: {last_error}")


@_on_pw_thread
def open_downloaded_file(path: str) -> dict[str, Any]:
    target = assert_safe_path(path)
    if not target.is_file():
        raise FileNotFoundError(f"file not found: {target}")
    os.startfile(str(target))
    return {"success": True, "path": str(target), "opened": True}


def fetch_icord_cookies(
    username: str = "jinrong.lai",
    password_credential_id: str = "IPORTAL_PASSWORD",
    portal_url: str = "https://portal.innolight.com:50001/go/iCoRD",
) -> dict[str, Any]:
    """独立拉 Cookie（自建 Playwright，不占用浏览器会话线程）。"""
    import sys
    from pathlib import Path

    root = Path(__file__).resolve().parents[2]
    if str(root) not in sys.path:
        sys.path.insert(0, str(root))
    from common.icord_cookie_fetch import fetch_icord_cookies as _fetch_shared

    return _fetch_shared(username, get_secret(password_credential_id), portal_url)
