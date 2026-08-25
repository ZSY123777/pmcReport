from __future__ import annotations

import json
from datetime import datetime
from pathlib import Path
from typing import TYPE_CHECKING, Any

from config.settings import settings
from models.actions import TaskRecord

if TYPE_CHECKING:
    from task.manager import TaskManager


def next_step_message_from(index: int, total: int, description: str) -> str:
    return f"下一步 [{index}/{total}]：{description}"


class TaskLogger:
    def __init__(self, data_dir: str | None = None) -> None:
        self.data_dir = Path(data_dir or settings.data_dir)

    def _dir(self, task_id: str) -> Path:
        path = self.data_dir / "tasks" / task_id
        path.mkdir(parents=True, exist_ok=True)
        return path

    def _append(
        self,
        task: TaskRecord,
        payload: dict[str, Any],
        *,
        console: str | None = None,
        manager: TaskManager | None = None,
    ) -> None:
        task.events.append(payload)
        line = json.dumps(payload, ensure_ascii=False)
        log_file = self._dir(task.taskId) / "events.jsonl"
        with log_file.open("a", encoding="utf-8") as fh:
            fh.write(line + "\n")
        if manager:
            manager.store.append_event(task.taskId, payload)
        if console:
            print(console, flush=True)

    def _step_log_file(self, task_id: str) -> Path:
        return self._dir(task_id) / "step.log"

    def info(
        self,
        task: TaskRecord,
        message: str,
        *,
        manager: TaskManager | None = None,
        **extra: Any,
    ) -> None:
        ts = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        payload = {
            "taskId": task.taskId,
            "timestamp": ts,
            "type": "log",
            "message": message,
            "retryCount": task.retryCount,
            "status": task.status.value if hasattr(task.status, "value") else str(task.status),
            **{k: v for k, v in extra.items() if v is not None},
        }
        self._append(task, payload, console=f"{ts}  {message}", manager=manager)
        with self._step_log_file(task.taskId).open("a", encoding="utf-8") as fh:
            fh.write(f"[{ts}] {message}\n")

    def step_begin(
        self,
        task: TaskRecord,
        index: int,
        total: int,
        description: str,
        *,
        manager: TaskManager | None = None,
    ) -> None:
        title = f"========== 步骤 {index}/{total}：{description} =========="
        self.info(task, title, step=index, manager=manager)
        self.info(task, next_step_message_from(index, total, description), step=index, manager=manager)

    def event(
        self,
        task: TaskRecord,
        action: str,
        result: str,
        *,
        manager: TaskManager | None = None,
        **extra: Any,
    ) -> None:
        payload = {
            "taskId": task.taskId,
            "timestamp": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
            "action": action,
            "result": result,
            "retryCount": task.retryCount,
            "status": task.status.value if hasattr(task.status, "value") else str(task.status),
            **{k: v for k, v in extra.items() if v is not None},
        }
        self._append(task, payload, console=f"{payload['timestamp']} {action} {result}", manager=manager)

    def save_task(self, task: TaskRecord, *, manager: TaskManager | None = None) -> None:
        path = self._dir(task.taskId) / "task.json"
        path.write_text(task.model_dump_json(indent=2), encoding="utf-8")
        if manager:
            manager.persist(task)
