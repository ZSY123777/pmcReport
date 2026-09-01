from __future__ import annotations

import os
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
    base = os.environ.get("USERPROFILE") or os.path.expanduser("~")
    return Path(base) / "Downloads"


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
    yield page
    for frame in page.frames:
        if frame != page.main_frame:
            yield frame


def _find_text_locator(root: Any, text: str, exact: bool = False):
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
    if exact:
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


def fill(selector: str, text: str) -> dict[str, Any]:
    page = _require_page()
    loc = page.locator(selector).first
    loc.wait_for(state="visible", timeout=10000)
    loc.fill(text, timeout=10000)
    return {"success": True, "selector": selector}


def fill_credential(selector: str, credential_id: str) -> dict[str, Any]:
    secret = get_secret(credential_id)
    return fill(selector, secret)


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


def _fill_login_field_simple(loc, value: str, label: str, logs: list[str]) -> None:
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
        fixed_user = (username or "").strip() or "admin"
        if fixed_user.lower() in {"admin", "administrator"}:
            fixed_user = "admin"
        logs.append(f"管理中心/文件库登录：固定手填账号「{fixed_user}」，禁止点选右侧列表")
        try:
            _set_side_filter(page, "", None)
        except Exception:
            pass
        _fill_login_field_simple(user_loc, fixed_user, "姓名/账号", logs)
        got = _read_username_field(user_loc)
        if got != fixed_user:
            logs.append(f"姓名框被改成「{got}」，强制改回「{fixed_user}」")
            _fill_login_field_simple(user_loc, fixed_user, "姓名/账号", logs)
        _fill_login_field_simple(pass_loc, password, "密码", logs)
        submit_loc, submit_sel = _first_visible(
            page,
            [
                ".auth-panel-main button.auth-btn",
                ".auth-panel-main button:has-text('登录')",
                "button.auth-btn",
                "button[type='submit']",
                "input[type='submit']",
            ],
        )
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
        if _blocking_login_ui(page):
            again = _read_username_field(user_loc)
            if again != fixed_user:
                logs.append(f"提交后姓名变成「{again}」，再次强制「{fixed_user}」+密码重试一次")
                _fill_login_field_simple(user_loc, fixed_user, "姓名/账号", logs)
                _fill_login_field_simple(pass_loc, password, "密码", logs)
                if submit_loc is not None:
                    submit_loc.click(timeout=10000)
                time.sleep(1.0)
            if _blocking_login_ui(page):
                raise RuntimeError(f"固定账号登录失败 user={fixed_user}")
        after = page_state()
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


def _is_visible_text(page, text: str) -> bool:
    for root in _roots(page):
        loc, _ = _find_text_locator(root, text, exact=False)
        if loc is None:
            continue
        try:
            if loc.is_visible(timeout=1000):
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
    global _page
    page = _require_page()
    logs: list[str] = []
    fragment = (url_fragment or "").strip().lower()
    if not fragment:
        raise ValueError("url fragment required")
    matched = None
    for candidate in page.context.pages:
        current = (candidate.url or "").lower()
        if fragment.lower() in current:
            matched = candidate
            break
    if matched is None:
        raise LookupError(f"no browser tab contains: {url_fragment}")
    _page = matched
    try:
        matched.bring_to_front()
    except Exception:
        pass
    logs.append(f"已切换到标签页：{matched.title() or matched.url}")
    return {"success": True, "url": matched.url, "title": matched.title(), "fragment": url_fragment, "logs": logs}


def click_and_download(text: str, directory: str | None = None, pattern: str = "*.xlsx", timeout: float = 90.0) -> dict[str, Any]:
    with _download_lock:
        return _click_and_download_locked(text, directory, pattern, timeout)


def _click_and_download_locked(text: str, directory: str | None, pattern: str, timeout: float) -> dict[str, Any]:
    page = _require_page()
    logs: list[str] = []
    download_dir = Path(directory) if directory else (_download_dir or _default_download_dir())
    download_dir.mkdir(parents=True, exist_ok=True)
    assert_safe_path(download_dir)

    before = {p.name for p in download_dir.glob(pattern)}
    loc = None
    label = text
    variants = []
    for item in [text, "开始导出", "Excel导出", "导出Excel", "Excel 导出", "导出"]:
        if item and item not in variants:
            variants.append(item)
    for button_text in variants:
        for root in _roots(page):
            found, matched = _find_text_locator(root, button_text, exact=False)
            if found is not None:
                loc = found
                label = matched or button_text
                break
        if loc is not None:
            break
    if loc is None:
        raise RuntimeError(f"download failed: 页面上未找到导出按钮「{text}」")

    _append_log(logs, f"在页面上找到按钮「{label}」")
    _append_log(logs, f"模拟鼠标点击「{label}」开始下载")
    last_error: Exception | None = None
    try:
        with page.expect_download(timeout=int(timeout * 1000)) as download_info:
            loc.click(timeout=10000)
        download = download_info.value
        suggested = download.suggested_filename or f"export_{int(time.time())}.xlsx"
        target = download_dir / suggested
        download.save_as(str(target))
        _append_log(logs, f"文件已保存到：{target}")
        return {
            "success": True,
            "path": str(target.resolve()),
            "filename": suggested,
            "method": "download_event",
            "button": label,
            "logs": logs,
        }
    except Exception as exc:
        last_error = exc
        _append_log(logs, f"Playwright 下载事件未捕获（{exc}），改为扫描下载目录")

    deadline = time.time() + timeout
    while time.time() < deadline:
        files = [p for p in download_dir.glob(pattern) if p.name not in before]
        if files:
            newest = max(files, key=lambda p: p.stat().st_mtime)
            _append_log(logs, f"文件已保存到：{newest}")
            return {
                "success": True,
                "path": str(newest.resolve()),
                "filename": newest.name,
                "method": "directory_poll",
                "button": label,
                "logs": logs,
            }
        time.sleep(0.5)
    raise RuntimeError(f"download failed for button {label}: {last_error}")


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
