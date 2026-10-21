from __future__ import annotations

import time
from typing import Any

from models.actions import ActionStep
from vision.engine import VisionEngine

POLL_ROUNDS = 4
POLL_GAP_SECONDS = 1.2

_LEDGER_MARKERS = ("外发泰国", "单号", "物料操作", "清单操作", "开始导出")
_LOGIN_MASK_MARKERS = ("请输入密码", "请输入真实姓名与密码", "没有账号？注册")


def _blob(ocr_items: list[dict[str, Any]] | None) -> str:
    parts = []
    for el in ocr_items or []:
        text = str(el.get("text") or "").strip()
        if text:
            parts.append(text)
    return " ".join(parts)


def _local_verdict(step: ActionStep, error: str, blob: str) -> dict[str, Any]:
    desc = f"{step.description or ''} {step.name or ''} {step.text or ''} {step.action or ''}"
    err = error or ""
    # 扩展不用点，点不到也不失败。
    if "扩展" in desc and "导出" not in (step.text or "") and step.text != "导出":
        if "扩展" in err or step.action == "navigate_menu":
            return {"satisfied": True, "reason": "扩展不用点，跳过", "source": "rule"}
    if "text not clickable" in err and "扩展" in err:
        return {"satisfied": True, "reason": "扩展点不到，按不点击处理", "source": "rule"}
    ledger = any(m in blob for m in _LEDGER_MARKERS)
    masked = any(m in blob for m in _LOGIN_MASK_MARKERS)
    if step.action == "login_if_needed" and ("login form not found" in err or "未找到" in err):
        if ledger and not masked:
            return {"satisfied": True, "reason": "页面已是外发泰国台账，登录步骤视为完成", "source": "rule"}
    if step.action in ("click_text", "navigate_menu") and (step.text or "") == "导出":
        if "开始导出" in blob or "日期范围" in blob:
            return {"satisfied": True, "reason": "导出弹窗已出现，不必再点菜单", "source": "rule"}
        if "text not clickable" in err and "扩展" in err:
            return {"satisfied": True, "reason": "扩展不用点", "source": "rule"}
    return {"satisfied": False, "reason": err or "画面尚未符合这一步", "source": "rule"}


def judge_once(step: ActionStep, error: str, logs: list[str], ocr_items: list[dict[str, Any]] | None, image_b64: str | None) -> dict[str, Any]:
    local = _local_verdict(step, error, _blob(ocr_items))
    if local.get("satisfied"):
        return local
    try:
        ai = VisionEngine().judge_step(image_b64 or "", step.description or step.action, error, logs)
    except Exception as exc:
        return {**local, "reason": f"{local.get('reason') or error}（视觉分析失败：{exc}）"}
    if ai and ai.get("satisfied"):
        return ai
    if ai and ai.get("reason"):
        return {"satisfied": False, "reason": str(ai.get("reason")), "source": ai.get("source") or "vision"}
    return local


def poll_step_met(executor: Any, step: ActionStep, error: str, logs: list[str], live) -> dict[str, Any]:
    """失败后轮询截图和日志。画面已经符合这一步就通过，而不是立刻失败。"""
    last = {"satisfied": False, "reason": error, "source": "rule"}
    for i in range(1, POLL_ROUNDS + 1):
        image = ""
        ocr_items: list[dict[str, Any]] = []
        try:
            observed = executor.observe()
            ocr_items = list(observed.get("ocr") or [])
            shot = getattr(executor, "last_screenshot", None) or {}
            image = str(shot.get("image") or "")
        except Exception as exc:
            live(f"轮询 {i}/{POLL_ROUNDS} 截图失败：{exc}", replace_last=True)
        verdict = judge_once(step, error, logs, ocr_items, image)
        last = verdict
        live(
            f"轮询 {i}/{POLL_ROUNDS} [{verdict.get('source') or 'rule'}] {verdict.get('reason') or ''}",
            replace_last=(i > 1),
        )
        if verdict.get("satisfied"):
            return verdict
        if i < POLL_ROUNDS:
            time.sleep(POLL_GAP_SECONDS)
    return last
