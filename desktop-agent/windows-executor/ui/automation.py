from __future__ import annotations

from typing import Any
import time

import uiautomation as auto

try:
    import pythoncom
except Exception:  # pragma: no cover
    pythoncom = None  # type: ignore

_uia_init = None


def _ensure_com() -> None:
    """FastAPI 工作线程里使用 UIA 前必须初始化 COM / UIA。"""
    global _uia_init
    if pythoncom is not None:
        try:
            pythoncom.CoInitialize()
        except Exception:
            pass
    if _uia_init is None:
        try:
            _uia_init = auto.UIAutomationInitializerInThread()
            _uia_init.__enter__()
        except Exception:
            _uia_init = False  # 标记已尝试，避免反复失败


def _bbox(control: auto.Control) -> list[int]:
    rect = control.BoundingRectangle
    return [int(rect.left), int(rect.top), int(rect.right), int(rect.bottom)]


def find_element(
    name: str | None = None,
    automation_id: str | None = None,
    control_type: str | None = None,
    timeout: float = 5.0,
) -> dict[str, Any]:
    _ensure_com()
    if not any([name, automation_id, control_type]):
        raise ValueError("name, automationId or controlType is required")
    kwargs: dict[str, Any] = {"searchDepth": 12}
    if name:
        kwargs["Name"] = name
    if automation_id:
        kwargs["AutomationId"] = automation_id
    if control_type:
        kwargs["ControlTypeName"] = control_type if control_type.endswith("Control") else f"{control_type}Control"
    control = auto.Control(searchFromControl=auto.GetRootControl(), **kwargs)
    if not control.Exists(timeout, 0.2):
        raise LookupError("ui element not found")
    box = _bbox(control)
    return {
        "success": True,
        "name": control.Name,
        "automationId": control.AutomationId,
        "controlType": control.ControlTypeName,
        "bbox": box,
        "center": [(box[0] + box[2]) // 2, (box[1] + box[3]) // 2],
    }


def find_element_contains(
    name_contains: str,
    control_type: str | None = None,
    timeout: float = 6.0,
    max_depth: int = 12,
) -> dict[str, Any]:
    """
    按 Name 子串查找。优先在 SAP 相关窗口下搜，避免全桌面 depth=20 扫到卡死。
    """
    _ensure_com()
    needle = (name_contains or "").strip().lower()
    if not needle:
        raise ValueError("name_contains is required")
    want_type = None
    if control_type:
        want_type = control_type if control_type.endswith("Control") else f"{control_type}Control"

    deadline = time.time() + max(0.3, float(timeout))
    last_nodes = 0
    max_nodes = 2500

    def sap_roots() -> list[auto.Control]:
        roots: list[auto.Control] = []
        try:
            desktop = auto.GetRootControl()
            for child in desktop.GetChildren():
                try:
                    nm = (child.Name or "").strip()
                    if not nm:
                        continue
                    low = nm.lower()
                    if "sap" in low or nm == "SAP":
                        roots.append(child)
                except Exception:
                    continue
        except Exception:
            pass
        return roots

    def walk(ctrl: auto.Control, depth: int, hits: list[dict[str, Any]]) -> None:
        nonlocal last_nodes
        if depth > max_depth or last_nodes >= max_nodes or time.time() >= deadline:
            return
        try:
            last_nodes += 1
            nm = (ctrl.Name or "").strip()
            ctype = ctrl.ControlTypeName or ""
            if nm and needle in nm.lower():
                if not want_type or ctype == want_type or (control_type or "").lower() in ctype.lower():
                    box = _bbox(ctrl)
                    if box[2] > box[0] and box[3] > box[1]:
                        hits.append(
                            {
                                "name": nm,
                                "automationId": ctrl.AutomationId,
                                "controlType": ctype,
                                "bbox": box,
                                "center": [(box[0] + box[2]) // 2, (box[1] + box[3]) // 2],
                            }
                        )
            for child in ctrl.GetChildren():
                if time.time() >= deadline or last_nodes >= max_nodes:
                    return
                walk(child, depth + 1, hits)
        except Exception:
            return

    while time.time() < deadline:
        hits: list[dict[str, Any]] = []
        last_nodes = 0
        roots = sap_roots()
        if not roots:
            roots = [auto.GetRootControl()]
            # 全桌面时进一步限深，防止卡死
            depth_cap = min(max_depth, 8)
        else:
            depth_cap = max_depth
        for root in roots:
            walk(root, 0, hits)
            if hits:
                break
        if hits:
            hits.sort(key=lambda h: len(str(h.get("name") or "")))
            best = hits[0]
            return {"success": True, **best, "candidates": len(hits), "scanned": last_nodes}
        time.sleep(0.12)

    raise LookupError(f"ui element containing '{name_contains}' not found (scanned≈{last_nodes})")


def dump_foreground(max_depth: int = 4) -> dict[str, Any]:
    _ensure_com()
    fg = auto.GetForegroundControl()
    nodes: list[dict[str, Any]] = []

    def walk(ctrl: auto.Control, depth: int) -> None:
        if depth > max_depth:
            return
        try:
            box = _bbox(ctrl)
            if ctrl.Name or ctrl.AutomationId:
                nodes.append(
                    {
                        "name": ctrl.Name,
                        "automationId": ctrl.AutomationId,
                        "controlType": ctrl.ControlTypeName,
                        "bbox": box,
                    }
                )
            for child in ctrl.GetChildren():
                walk(child, depth + 1)
        except Exception:
            return

    walk(fg, 0)
    return {"success": True, "title": fg.Name, "elements": nodes[:200]}
