from __future__ import annotations

from typing import Any

import uiautomation as auto


def _bbox(control: auto.Control) -> list[int]:
    rect = control.BoundingRectangle
    return [int(rect.left), int(rect.top), int(rect.right), int(rect.bottom)]


def find_element(
    name: str | None = None,
    automation_id: str | None = None,
    control_type: str | None = None,
    timeout: float = 5.0,
) -> dict[str, Any]:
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


def dump_foreground(max_depth: int = 4) -> dict[str, Any]:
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
