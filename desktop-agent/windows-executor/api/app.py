from __future__ import annotations

import time
from typing import Any

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from api.deps import new_ids, run_action
from api.schemas import (
    AppBody,
    BrowserGotoBody,
    BrowserPrepareBody,
    BrowserLoginBody,
    BrowserFluxPlantsBody,
    BrowserFluxWaitBody,
    BrowserFetchIcordCookiesBody,
    BrowserClickTextBody,
    BrowserFillCredentialBody,
    BrowserMenuBody,
    BrowserNearLabelBody,
    BrowserSelectBody,
    BrowserSwitchTabBody,
    BrowserFrameGotoBody,
    BrowserDownloadBody,
    BrowserSelectorBody,
    BrowserTextListBody,
    BrowserJsClickBody,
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
from file import ops as file_ops
from keyboard import controller as keyboard
from mouse import controller as mouse
from screenshot.capture import capture, capture_after_stable
from security.credentials import fill_credential, has_credential, type_credential
from security.guard import SafetyError
from ui.automation import dump_foreground, find_element, find_element_contains
from window import controller as window


def create_app() -> FastAPI:
    app = FastAPI(title="Windows Executor", version="1.0.0")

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
        return {"ok": True, "role": "windows-executor", "playwright": browser.available(), "ts": int(time.time() * 1000)}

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

    @app.post("/keyboard/paste")
    def keyboard_paste(body: TypeBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: keyboard.paste_text(body.text or ""))

    @app.post("/keyboard/ensure_english")
    def keyboard_ensure_english(body: IdsBody | None = None):
        body = body or IdsBody()
        rid, aid = _ids(body)
        return run_action(aid, rid, keyboard.ensure_english_input)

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
        if getattr(body, "nameContains", None):
            return run_action(
                aid,
                rid,
                lambda: find_element_contains(body.nameContains, body.controlType, body.timeout),
            )
        return run_action(aid, rid, lambda: find_element(body.name, body.automationId, body.controlType, body.timeout))

    @app.get("/ui/foreground")
    def ui_foreground():
        return dump_foreground()

    @app.post("/browser/start")
    def browser_start(body: IdsBody | None = None):
        body = body or IdsBody()
        rid, aid = _ids(body)
        return run_action(aid, rid, browser.connect_or_launch)

    @app.post("/browser/goto")
    def browser_goto(body: BrowserGotoBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.goto(body.url, body.force))

    @app.post("/browser/open_url")
    def browser_open_url(body: BrowserGotoBody):
        """开页：软恢复初始标签后 goto（停止后重跑不杀 CDP Chrome）。"""
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.open_url(body.url))

    @app.post("/browser/prepare_initial")
    def browser_prepare_initial(body: BrowserPrepareBody | None = None):
        """停止/重跑：关闭导出/黄页标签，恢复可重新登录的初始状态。"""
        body = body or BrowserPrepareBody()
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.prepare_initial_state(body.url))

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

    @app.post("/browser/wms_login")
    def browser_wms_login(body: BrowserLoginBody):
        rid, aid = _ids(body)
        return run_action(
            aid,
            rid,
            lambda: browser.wms_login(
                body.username,
                body.password_credential_id,
                body.plant or "苏州",
            ),
        )

    @app.post("/browser/flux_open_wms_entry")
    def browser_flux_open_wms_entry(body: IdsBody | None = None):
        body = body or IdsBody()
        rid, aid = _ids(body)
        return run_action(aid, rid, browser.flux_open_wms_entry)

    @app.post("/browser/flux_wms_login")
    def browser_flux_wms_login(body: BrowserLoginBody):
        rid, aid = _ids(body)
        return run_action(
            aid,
            rid,
            lambda: browser.flux_wms_login(body.username, body.password_credential_id),
        )

    @app.post("/browser/flux_open_pmc_query")
    def browser_flux_open_pmc_query(body: IdsBody | None = None):
        body = body or IdsBody()
        rid, aid = _ids(body)
        return run_action(aid, rid, browser.flux_open_pmc_query)

    @app.post("/browser/flux_query_plants")
    def browser_flux_query_plants(body: BrowserFluxPlantsBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.flux_query_plants(body.plants))

    @app.post("/browser/flux_wait_inventory")
    def browser_flux_wait_inventory(body: BrowserFluxWaitBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.flux_wait_inventory(body.timeout))

    @app.post("/browser/flux_export_selected")
    def browser_flux_export_selected(body: BrowserDownloadBody):
        rid, aid = _ids(body)
        return run_action(
            aid,
            rid,
            lambda: browser.flux_export_selected(
                body.directory,
                body.pattern or "*",
                body.timeout or 120.0,
                click_only=bool(body.clickOnly),
                poll_only=bool(body.pollOnly),
            ),
        )

    @app.post("/browser/ensure_select")
    def browser_ensure_select(body: BrowserSelectBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.ensure_select_option(body.label, body.option))

    @app.post("/browser/has_any_text")
    def browser_has_any_text(body: BrowserTextListBody):
        rid, aid = _ids(body)
        return run_action(
            aid,
            rid,
            lambda: browser.page_has_any_text(body.texts or [], exact=bool(body.exact)),
        )

    @app.post("/browser/js_click")
    def browser_js_click(body: BrowserJsClickBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.js_click(body.selector, body.frame or "main"))

    @app.post("/browser/click_search")
    def browser_click_search(body: BrowserNearLabelBody | None = None):
        body = body or BrowserNearLabelBody()
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.click_search_near_label(body.label or "每页显示"))

    @app.post("/browser/click_total_link")
    def browser_click_total_link(body: IdsBody | None = None):
        body = body or IdsBody()
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.click_total_link())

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

    @app.post("/browser/prepare_icord_home")
    def browser_prepare_icord_home(body: IdsBody | None = None):
        rid, aid = _ids(body or IdsBody())
        return run_action(aid, rid, lambda: browser.prepare_icord_home())

    @app.post("/browser/switch_tab")
    def browser_switch_tab(body: BrowserSwitchTabBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.switch_tab_by_url(body.url))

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

    @app.post("/browser/frame_goto")
    def browser_frame_goto(body: BrowserFrameGotoBody):
        rid, aid = _ids(body)
        return run_action(aid, rid, lambda: browser.frame_goto(body.frame or "main", body.url))

    @app.get("/browser/frames")
    def browser_frames():
        return browser.list_frames()

    @app.get("/browser/snapshot")
    def browser_snapshot():
        return browser.snapshot()

    @app.post("/browser/page_screenshot")
    def browser_page_screenshot(body: IdsBody | None = None):
        rid, aid = _ids(body or IdsBody())
        return run_action(aid, rid, lambda: browser.page_screenshot("png"))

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
