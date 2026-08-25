from __future__ import annotations

import sys
from typing import Any

IS_WINDOWS = sys.platform.startswith("win")


def find_element(
    name: str | None = None,
    automation_id: str | None = None,
    control_type: str | None = None,
    timeout: float = 5.0,
) -> dict[str, Any]:
    if not IS_WINDOWS:
        raise RuntimeError("UI Automation is Windows-only")
    import uiautomation as auto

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
    rect = control.BoundingRectangle
    bbox = [int(rect.left), int(rect.top), int(rect.right), int(rect.bottom)]
    return {
        "success": True,
        "name": control.Name,
        "automationId": control.AutomationId,
        "controlType": control.ControlTypeName,
        "bbox": bbox,
        "center": [int((bbox[0] + bbox[2]) / 2), int((bbox[1] + bbox[3]) / 2)],
    }


def dump_foreground() -> dict[str, Any]:
    if not IS_WINDOWS:
        return {"success": True, "skipped": True, "reason": "UI Automation is Windows-only", "elements": []}
    import uiautomation as auto

    root = auto.GetForegroundControl()
    children = []
    for control, _depth in auto.WalkControl(root, maxDepth=2):
        rect = control.BoundingRectangle
        children.append(
            {
                "name": control.Name,
                "automationId": control.AutomationId,
                "controlType": control.ControlTypeName,
                "bbox": [int(rect.left), int(rect.top), int(rect.right), int(rect.bottom)],
            }
        )
    return {"success": True, "title": root.Name, "elements": children[:80]}
