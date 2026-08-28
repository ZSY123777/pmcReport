from __future__ import annotations

import time
import uuid
from pathlib import Path
from typing import Any

from client.windows_client import WindowsClient
from config.settings import settings
from models.actions import ActionStep, Target
from ocr.engine import OcrEngine
from vision.locator import Locator


class ActionExecutor:
    def __init__(self, client: WindowsClient, ocr: OcrEngine, locator: Locator) -> None:
        self.client = client
        self.ocr = ocr
        self.locator = locator
        self.last_screenshot: dict[str, Any] | None = None
        self.last_ocr: list[dict[str, Any]] = []
        self.task_id: str | None = None

    def observe(self) -> dict[str, Any]:
        shot = self.client.screenshot(wait_stable=True)
        self.last_screenshot = shot
        ocr_items = self.ocr.run_base64(shot["image"])
        browser_items = self._browser_text_elements()
        # DOM 文本优先拼在前面，verify/OCR 定位可回退浏览器快照
        self.last_ocr = list(browser_items) + list(ocr_items or [])
        return {"screenshot": {"width": shot["width"], "height": shot["height"]}, "ocr": self.last_ocr}

    def capture_failure_screenshot(self) -> dict[str, Any] | None:
        try:
            shot = self.client.screenshot(wait_stable=False)
        except Exception:
            return None
        image = shot.get("image")
        if not image:
            return None
        self.last_screenshot = shot
        return {
            "image": image,
            "format": shot.get("format") or "png",
            "timestamp": shot.get("timestamp"),
            "width": shot.get("width"),
            "height": shot.get("height"),
        }

    def _browser_text_elements(self) -> list[dict[str, Any]]:
        try:
            snap = self.client.browser_snapshot()
        except Exception:
            return []
        items: list[dict[str, Any]] = []
        for el in snap.get("elements") or []:
            text = (el.get("text") or "").strip()
            bbox = el.get("bbox")
            if not text or not bbox or len(bbox) < 4:
                continue
            items.append(
                {
                    "text": text,
                    "bbox": bbox,
                    "confidence": 1.0,
                    "source": "dom",
                }
            )
        return items

    def execute(self, step: ActionStep) -> dict[str, Any]:
        action = step.action.strip().lower()
        action_id = step.actionId or f"ACT-{uuid.uuid4().hex[:12]}"
        if action == "screenshot":
            return self.observe()
        if action == "wait":
            time.sleep(float(step.seconds or settings.wait_after_action))
            return {"success": True, "waited": step.seconds or settings.wait_after_action}
        if action == "ensure_app":
            return self._ensure_app(step.name or "chrome", action_id)
        if action == "open_url":
            return self.client.open_url(step.url or "", action_id=action_id)
        if action == "activate_window":
            t = step.target
            return self.client.activate_window(
                title=step.title or (t.value if t else None),
                process=step.process or (t.process if t else None),
                action_id=action_id,
            )
        if action == "close_window":
            t = step.target
            return self.client.close_window(title=step.title or (t.value if t else None), process=step.process, action_id=action_id)
        if action == "find_text":
            self.observe()
            found = self.locator.locate(step.target or Target(type="text", value=step.text), self.last_ocr, self.last_screenshot["image"] if self.last_screenshot else None)
            return {"success": True, "found": found}
        if action == "find_element":
            self.observe()
            target = step.target or Target(type="vision", value=step.text)
            found = self.locator.locate(target, self.last_ocr, self.last_screenshot["image"] if self.last_screenshot else None)
            return {"success": True, "found": found}
        if action in {"click", "double_click", "right_click", "move"}:
            return self._pointer(action, step, action_id)
        if action == "scroll":
            return self.client.scroll(step.amount or -3, action_id=action_id)
        if action == "type":
            if step.target and step.target.type == "selector" and step.target.value:
                selectors = [s.strip() for s in step.target.value.split(",") if s.strip()]
                last_exc: Exception | None = None
                for selector in selectors:
                    try:
                        return self.client.browser_fill(selector, step.text or "", action_id=action_id)
                    except Exception as exc:
                        last_exc = exc
                if last_exc:
                    raise last_exc
            return self.client.type_text(step.text or "", action_id=action_id)
        if action == "press":
            if step.target and step.target.type == "selector":
                return self.client.browser_press(step.key or "Enter", action_id=action_id)
            return self.client.press(step.key or "ENTER", action_id=action_id)
        if action == "hotkey":
            return self.client.hotkey(step.keys or [], action_id=action_id)
        if action == "file_exists":
            return self.client.file_exists(step.path or "", action_id=action_id)
        if action == "wait_file":
            return self.client.wait_file(step.path, step.directory, step.pattern or "*", settings.file_wait_timeout, action_id=action_id)
        if action == "type_credential":
            return self.client.type_credential(step.credential_id or "", action_id=action_id)
        if action == "login_if_needed":
            return self.client.browser_login_if_needed(step.text or "", step.credential_id or "IPORTAL_PASSWORD", action_id=action_id)
        if action == "click_text":
            needle = step.text or (step.target.value if step.target else "") or ""
            try:
                return self.client.browser_click_text(needle, action_id=action_id)
            except Exception as browser_exc:
                # DOM 精确/变体失败时：观察 + 模糊 OCR/DOM 文本定位，再坐标点击
                self.observe()
                located = self.locator.locate(
                    Target(type="text", value=needle),
                    self.last_ocr,
                    self.last_screenshot["image"] if self.last_screenshot else None,
                )
                center = located.get("center")
                if not center:
                    raise browser_exc
                clicked = self.client.click(int(center[0]), int(center[1]), action_id=action_id)
                return {
                    **clicked,
                    "fallback": "ocr_fuzzy",
                    "matchedText": located.get("text"),
                    "matchSimilarity": located.get("matchSimilarity"),
                    "browserError": str(browser_exc),
                }
        if action == "navigate_menu":
            parent = step.name or ""
            child = step.text or ""
            fallback_url = (step.url or "").strip()
            try:
                result = self.client.browser_navigate_menu(parent, child, action_id=action_id)
                return {**result, "path": "menu"}
            except Exception as menu_exc:
                if not fallback_url:
                    raise
                # B 方案：iCoRD 找不到菜单项时，直接打开业务 URL
                opened = self.client.open_url(fallback_url, action_id=f"{action_id}-fallback-url")
                return {
                    **opened,
                    "success": True,
                    "path": "direct_url",
                    "fallback": "direct_url",
                    "fallbackUrl": fallback_url,
                    "menuError": str(menu_exc),
                    "logs": list(opened.get("logs") or [])
                    + [
                        f"A 方案菜单「{parent}→{child}」失败：{menu_exc}",
                        f"已启用 B 方案：直接打开 {fallback_url}",
                    ],
                }
        if action == "prepare_icord_home":
            return self.client.browser_prepare_icord_home(action_id=action_id)
        if action == "switch_tab":
            return self.client.browser_switch_tab(step.url or step.text or "", action_id=action_id)
        if action == "download_and_open":
            return self._download_and_stage(step, action_id, open_file=True)
        if action == "download_and_stage":
            return self._download_and_stage(step, action_id, open_file=False)
        if action == "open_file":
            return self.client.open_file(step.path or "", action_id=action_id)
        if action == "verify_screen":
            return self.observe()
        raise ValueError(f"unsupported action: {step.action}")

    def _download_and_stage(self, step: ActionStep, action_id: str, *, open_file: bool) -> dict[str, Any]:
        download_dir = step.directory or settings.browser_download_dir
        downloaded = self.client.browser_download_click(
            step.text or "Excel导出",
            download_dir,
            step.pattern or "*.xlsx",
            settings.file_wait_timeout,
            action_id=f"{action_id}-download",
        )
        path = downloaded.get("path")
        if not path:
            raise RuntimeError("download did not return file path")
        filename = downloaded.get("filename") or Path(path).name
        prefix = self.task_id or "TASK"
        staged_name = f"{prefix}_{filename}"
        staged = self.client.copy_file(
            path,
            settings.staging_dir,
            staged_name,
            action_id=f"{action_id}-copy",
        )
        staged_path = staged.get("path")
        if not staged_path:
            raise RuntimeError("staging copy did not return file path")
        info = self.client.file_info(staged_path, action_id=f"{action_id}-info")
        merged_logs = list(downloaded.get("logs") or []) + list(staged.get("logs") or [])
        merged_logs.append(f"暂存文件校验通过：{info.get('size', 0)} 字节")
        result = {
            "success": True,
            "path": staged_path,
            "downloadPath": path,
            "filename": staged.get("filename") or staged_name,
            "size": info.get("size"),
            "filePath": staged_path,
            "stagedPath": staged_path,
            "logs": merged_logs,
        }
        if open_file:
            opened = self.client.open_file(staged_path, action_id=f"{action_id}-open")
            result["opened"] = opened.get("opened")
            result["logs"] = merged_logs + list(opened.get("logs") or [])
        return result

    def _ensure_app(self, name: str, action_id: str) -> dict[str, Any]:
        # 不要激活用户自己的 Chrome（例如 localhost:8091 工作台），避免抢焦点/改窗口大小
        if (name or "").lower() in {"chrome", "msedge", "chromium"}:
            status = self.client.app_running(name)
            if status.get("running"):
                return {"success": True, "alreadyOpen": True, "skippedActivate": True, **status}
            started = self.client.start_app(name, action_id=action_id)
            time.sleep(1.0)
            return started
        status = self.client.app_running(name)
        if status.get("running"):
            windows = status.get("windows") or []
            title = windows[0]["title"] if windows else None
            process = windows[0]["process"] if windows else f"{name}.exe"
            activated = self.client.activate_window(title=title, process=process, action_id=action_id)
            return {"success": True, "alreadyOpen": True, **activated}
        started = self.client.start_app(name, action_id=action_id)
        time.sleep(1.0)
        return started

    def _pointer(self, action: str, step: ActionStep, action_id: str) -> dict[str, Any]:
        x, y = step.x, step.y
        if step.target:
            if (step.target.value or "").startswith(("#", ".", "[", "input", "textarea", "button")) or "," in (step.target.value or ""):
                step.target.type = "selector"
            if not self.last_screenshot:
                self.observe()
            try:
                located = self.locator.locate(
                    step.target,
                    self.last_ocr,
                    self.last_screenshot["image"] if self.last_screenshot else None,
                )
            except LookupError:
                self.observe()
                fallback_text = (step.target.value if step.target else None) or step.text or "登录"
                fallback = Target(type="text", value=fallback_text)
                located = self.locator.locate(
                    fallback,
                    self.last_ocr,
                    self.last_screenshot["image"] if self.last_screenshot else None,
                )
            center = located.get("center")
            if center:
                x, y = int(center[0]), int(center[1])
            if located.get("selector") or step.target.type == "selector":
                if action == "click":
                    selector = step.target.value or located.get("selector")
                    if selector:
                        for sel in [s.strip() for s in selector.split(",") if s.strip()]:
                            try:
                                return self.client.browser_click(sel, action_id=action_id)
                            except Exception:
                                continue
        if x is None or y is None:
            raise LookupError("click target has no coordinates")
        if action == "move":
            return self.client.move(x, y, action_id=action_id)
        if action == "double_click":
            return self.client.double_click(x, y, action_id=action_id)
        if action == "right_click":
            return self.client.click(x, y, button="right", action_id=action_id)
        return self.client.click(x, y, action_id=action_id)
