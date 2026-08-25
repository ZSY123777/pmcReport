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


def _normalize_menu_text(text: str) -> str:
    return (text or "").replace("（", "(").replace("）", ")").strip()


def _child_text_variants(text: str) -> list[str]:
    base = _normalize_menu_text(text)
    variants = [base, text.strip()]
    if "苏州" in base:
        variants.append("工单信息(苏州)")
        variants.append("工单信息（苏州）")
    if "外发泰国" in base or base == "外发泰国":
        variants.extend(["外发泰国-台账", "OutTH", "外发 TH"])
    if base == "物料":
        variants.extend(["数据与计划", "物料总需求"])
    out: list[str] = []
    for item in variants:
        if item and item not in out:
            out.append(item)
    return out


def _find_text_locator(root: Any, text: str, exact: bool = False):
    for candidate in _child_text_variants(text) if not exact else [text]:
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
    """文件库/OutTH 会在业务页上盖登录遮罩；遮罩在时绝不能当成已登录。"""
    if _visible_password_count(page) > 0:
        return True
    for marker in ("文件库登录", "请输入真实姓名与密码", "正在恢复登录"):
        if _is_visible_text(page, marker):
            return True
    return False


def _wait_session_restore(page, logs: list[str], timeout: float = 15.0) -> None:
    deadline = time.time() + timeout
    saw = False
    while time.time() < deadline:
        if not _is_visible_text(page, "正在恢复登录"):
            if saw:
                logs.append("文件库会话恢复结束")
            return
        saw = True
        time.sleep(0.4)
    logs.append("等待「正在恢复登录」超时，继续检测登录表单")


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
    _wait_session_restore(page, logs)
    state = page_state()
    if state.get("loggedIn") and not state.get("loginRequired"):
        logs.append("检测到已登录（无登录遮罩），跳过登录")
        return {"success": True, "skipped": True, "reason": "already logged in", "logs": logs, **state}

    logs.append("检测到登录页/登录遮罩，准备登录")
    user_selectors = [
            "input[placeholder*='姓名']",
            "input[placeholder='姓名']",
            "input[name='username']",
            "input[name='user']",
            "input[name='j_username']",
            "input[id*='user' i]",
            "input[placeholder*='账号']",
            "input[placeholder*='用户']",
            "input[type='text']",
            "input[type='email']",
    ]
    user_loc = pass_loc = None
    user_sel = pass_sel = None
    form_deadline = time.time() + 8.0
    while time.time() < form_deadline:
        user_loc, user_sel = _first_visible(page, user_selectors)
        pass_loc, pass_sel = _first_visible(page, ["input[type='password']"])
        if user_loc is not None and pass_loc is not None:
            break
        refreshed = page_state()
        if refreshed.get("loggedIn") and not refreshed.get("loginRequired"):
            logs.append("等待表单时确认已登录，跳过登录")
            return {"success": True, "skipped": True, "reason": "already logged in", "logs": logs, **refreshed}
        time.sleep(0.4)
    if user_loc is None or pass_loc is None:
        raise LookupError("login form not found")

    logs.append(f"模拟键盘输入账号：{username}")
    user_loc.fill(username, timeout=10000)
    logs.append(f"模拟键盘输入密码：******（凭证 {password_credential_id}）")
    pass_loc.fill(get_secret(password_credential_id), timeout=10000)

    submit_loc, submit_sel = _first_visible(
        page,
        [
            "button[type='submit']",
            "input[type='submit']",
            "button:has-text('登录')",
            "button:has-text('Login')",
            "text=登录",
        ],
    )
    if submit_loc is not None:
        logs.append("模拟鼠标点击「登录」按钮")
        submit_loc.click(timeout=10000)
    else:
        logs.append("模拟键盘按下 Enter 提交登录")
        page.keyboard.press("Enter")

    try:
        page.wait_for_load_state("networkidle", timeout=12000)
    except Exception:
        pass
    time.sleep(1.5)
    _dismiss_chrome_password_ui(page, logs)
    wait_until = time.time() + 12.0
    while time.time() < wait_until and _blocking_login_ui(page):
        time.sleep(0.4)
    after = page_state()
    if after.get("loginRequired"):
        _dismiss_chrome_password_ui(page, logs)
        after = page_state()
    if after.get("loginRequired"):
        raise RuntimeError("login still required after submit")
    logs.append(f"登录成功，当前页面：{after.get('title') or after.get('url') or '首页'}")
    return {
        "success": True,
        "skipped": False,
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
