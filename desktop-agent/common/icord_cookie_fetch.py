"""Shared iCoRD cookie fetch (Windows / Linux executor).

Playwright Sync API 不能在已有 asyncio 事件循环的线程里启动（FastAPI/uvicorn
工作线程偶发也会带上 loop）。本模块始终在独立线程中跑 Sync API。
"""

from __future__ import annotations

import sys
import time
from concurrent.futures import ThreadPoolExecutor
from typing import Any

# 专用线程：避免 Sync API 撞上 asyncio loop；与 executor 浏览器会话线程隔离
_ICORD_PW_POOL = ThreadPoolExecutor(max_workers=1, thread_name_prefix="icord-cookie-pw")


def _import_playwright():
    from playwright.sync_api import sync_playwright

    return sync_playwright


def _launch_browser(playwright):
    if sys.platform == "win32":
        try:
            return playwright.chromium.launch(
                headless=False,
                channel="chrome",
                args=["--disable-infobars"],
            )
        except Exception:
            pass
    return playwright.chromium.launch(headless=True, args=["--disable-infobars"])


def _fetch_icord_cookies_sync(
    username: str,
    password: str,
    portal_url: str,
) -> dict[str, Any]:
    want = ["ASP.NET_SessionId", "token_ICORD_api"]
    logs: list[str] = []
    pw_cls = _import_playwright()
    playwright = pw_cls().start()
    browser = None

    def _collect(context) -> dict[str, str]:
        found: dict[str, str] = {}
        for cookie in context.cookies():
            name = cookie.get("name")
            value = cookie.get("value")
            if name in want and value:
                found[name] = value
        return found

    def _try_login(page, label: str) -> None:
        try:
            pass_loc = page.locator("input[type='password']").first
            if pass_loc.count() <= 0 or not pass_loc.is_visible(timeout=2500):
                logs.append(f"{label}_no_password")
                return
            user_sel = (
                "input[name='username'], input[name='user'], input[placeholder*='用户'], "
                "input[placeholder*='账号'], input[placeholder*='工号'], input[type='text']"
            )
            page.locator(user_sel).first.fill(username, timeout=10000)
            pass_loc.fill(password, timeout=10000)
            btn = page.locator(
                "button[type='submit'], button:has-text('登录'), button:has-text('Login'), "
                ".el-button--primary:has-text('登录')"
            ).first
            if btn.count() > 0:
                btn.click(timeout=10000)
            else:
                page.keyboard.press("Enter")
            logs.append(f"{label}_login_submitted")
            try:
                page.wait_for_load_state("networkidle", timeout=20000)
            except Exception:
                pass
            page.wait_for_timeout(3500)
        except Exception as exc:
            logs.append(f"{label}_login_skip={exc}")

    try:
        browser = _launch_browser(playwright)
        context = browser.new_context(ignore_https_errors=True, no_viewport=True)
        page = context.new_page()
        page.goto(portal_url, wait_until="domcontentloaded", timeout=90000)
        page.wait_for_timeout(2500)
        logs.append(f"goto={page.url}")

        page.wait_for_timeout(4000)
        _try_login(page, "portal")

        map_cookies = _collect(context)
        deadline = time.time() + 40
        while time.time() < deadline and not all(name in map_cookies for name in want):
            for pge in list(context.pages):
                url = pge.url or ""
                if "rdcs.innolight.com" in url or "login" in url.lower():
                    if "login" in url.lower():
                        _try_login(pge, "rdcs_tab")
                    map_cookies = _collect(context)
            if all(name in map_cookies for name in want):
                break
            page.wait_for_timeout(1200)
            map_cookies = _collect(context)

        if not all(name in map_cookies for name in want):
            try:
                page.goto(
                    "https://rdcs.innolight.com:20080/vue/",
                    wait_until="domcontentloaded",
                    timeout=30000,
                )
                page.wait_for_timeout(2500)
                logs.append(f"rdcs_home={page.url}")
                if "login" in (page.url or "").lower():
                    _try_login(page, "rdcs_home")
                map_cookies = _collect(context)
                end2 = time.time() + 15
                while time.time() < end2 and not all(name in map_cookies for name in want):
                    page.wait_for_timeout(1000)
                    map_cookies = _collect(context)
            except Exception as exc:
                logs.append(f"rdcs_goto_error={exc}")

        complete = all(name in map_cookies for name in want)
        cookie_text = "\n".join(f"{name}={map_cookies.get(name, '')}" for name in want)
        return {
            "success": complete,
            "complete": complete,
            "cookies": cookie_text,
            "map": {name: map_cookies.get(name, "") for name in want},
            "missing": [name for name in want if name not in map_cookies],
            "logs": logs,
            "urls": [p.url for p in context.pages],
        }
    finally:
        if browser is not None:
            try:
                browser.close()
            except Exception:
                pass
        try:
            playwright.stop()
        except Exception:
            pass


def fetch_icord_cookies(
    username: str,
    password: str,
    portal_url: str = "https://portal.innolight.com:50001/go/iCoRD",
) -> dict[str, Any]:
    """Fetch cookies; always runs Playwright Sync API off the caller's thread."""
    future = _ICORD_PW_POOL.submit(_fetch_icord_cookies_sync, username, password, portal_url)
    return future.result(timeout=300)
