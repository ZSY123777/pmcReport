from __future__ import annotations

import sys
import time
from pathlib import Path
from typing import Any

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from api.deps import new_ids, run_action
from api.schemas import (
    AppBody,
    BrowserGotoBody,
    BrowserLoginBody,
    BrowserFetchIcordCookiesBody,
    BrowserClickTextBody,
    BrowserFillCredentialBody,
    BrowserMenuBody,
    BrowserSwitchTabBody,
    BrowserDownloadBody,
    BrowserSelectorBody,
    BrowserStartBody,
    CredentialBody,
    DragBody,
    FileCopyBody,
    FileExistsBody,
    FileListBody,
    FileOpenBody,
    FileWaitBody,
    GenericActionBody,
    HotkeyBody,
    IdsBody,
    KeyBody,
    MousePoint,
    ScreenshotBody,
    ScrollBody,
    TypeBody,
    UiFindBody,
    WindowBody,
)
from app.launcher import is_running, start_app
from browser import playwright_driver as browser
from config.settings import settings
from file import ops as file_ops
from keyboard import controller as keyboard
from mouse import controller as mouse
from screenshot.capture import capture, capture_after_stable
from security.credentials import fill_credential, has_credential, type_credential
from security.guard import SafetyError
from ui.automation import dump_foreground, find_element
from window import controller as window

_EXECUTOR_PKG = Path(__file__).resolve().parents[1]
_DESKTOP_ROOT = _EXECUTOR_PKG.parent
if str(_DESKTOP_ROOT) not in sys.path:
    sys.path.insert(0, str(_DESKTOP_ROOT))
from shared.deploy_version import deploy_version_payload


def create_app() -> FastAPI:
    app = FastAPI(title="Ubuntu Executor", version="1.0.0")

    @app.exception_handler(SafetyError)
    async def safety_handler(_: Request, exc: SafetyError):
        return JSONResponse(status_code=403, content={"success": False, "error": str(exc)})

    @app.exception_handler(LookupError)
    async def lookup_handler(_: Request, exc: LookupError):
        return JSONResponse(status_code=404, content={"success": False, "error": str(exc)})

    @app.exception_handler(RequestValidationError)
    async def valid_handler(_: Request, exc: RequestValidationError):
        return JSONResponse(status_code=422, content={"success": False, "error": "invalid request", "detail": exc.errors()})

    @app.exception_handler(Exception)
    async def generic_handler(_: Request, exc: Exception):
        return JSONResponse(status_code=500, content={"success": False, "error": str(exc)})

    @app.get("/health")
    def health():
        payload = {
            "ok": True,
            "role": "ubuntu-executor",
            "playwright": browser.available(),
            "headless": bool(settings.headless),
            "ts": int(time.time() * 1000),
        }
        payload.update(deploy_version_payload())
        return payload

    def _ids(body) -> tuple[str, str | None]:
        return new_ids(body)

    @app.post("/screenshot")
    def screenshot(body: ScreenshotBody | None = None):
        body = body or ScreenshotBody()
        rid, aid = _ids(body)
        def _run():
            if body.waitStable:
                return capture_after_stable(monitor=body.monitor, image_format=body.format)
            return capture(monitor=body.monitor, image_format=body.format)
        return run_action(aid, rid, _run)

    @app.post("/mouse/move")
    def mouse_move(body: MousePoint):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: mouse.move(body.x, body.y))

    @app.post("/mouse/click")
    def mouse_click(body: MousePoint):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: mouse.click(body.x, body.y, button=body.button))

    @app.post("/mouse/double_click")
    def mouse_double_click(body: MousePoint):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: mouse.double_click(body.x, body.y))

    @app.post("/mouse/scroll")
    def mouse_scroll(body: ScrollBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: mouse.scroll(body.amount, body.x, body.y))

    @app.post("/mouse/drag")
    def mouse_drag(body: DragBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: mouse.drag(body.x1, body.y1, body.x2, body.y2))

    @app.post("/keyboard/type")
    def keyboard_type(body: TypeBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: keyboard.type_text(body.text))

    @app.post("/keyboard/press")
    def keyboard_press(body: KeyBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: keyboard.press(body.key))

    @app.post("/keyboard/hotkey")
    def keyboard_hotkey(body: HotkeyBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: keyboard.hotkey(body.keys))

    @app.get("/window/list")
    def window_list():
        return {"success": True, "windows": window.list_windows()}

    @app.post("/window/activate")
    def window_activate(body: WindowBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: window.activate(body.title, body.process, body.hwnd))

    @app.post("/window/minimize")
    def window_minimize(body: WindowBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: window.minimize(body.title, body.process, body.hwnd))

    @app.post("/window/maximize")
    def window_maximize(body: WindowBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: window.maximize(body.title, body.process, body.hwnd))

    @app.post("/window/close")
    def window_close(body: WindowBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: window.close(body.title, body.process, body.hwnd))

    @app.post("/file/exists")
    def file_exists(body: FileExistsBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: file_ops.exists(body.path))

    @app.post("/file/list")
    def file_list(body: FileListBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: file_ops.list_dir(body.directory, body.pattern))

    @app.post("/file/wait")
    def file_wait(body: FileWaitBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: file_ops.wait_file(body.path, body.directory, body.pattern, body.timeout))

    @app.post("/file/copy")
    def file_copy(body: FileCopyBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: file_ops.copy_file(body.source, body.dest_dir, body.dest_name))

    @app.post("/file/info")
    def file_info(body: FileExistsBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: file_ops.file_info(body.path))

    @app.post("/file/open")
    def file_open(body: FileOpenBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: file_ops.open_file(body.path))

    @app.post("/app/start")
    def app_start(body: AppBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: start_app(body.name, body.args))

    @app.post("/app/running")
    def app_running(body: AppBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: is_running(body.name))

    @app.post("/ui/find")
    def ui_find(body: UiFindBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: find_element(body.name, body.automationId, body.controlType, body.timeout))

    @app.get("/ui/foreground")
    def ui_foreground():
        return dump_foreground()

    @app.post("/browser/start")
    def browser_start(body: BrowserStartBody | None = None):
        body = body or BrowserStartBody()
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.connect_or_launch(force=body.force))

    @app.post("/browser/goto")
    def browser_goto(body: BrowserGotoBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.goto(body.url, body.force))

    @app.post("/browser/fill")
    def browser_fill(body: BrowserSelectorBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.fill(body.selector, body.text or ""))

    @app.post("/browser/click")
    def browser_click(body: BrowserSelectorBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.click_selector(body.selector))

    @app.post("/browser/press")
    def browser_press(body: BrowserSelectorBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.press(body.key or "Enter"))

    @app.post("/browser/locator")
    def browser_locator(body: BrowserSelectorBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.locator_box(body.selector))

    @app.get("/browser/state")
    def browser_state():
        return browser.page_state()

    @app.post("/browser/login_if_needed")
    def browser_login_if_needed(body: BrowserLoginBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.login_if_needed(body.username, body.password_credential_id))

    @app.post("/browser/fetch_icord_cookies")
    def browser_fetch_icord_cookies(body: BrowserFetchIcordCookiesBody | None = None):
        body = body or BrowserFetchIcordCookiesBody()
        rid, aid = _ids(body)
        return run_action(
            aid,
            rid,
            lambda: browser.fetch_icord_cookies(
                body.username,
                body.password_credential_id,
                body.portal_url,
            ),
        )

    @app.post("/browser/click_text")
    def browser_click_text(body: BrowserClickTextBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.click_text(body.text, body.exact))

    @app.post("/browser/navigate_menu")
    def browser_navigate_menu(body: BrowserMenuBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.navigate_sidebar_menu(body.parent, body.child))

    @app.post("/browser/switch_tab")
    def browser_switch_tab(body: BrowserSwitchTabBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.switch_tab_by_url(body.url))

    @app.post("/browser/prepare_icord_home")
    def browser_prepare_icord_home(body: IdsBody | None = None):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.prepare_icord_home())

    @app.post("/browser/download_click")
    def browser_download_click(body: BrowserDownloadBody):
        rid, aid = _ids(body)
        return run_action(
            aid,
            rid,
            lambda: browser.click_and_download(body.text, body.directory, body.pattern, body.timeout),
        )

    @app.post("/browser/open_file")
    def browser_open_file(body: FileOpenBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.open_downloaded_file(body.path))

    @app.post("/browser/fill_credential")
    def browser_fill_credential(body: BrowserFillCredentialBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: fill_credential(body.selector, body.credential_id))

    @app.get("/browser/snapshot")
    def browser_snapshot():
        return browser.snapshot()

    @app.get("/browser/current")
    def browser_current():
        return browser.current()

    @app.post("/credential/has")
    def credential_has(body: CredentialBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: has_credential(body.credential_id))

    @app.post("/credential/type")
    def credential_type(body: CredentialBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: type_credential(body.credential_id))

    @app.post("/action")
    def generic_action(body: GenericActionBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: dispatch(body))

    return app


