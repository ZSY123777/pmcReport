from __future__ import annotations

from typing import Any

from client.windows_client import WindowsClient
from models.actions import Target
from ocr.engine import center_of, find_text
from vision.engine import VisionEngine


class Locator:
    """Priority: DOM -> UIA -> OCR -> image -> vision -> coord."""

    def __init__(self, client: WindowsClient, vision: VisionEngine | None = None) -> None:
        self.client = client
        self.vision = vision or VisionEngine()

    def locate(self, target: Target, ocr_elements: list[dict[str, Any]] | None = None, image_b64: str | None = None) -> dict[str, Any]:
        order = [target.type] if target.type != "auto" else ["selector", "uia", "text", "image", "vision", "coord"]
        last_error: Exception | None = None
        for kind in order:
            try:
                found = self._try(kind, target, ocr_elements, image_b64)
                if found:
                    found["source"] = kind
                    return found
            except Exception as exc:
                last_error = exc
                continue
        raise LookupError(f"target not found: {target.model_dump()} ({last_error})")

    def _try(self, kind: str, target: Target, ocr_elements: list[dict[str, Any]] | None, image_b64: str | None) -> dict[str, Any] | None:
        if kind in {"selector", "dom"} and target.value:
            selectors = [s.strip() for s in target.value.split(",") if s.strip()]
            last_exc: Exception | None = None
            for selector in selectors:
                try:
                    return self.client.browser_locator(selector)
                except Exception as exc:
                    last_exc = exc
                    try:
                        snap = self.client.browser_snapshot()
                        needle = selector.lstrip("#.[")
                        for el in snap.get("elements") or []:
                            if el.get("id") == needle or needle in (el.get("placeholder") or "") or needle in (el.get("name") or ""):
                                bbox = el.get("bbox") or [0, 0, 0, 0]
                                return {
                                    "success": True,
                                    "selector": selector,
                                    "bbox": bbox,
                                    "center": [int((bbox[0] + bbox[2]) / 2), int((bbox[1] + bbox[3]) / 2)],
                                }
                    except Exception:
                        pass
            if last_exc:
                raise last_exc
            return None
        if kind == "uia":
            found = self.client.ui_find(name=target.name or target.value, automation_id=target.automationId, control_type=target.controlType)
            return found
        if kind in {"text", "ocr"} and target.value:
            hit = find_text(ocr_elements or [], target.value)
            if not hit:
                return None
            x, y = center_of(hit["bbox"])
            return {"success": True, **hit, "center": [x, y]}
        if kind == "vision" and image_b64:
            hit = self.vision.find_element(image_b64, target.value or target.name or "", ocr_elements)
            if not hit:
                return None
            bbox = hit["bbox"]
            x, y = center_of(bbox)
            return {"success": True, **hit, "center": [x, y]}
        if kind == "coord" and target.x is not None and target.y is not None:
            return {"success": True, "center": [target.x, target.y], "bbox": [target.x, target.y, target.x, target.y]}
        if kind == "window":
            return self.client.activate_window(title=target.value or target.name, process=target.process)
        if kind == "image":
            return None
        return None
