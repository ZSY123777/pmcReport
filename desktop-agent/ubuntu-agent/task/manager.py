from __future__ import annotations

import threading
import uuid
from typing import Any

from agent.loop import AgentLoop
from db.store import CommandStore, create_command_store
from models.actions import TaskRecord, TaskStatus
from models.commands import BusinessType
from task.logger import TaskLogger


class TaskManager:
    def __init__(self, store: CommandStore | None = None) -> None:
        self.logger = TaskLogger()
        self.loop = AgentLoop()
        self.store = store or create_command_store()
        self._tasks: dict[str, TaskRecord] = {}
        self._meta: dict[str, dict[str, Any]] = {}
        self._lock = threading.Lock()
        self._cancel_flags: set[str] = set()

    def create(
        self,
        instruction: str,
        task_id: str | None = None,
        *,
        business_type: BusinessType | None = None,
        source: str = "internal",
        external_ref: str | None = None,
        params: dict[str, Any] | None = None,
    ) -> TaskRecord:
        task = TaskRecord(
            taskId=task_id or f"TASK-{uuid.uuid4().hex[:8]}",
            instruction=instruction,
            businessType=business_type.value if business_type else None,
            source=source,
            externalRef=external_ref,
            params=params or {},
        )
        meta = {
            "business_type": business_type or BusinessType.CUSTOM,
            "source": source,
            "external_ref": external_ref,
            "params": params or {},
        }
        with self._lock:
            self._tasks[task.taskId] = task
            self._meta[task.taskId] = meta
        self.logger.save_task(task, manager=self)
        return task

    def get(self, task_id: str) -> TaskRecord | None:
        task = self._tasks.get(task_id)
        if task:
            return task
        restored = self.store.get_task_record(task_id)
        if restored:
            with self._lock:
                self._tasks[task_id] = restored
            return restored
        return None

    def _meta_for(self, task_id: str) -> dict[str, Any]:
        if task_id in self._meta:
            return self._meta[task_id]
        status = self.store.get_status(task_id)
        if not status:
            return {
                "business_type": BusinessType.CUSTOM,
                "source": "internal",
                "external_ref": None,
                "params": {},
            }
        return {
            "business_type": status.businessType,
            "source": status.source,
            "external_ref": status.externalRef,
            "params": {},
        }

    def persist(self, task: TaskRecord) -> None:
        meta = self._meta_for(task.taskId)
        self.store.upsert_task(
            task,
            business_type=meta["business_type"],
            source=meta["source"],
            external_ref=meta["external_ref"],
            params=meta["params"],
        )

    def run(self, task_id: str) -> TaskRecord:
        task = self.get(task_id)
        if not task:
            raise KeyError(task_id)
        with self._lock:
            self._tasks[task_id] = task
        updated = self.loop.run(task, self.logger, manager=self)
        self.logger.save_task(updated, manager=self)
        return updated

    def run_async(self, task_id: str) -> None:
        thread = threading.Thread(target=self.run, args=(task_id,), daemon=True)
        thread.start()

    def resume(self, task_id: str) -> TaskRecord:
        task = self.get(task_id)
        if not task:
            raise KeyError(task_id)
        if task.status != TaskStatus.HUMAN_REQUIRED:
            return task
        return self.run(task_id)

    def cancel(self, task_id: str) -> TaskRecord:
        task = self.get(task_id)
        if not task:
            raise KeyError(task_id)
        with self._lock:
            self._cancel_flags.add(task_id)
            task.status = TaskStatus.CANCELLED
            self._tasks[task_id] = task
        self.logger.event(task, "task", "CANCELLED", manager=self)
        self.logger.info(task, "收到停止指令，任务已取消", manager=self)
        self.logger.save_task(task, manager=self)
        # 不在停止时同步/异步占 Playwright：否则下一次执行会卡在「排队中」。
        # 浏览器脏状态由下次 open_url → prepare_initial 清理。
        return task

    def is_cancel_requested(self, task_id: str) -> bool:
        with self._lock:
            if task_id in self._cancel_flags:
                return True
            task = self._tasks.get(task_id)
            return bool(task and task.status == TaskStatus.CANCELLED)

    def clear_cancel(self, task_id: str) -> None:
        with self._lock:
            self._cancel_flags.discard(task_id)