def dispatch(body: GenericActionBody) -> dict[str, Any]:
    action = (body.action or "").strip().lower()
    if action == "screenshot":
        return capture_after_stable()
    if action == "move":
        return mouse.move(body.x or 0, body.y or 0)
    if action == "click":
        return mouse.click(body.x or 0, body.y or 0, button=body.button)
    if action in {"double_click", "doubleclick"}:
        return mouse.double_click(body.x or 0, body.y or 0)
    if action in {"right_click", "rightclick"}:
        return mouse.click(body.x or 0, body.y or 0, button="right")
    if action == "scroll":
        return mouse.scroll(body.amount or 0, body.x, body.y)
    if action == "drag":
        return mouse.drag(body.x1 or 0, body.y1 or 0, body.x2 or 0, body.y2 or 0)
    if action == "type":
        return keyboard.type_text(body.text or "")
    if action == "press":
        return keyboard.press(body.key or "enter")
    if action == "hotkey":
        return keyboard.hotkey(body.keys or [])
    if action == "wait":
        time.sleep(float(body.seconds or 1.0))
        return {"success": True, "waited": body.seconds or 1.0}
    if action == "activate_window":
        return window.activate(body.title, body.process, body.hwnd)
    if action == "close_window":
        return window.close(body.title, body.process, body.hwnd)
    if action == "open_url":
        browser.connect_or_launch()
        return browser.goto(body.url or "")
    if action == "file_exists":
        return file_ops.exists(body.path or "")
    if action == "wait_file":
        return file_ops.wait_file(body.path, body.directory, body.pattern, body.timeout or 60)
    if action == "start_app":
        return start_app(body.name or "")
    if action == "type_credential":
        return type_credential(body.credential_id or "")
    raise ValueError(f"unsupported action: {body.action}")
