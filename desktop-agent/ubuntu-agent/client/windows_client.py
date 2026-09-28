from __future__ import annotations

import uuid
from typing import Any

import requests

from config.settings import settings


class WindowsClient:
    def __init__(self, base_url: str | None = None, timeout: float | None = None) -> None:
        self.base_url = (base_url or settings.windows_executor_url).rstrip("/")
        self.timeout = timeout or settings.request_timeout
        self.session = requests.Session()

    def _ids(self, payload: dict[str, Any] | None, action_id: str | None) -> dict[str, Any]:
        data = dict(payload or {})
        data.setdefault("requestId", f"REQ-{uuid.uuid4().hex[:10]}")
        if action_id:
            data["actionId"] = action_id
        elif "actionId" not in data:
            data["actionId"] = f"ACT-{uuid.uuid4().hex[:12]}"
        return data

    def get(self, path: str) -> dict[str, Any]:
        resp = self.session.get(f"{self.base_url}{path}", timeout=self.timeout)
        resp.raise_for_status()
        return resp.json()

    def post(self, path: str, payload: dict[str, Any] | None = None, action_id: str | None = None, timeout: float | None = None) -> dict[str, Any]:
        data = self._ids(payload, action_id)
        wait = timeout if timeout is not None else self.timeout
        resp = self.session.post(f"{self.base_url}{path}", json=data, timeout=wait)
        if not resp.ok:
            detail = resp.text
            try:
                body = resp.json()
                detail = str(body.get("error") or body)
            except Exception:
                pass
            raise RuntimeError(f"HTTP {resp.status_code} {path}: {detail}")
        return resp.json()

    def health(self) -> dict[str, Any]:
        return self.get("/health")

    def screenshot(self, wait_stable: bool = True, image_format: str = "png") -> dict[str, Any]:
        return self.post("/screenshot", {"waitStable": wait_stable, "format": image_format})

    def click(self, x: int, y: int, button: str = "left", action_id: str | None = None) -> dict[str, Any]:
        return self.post("/mouse/click", {"x": x, "y": y, "button": button}, action_id=action_id)

    def double_click(self, x: int, y: int, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/mouse/double_click", {"x": x, "y": y}, action_id=action_id)

    def move(self, x: int, y: int, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/mouse/move", {"x": x, "y": y}, action_id=action_id)

    def scroll(self, amount: int, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/mouse/scroll", {"amount": amount}, action_id=action_id)

    def type_text(self, text: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/keyboard/type", {"text": text}, action_id=action_id)

    def paste_text(self, text: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/keyboard/paste", {"text": text}, action_id=action_id)

    def ensure_english_input(self, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/keyboard/ensure_english", {}, action_id=action_id)

    def press(self, key: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/keyboard/press", {"key": key}, action_id=action_id)

    def hotkey(self, keys: list[str], action_id: str | None = None) -> dict[str, Any]:
        return self.post("/keyboard/hotkey", {"keys": keys}, action_id=action_id)

    def window_list(self) -> dict[str, Any]:
        return self.get("/window/list")

    def activate_window(self, title: str | None = None, process: str | None = None, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/window/activate", {"title": title, "process": process}, action_id=action_id)

    def close_window(self, title: str | None = None, process: str | None = None, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/window/close", {"title": title, "process": process}, action_id=action_id)

    def start_app(self, name: str, args: list[str] | None = None, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/app/start", {"name": name, "args": args or []}, action_id=action_id)

    def app_running(self, name: str) -> dict[str, Any]:
        return self.post("/app/running", {"name": name})

    def open_url(self, url: str, action_id: str | None = None) -> dict[str, Any]:
        # 软恢复初始状态后开页，避免 force 杀掉 CDP Chrome
        # prepare + goto(20s×2) 仍可能接近 60s，给足余量避免假超时
        wait = max(float(self.timeout), 120.0)
        return self.post(
            "/browser/open_url",
            {"url": url, "force": False},
            action_id=action_id,
            timeout=wait,
        )

    def browser_prepare_initial(self, url: str | None = None, action_id: str | None = None) -> dict[str, Any]:
        return self.post(
            "/browser/prepare_initial",
            {"url": url},
            action_id=action_id,
            timeout=max(float(self.timeout), 60.0),
        )

    def browser_fill(self, selector: str, text: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/fill", {"selector": selector, "text": text}, action_id=action_id)

    def browser_click(self, selector: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/click", {"selector": selector}, action_id=action_id)

    def browser_press(self, key: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/press", {"key": key}, action_id=action_id)

    def browser_locator(self, selector: str) -> dict[str, Any]:
        return self.post("/browser/locator", {"selector": selector})

    def browser_snapshot(self) -> dict[str, Any]:
        return self.get("/browser/snapshot")

    def browser_page_screenshot(self, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/page_screenshot", {}, action_id=action_id, timeout=max(float(self.timeout), 30.0))

    def browser_page_state(self) -> dict[str, Any]:
        return self.get("/browser/state")

    def browser_login_if_needed(self, username: str, password_credential_id: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post(
            "/browser/login_if_needed",
            {"username": username, "password_credential_id": password_credential_id},
            action_id=action_id,
        )

    def browser_wms_login(
        self,
        username: str,
        password_credential_id: str,
        plant: str = "苏州",
        action_id: str | None = None,
    ) -> dict[str, Any]:
        return self.post(
            "/browser/wms_login",
            {
                "username": username,
                "password_credential_id": password_credential_id,
                "plant": plant,
            },
            action_id=action_id,
        )

    def browser_flux_open_wms_entry(self, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/flux_open_wms_entry", {}, action_id=action_id, timeout=max(float(self.timeout), 60.0))

    def browser_flux_wms_login(
        self,
        username: str,
        password_credential_id: str,
        action_id: str | None = None,
    ) -> dict[str, Any]:
        return self.post(
            "/browser/flux_wms_login",
            {"username": username, "password_credential_id": password_credential_id},
            action_id=action_id,
            timeout=max(float(self.timeout), 60.0),
        )

    def browser_flux_open_pmc_query(self, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/flux_open_pmc_query", {}, action_id=action_id, timeout=max(float(self.timeout), 60.0))

    def browser_flux_query_plants(self, plants: str = "1000,2000,5000,5001", action_id: str | None = None) -> dict[str, Any]:
        return self.post(
            "/browser/flux_query_plants",
            {"plants": plants},
            action_id=action_id,
            timeout=max(float(self.timeout), 60.0),
        )

    def browser_flux_wait_inventory(self, timeout: float = 2.0, action_id: str | None = None) -> dict[str, Any]:
        return self.post(
            "/browser/flux_wait_inventory",
            {"timeout": min(2.0, float(timeout or 2.0))},
            action_id=action_id,
            timeout=max(float(self.timeout), 30.0),
        )

    def browser_flux_export_selected(
        self,
        directory: str | None = None,
        pattern: str = "*",
        timeout: float = 120.0,
        action_id: str | None = None,
        *,
        click_only: bool = False,
        poll_only: bool = False,
    ) -> dict[str, Any]:
        return self.post(
            "/browser/flux_export_selected",
            {
                "directory": directory,
                "pattern": pattern,
                "timeout": timeout,
                "clickOnly": click_only,
                "pollOnly": poll_only,
            },
            action_id=action_id,
            timeout=max(float(self.timeout), min(float(timeout) + 30.0, 90.0)),
        )

    def browser_ensure_select(self, label: str, option: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post(
            "/browser/ensure_select",
            {"label": label, "option": option},
            action_id=action_id,
        )

    def browser_has_any_text(
        self,
        texts: list[str],
        action_id: str | None = None,
        *,
        exact: bool = True,
    ) -> dict[str, Any]:
        return self.post(
            "/browser/has_any_text",
            {"texts": texts, "exact": bool(exact)},
            action_id=action_id,
        )

    def browser_click_search(self, label: str = "每页显示", action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/click_search", {"label": label}, action_id=action_id)

    def browser_click_total_link(self, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/click_total_link", {}, action_id=action_id)

    def browser_fetch_icord_cookies(
        self,
        username: str = "jinrong.lai",
        password_credential_id: str = "IPORTAL_PASSWORD",
        portal_url: str = "https://portal.innolight.com:50001/go/iCoRD",
        action_id: str | None = None,
    ) -> dict[str, Any]:
        wait = max(float(self.timeout), 180.0)
        return self.post(
            "/browser/fetch_icord_cookies",
            {
                "username": username,
                "password_credential_id": password_credential_id,
                "portal_url": portal_url,
            },
            action_id=action_id,
            timeout=wait,
        )

    def browser_click_text(self, text: str, exact: bool = False, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/click_text", {"text": text, "exact": exact}, action_id=action_id)

    def browser_navigate_menu(self, parent: str, child: str, action_id: str | None = None) -> dict[str, Any]:
        # 多档缩放（50/75/100%）重试找菜单，可能超过 60s
        wait = max(float(self.timeout), 120.0)
        return self.post(
            "/browser/navigate_menu",
            {"parent": parent, "child": child},
            action_id=action_id,
            timeout=wait,
        )

    def browser_prepare_icord_home(self, action_id: str | None = None) -> dict[str, Any]:
        wait = max(float(self.timeout), 60.0)
        return self.post("/browser/prepare_icord_home", {}, action_id=action_id, timeout=wait)

    def browser_switch_tab(self, url_fragment: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/switch_tab", {"url": url_fragment}, action_id=action_id)

    def browser_frame_goto(self, frame: str, url: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/browser/frame_goto", {"frame": frame, "url": url}, action_id=action_id)

    def browser_download_click(
        self,
        text: str,
        directory: str | None = None,
        pattern: str = "*.xlsx",
        timeout: float = 90,
        action_id: str | None = None,
    ) -> dict[str, Any]:
        # 目录轮询 + ASP.NET 大文件，HTTP 读超时要比文件等待更长
        wait = max(float(self.timeout), float(timeout) + 60.0, 180.0)
        return self.post(
            "/browser/download_click",
            {"text": text, "directory": directory, "pattern": pattern, "timeout": timeout},
            action_id=action_id,
            timeout=wait,
        )

    def open_file(self, path: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/file/open", {"path": path}, action_id=action_id)

    def copy_file(self, source: str, dest_dir: str, dest_name: str | None = None, action_id: str | None = None) -> dict[str, Any]:
        return self.post(
            "/file/copy",
            {"source": source, "dest_dir": dest_dir, "dest_name": dest_name},
            action_id=action_id,
        )

    def file_info(self, path: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/file/info", {"path": path}, action_id=action_id)

    def ui_find(
        self,
        name: str | None = None,
        automation_id: str | None = None,
        control_type: str | None = None,
        name_contains: str | None = None,
        timeout: float = 5.0,
    ) -> dict[str, Any]:
        return self.post(
            "/ui/find",
            {
                "name": name,
                "nameContains": name_contains,
                "automationId": automation_id,
                "controlType": control_type,
                "timeout": timeout,
            },
        )
    def file_exists(self, path: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/file/exists", {"path": path}, action_id=action_id)

    def wait_file(self, path: str | None = None, directory: str | None = None, pattern: str = "*", timeout: float = 60, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/file/wait", {"path": path, "directory": directory, "pattern": pattern, "timeout": timeout}, action_id=action_id)

    def type_credential(self, credential_id: str, action_id: str | None = None) -> dict[str, Any]:
        return self.post("/credential/type", {"credential_id": credential_id}, action_id=action_id)
