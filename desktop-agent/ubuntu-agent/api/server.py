from __future__ import annotations

import sys
from pathlib import Path

from fastapi import FastAPI, HTTPException, Query
from pydantic import BaseModel

_AGENT_PKG = Path(__file__).resolve().parents[1]
_DESKTOP_ROOT = _AGENT_PKG.parent
if str(_DESKTOP_ROOT) not in sys.path:
    sys.path.insert(0, str(_DESKTOP_ROOT))
from shared.deploy_version import deploy_version_payload

from models.commands import (
    CommandDispatchIn,
    CommandDispatchOut,
    build_instruction,
)
from services.icord_cookie_cache import icord_cookie_cache
from task.manager import TaskManager


class TaskIn(BaseModel):
    taskId: str | None = None
    instruction: str


def create_app(manager: TaskManager | None = None) -> FastAPI:
    app = FastAPI(title="Ubuntu Agent", version="1.0.0")
    mgr = manager or TaskManager()

    @app.get("/health")
    def health():
        try:
            win = mgr.loop.client.health()
        except Exception as exc:
            win = {"ok": False, "error": str(exc)}
        payload = {"ok": True, "role": "ubuntu-agent", "windows": win}
        payload.update(deploy_version_payload())
        return payload

    @app.get("/icord/cookies")
    def get_icord_cookies(refresh: bool = Query(False)):
        """先读库/内存；缺失或 refresh=true 时由本机 Ubuntu/Windows Playwright 登录。"""
        try:
            return icord_cookie_cache.get(refresh=refresh)
        except Exception as exc:
            raise HTTPException(status_code=502, detail=str(exc)) from exc

    @app.post("/icord/cookies/refresh")
    def refresh_icord_cookies():
        try:
            return icord_cookie_cache.refresh()
        except Exception as exc:
            raise HTTPException(status_code=502, detail=str(exc)) from exc

    @app.post("/commands", response_model=CommandDispatchOut)
    def dispatch_command(body: CommandDispatchIn):
        """飞书妙搭指令下发：按 businessType 区分业务并落库。"""
        try:
            instruction = build_instruction(body.businessType, body.instruction, body.params)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        task = mgr.create(
            instruction,
            body.commandId,
            business_type=body.businessType,
            source=body.source,
            external_ref=body.externalRef,
            params=body.params,
        )
        mgr.run_async(task.taskId)
        return CommandDispatchOut(
            commandId=task.taskId,
            businessType=body.businessType,
            status=task.status,
        )

    @app.get("/commands/{command_id}")
    def get_command_status(command_id: str):
        """查询指令执行反馈：当前状态、步骤进度与最近事件。"""
        status = mgr.store.get_status(command_id)
        if not status:
            raise HTTPException(status_code=404, detail="command not found")
        return status.model_dump()

    @app.post("/commands/{command_id}/cancel")
    def cancel_command(command_id: str):
        """取消业务指令。"""
        try:
            task = mgr.cancel(command_id)
        except KeyError as exc:
            raise HTTPException(status_code=404, detail="command not found") from exc
        return {
            "commandId": task.taskId,
            "status": task.status.value,
        }

    @app.post("/tasks")
    def create_task(body: TaskIn):
        task = mgr.create(body.instruction, body.taskId)
        mgr.run_async(task.taskId)
        return {"taskId": task.taskId, "status": task.status.value}

    @app.get("/tasks/{task_id}")
    def get_task(task_id: str):
        task = mgr.get(task_id)
        if not task:
            raise HTTPException(status_code=404, detail="task not found")
        return task.model_dump()

    @app.post("/tasks/{task_id}/resume")
    def resume_task(task_id: str):
        try:
            return mgr.resume(task_id).model_dump()
        except KeyError as exc:
            raise HTTPException(status_code=404, detail="task not found") from exc

    @app.post("/tasks/{task_id}/cancel")
    def cancel_task(task_id: str):
        try:
            return mgr.cancel(task_id).model_dump()
        except KeyError as exc:
            raise HTTPException(status_code=404, detail="task not found") from exc

    return app
