from __future__ import annotations

import json
import sqlite3
import threading
from datetime import datetime
from typing import Any, Protocol

import pyodbc

from config.report_db import MssqlConfig, load_report_mssql_config, mssql_connection_string
from config.settings import settings
from models.actions import TaskRecord, TaskStatus
from models.commands import BusinessType, CommandEventOut, CommandProgressOut, CommandStatusOut, build_progress_log


def _now_str() -> str:
    return datetime.now().strftime("%Y-%m-%d %H:%M:%S")


def _format_dt(value: Any) -> str:
    if isinstance(value, datetime):
        return value.strftime("%Y-%m-%d %H:%M:%S")
    return str(value or "")


class CommandStore(Protocol):
    def close(self) -> None: ...

    def upsert_task(
        self,
        task: TaskRecord,
        *,
        business_type: BusinessType,
        source: str = "feishu_miaoda",
        external_ref: str | None = None,
        params: dict[str, Any] | None = None,
    ) -> None: ...

    def append_event(self, command_id: str, payload: dict[str, Any]) -> None: ...

    def get_task_record(self, command_id: str) -> TaskRecord | None: ...

    def get_status(self, command_id: str, *, event_limit: int = 20) -> CommandStatusOut | None: ...


class SqliteCommandStore:
    """本地 SQLite，仅用于单测或离线调试。"""

    def __init__(self, db_path: str | None = None) -> None:
        from pathlib import Path

        self.db_path = db_path or settings.db_path
        if self.db_path != ":memory:":
            Path(self.db_path).parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.Lock()
        self._conn = sqlite3.connect(self.db_path, check_same_thread=False)
        self._conn.row_factory = sqlite3.Row
        self._init_schema()

    def close(self) -> None:
        with self._lock:
            self._conn.close()

    def _init_schema(self) -> None:
        with self._lock:
            self._conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS agent_command (
                    command_id TEXT PRIMARY KEY,
                    business_type TEXT NOT NULL,
                    instruction TEXT NOT NULL,
                    status TEXT NOT NULL,
                    source TEXT,
                    external_ref TEXT,
                    params_json TEXT,
                    plan_summary TEXT,
                    progress_current INTEGER DEFAULT 0,
                    progress_total INTEGER DEFAULT 0,
                    progress_current_description TEXT DEFAULT '',
                    progress_steps_json TEXT,
                    file_path TEXT,
                    staged_path TEXT,
                    error TEXT,
                    reason TEXT,
                    snapshot_json TEXT,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                );

                CREATE TABLE IF NOT EXISTS agent_command_event (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    command_id TEXT NOT NULL,
                    event_time TEXT NOT NULL,
                    event_type TEXT NOT NULL,
                    payload_json TEXT NOT NULL
                );

                CREATE INDEX IF NOT EXISTS idx_agent_command_event_command_id
                    ON agent_command_event(command_id);
                """
            )
            self._conn.commit()

    def upsert_task(
        self,
        task: TaskRecord,
        *,
        business_type: BusinessType,
        source: str = "feishu_miaoda",
        external_ref: str | None = None,
        params: dict[str, Any] | None = None,
    ) -> None:
        now = _now_str()
        progress = task.progress
        with self._lock:
            existing = self._conn.execute(
                "SELECT created_at FROM agent_command WHERE command_id = ?",
                (task.taskId,),
            ).fetchone()
            created_at = existing["created_at"] if existing else now
            self._conn.execute(
                """
                INSERT INTO agent_command (
                    command_id, business_type, instruction, status, source, external_ref,
                    params_json, plan_summary, progress_current, progress_total,
                    progress_current_description, progress_steps_json, file_path, staged_path,
                    error, reason, snapshot_json, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(command_id) DO UPDATE SET
                    instruction = excluded.instruction,
                    status = excluded.status,
                    plan_summary = excluded.plan_summary,
                    progress_current = excluded.progress_current,
                    progress_total = excluded.progress_total,
                    progress_current_description = excluded.progress_current_description,
                    progress_steps_json = excluded.progress_steps_json,
                    file_path = excluded.file_path,
                    staged_path = excluded.staged_path,
                    error = excluded.error,
                    reason = excluded.reason,
                    snapshot_json = excluded.snapshot_json,
                    updated_at = excluded.updated_at
                """,
                self._task_values(task, business_type, source, external_ref, params, created_at, now),
            )
            self._conn.commit()

    def append_event(self, command_id: str, payload: dict[str, Any]) -> None:
        event_type = payload.get("type") or payload.get("action") or "event"
        with self._lock:
            self._conn.execute(
                """
                INSERT INTO agent_command_event (command_id, event_time, event_type, payload_json)
                VALUES (?, ?, ?, ?)
                """,
                (
                    command_id,
                    payload.get("timestamp") or _now_str(),
                    event_type,
                    json.dumps(payload, ensure_ascii=False),
                ),
            )
            self._conn.commit()

    def get_task_record(self, command_id: str) -> TaskRecord | None:
        with self._lock:
            row = self._conn.execute(
                "SELECT snapshot_json FROM agent_command WHERE command_id = ?",
                (command_id,),
            ).fetchone()
        if not row or not row["snapshot_json"]:
            return None
        return TaskRecord.model_validate_json(row["snapshot_json"])

    def get_status(self, command_id: str, *, event_limit: int = 20) -> CommandStatusOut | None:
        with self._lock:
            row = self._conn.execute(
                "SELECT * FROM agent_command WHERE command_id = ?",
                (command_id,),
            ).fetchone()
            if not row:
                return None
            events = self._conn.execute(
                """
                SELECT event_time, event_type, payload_json
                FROM agent_command_event
                WHERE command_id = ?
                ORDER BY id DESC
                LIMIT ?
                """,
                (command_id, event_limit),
            ).fetchall()
        return _build_status_from_row(row, events, event_time_key="event_time")

    @staticmethod
    def _task_values(
        task: TaskRecord,
        business_type: BusinessType,
        source: str,
        external_ref: str | None,
        params: dict[str, Any] | None,
        created_at: str,
        now: str,
    ) -> tuple[Any, ...]:
        progress = task.progress
        return (
            task.taskId,
            business_type.value,
            task.instruction,
            task.status.value,
            source,
            external_ref,
            json.dumps(params or {}, ensure_ascii=False),
            task.plan.summary if task.plan else None,
            progress.current if progress else 0,
            progress.total if progress else 0,
            progress.currentDescription if progress else "",
            json.dumps([s.model_dump() for s in progress.steps] if progress else [], ensure_ascii=False),
            task.filePath,
            task.stagedPath,
            task.error,
            task.reason,
            task.model_dump_json(),
            created_at,
            now,
        )


class MssqlCommandStore:
    """report 主库 SQL Server（BudgetDB / ProjMTR）。"""

    def __init__(self, cfg: MssqlConfig | None = None) -> None:
        self._cfg = cfg or load_report_mssql_config()
        self._lock = threading.Lock()
        self._conn = pyodbc.connect(mssql_connection_string(self._cfg), autocommit=False)

    def close(self) -> None:
        with self._lock:
            self._conn.close()

    def upsert_task(
        self,
        task: TaskRecord,
        *,
        business_type: BusinessType,
        source: str = "feishu_miaoda",
        external_ref: str | None = None,
        params: dict[str, Any] | None = None,
    ) -> None:
        progress = task.progress
        params_json = json.dumps(params or {}, ensure_ascii=False)
        progress_steps_json = json.dumps(
            [s.model_dump() for s in progress.steps] if progress else [],
            ensure_ascii=False,
        )
        with self._lock:
            self._conn.execute(
                """
                MERGE dbo.agent_command AS target
                USING (SELECT ? AS command_id) AS source
                ON target.command_id = source.command_id
                WHEN MATCHED THEN UPDATE SET
                    instruction = ?,
                    status = ?,
                    plan_summary = ?,
                    progress_current = ?,
                    progress_total = ?,
                    progress_current_description = ?,
                    progress_steps_json = ?,
                    file_path = ?,
                    staged_path = ?,
                    error = ?,
                    reason = ?,
                    snapshot_json = ?,
                    updated_at = SYSDATETIME()
                WHEN NOT MATCHED THEN INSERT (
                    command_id, business_type, instruction, status, source, external_ref,
                    params_json, plan_summary, progress_current, progress_total,
                    progress_current_description, progress_steps_json, file_path, staged_path,
                    error, reason, snapshot_json, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, SYSDATETIME(), SYSDATETIME());
                """,
                (
                    task.taskId,
                    task.instruction,
                    task.status.value,
                    task.plan.summary if task.plan else None,
                    progress.current if progress else 0,
                    progress.total if progress else 0,
                    progress.currentDescription if progress else "",
                    progress_steps_json,
                    task.filePath,
                    task.stagedPath,
                    task.error,
                    task.reason,
                    task.model_dump_json(),
                    task.taskId,
                    business_type.value,
                    task.instruction,
                    task.status.value,
                    source,
                    external_ref,
                    params_json,
                    task.plan.summary if task.plan else None,
                    progress.current if progress else 0,
                    progress.total if progress else 0,
                    progress.currentDescription if progress else "",
                    progress_steps_json,
                    task.filePath,
                    task.stagedPath,
                    task.error,
                    task.reason,
                    task.model_dump_json(),
                ),
            )
            self._conn.commit()

    def append_event(self, command_id: str, payload: dict[str, Any]) -> None:
        event_type = payload.get("type") or payload.get("action") or "event"
        event_time = payload.get("timestamp") or _now_str()
        with self._lock:
            self._conn.execute(
                """
                INSERT INTO dbo.agent_command_event (command_id, event_time, event_type, payload_json)
                VALUES (?, ?, ?, ?)
                """,
                (command_id, event_time, event_type, json.dumps(payload, ensure_ascii=False)),
            )
            self._conn.commit()

    def get_task_record(self, command_id: str) -> TaskRecord | None:
        with self._lock:
            row = self._conn.execute(
                "SELECT snapshot_json FROM dbo.agent_command WHERE command_id = ?",
                (command_id,),
            ).fetchone()
        if not row or not row.snapshot_json:
            return None
        return TaskRecord.model_validate_json(row.snapshot_json)

    def get_status(self, command_id: str, *, event_limit: int = 20) -> CommandStatusOut | None:
        with self._lock:
            row = self._conn.execute(
                "SELECT * FROM dbo.agent_command WHERE command_id = ?",
                (command_id,),
            ).fetchone()
            if not row:
                return None
            events = self._conn.execute(
                """
                SELECT TOP (?) event_time, event_type, payload_json
                FROM dbo.agent_command_event
                WHERE command_id = ?
                ORDER BY id DESC
                """,
                (event_limit, command_id),
            ).fetchall()
        return _build_status_from_row(row, events, event_time_key="event_time")


def _build_status_from_row(row: Any, events: list[Any], *, event_time_key: str) -> CommandStatusOut:
    progress_steps = json.loads(_col(row, "progress_steps_json") or "[]")
    current = _col(row, "progress_current") or 0
    total = _col(row, "progress_total") or 0
    current_desc = _col(row, "progress_current_description") or ""
    progress_log = build_progress_log(current, total, current_desc, progress_steps)
    progress = CommandProgressOut(
        current=current,
        total=total,
        currentDescription=current_desc,
        steps=progress_steps,
        log=progress_log,
    )
    recent_events: list[CommandEventOut] = []
    for event in reversed(events):
        payload = json.loads(_col(event, "payload_json"))
        recent_events.append(
            CommandEventOut(
                timestamp=_format_dt(_col(event, event_time_key)),
                eventType=_col(event, "event_type"),
                message=payload.get("message"),
                step=payload.get("step"),
                result=payload.get("result"),
            )
        )
    return CommandStatusOut(
        commandId=_col(row, "command_id"),
        businessType=BusinessType(_col(row, "business_type")),
        instruction=_col(row, "instruction"),
        status=TaskStatus(_col(row, "status")),
        source=_col(row, "source") or "feishu_miaoda",
        externalRef=_col(row, "external_ref"),
        progress=progress if progress.total else None,
        progressLog="\n".join(progress_log) if progress_log else None,
        filePath=_col(row, "file_path"),
        stagedPath=_col(row, "staged_path"),
        error=_col(row, "error"),
        reason=_col(row, "reason"),
        planSummary=_col(row, "plan_summary"),
        createdAt=_format_dt(_col(row, "created_at")),
        updatedAt=_format_dt(_col(row, "updated_at")),
        recentEvents=recent_events,
    )


def _col(row: Any, name: str) -> Any:
    if hasattr(row, name):
        return getattr(row, name)
    if isinstance(row, sqlite3.Row):
        return row[name]
    try:
        return row[name]
    except (KeyError, TypeError, IndexError):
        return None


def create_command_store(db_path: str | None = None) -> CommandStore:
    if settings.db_backend == "sqlite":
        return SqliteCommandStore(db_path=db_path)
    return MssqlCommandStore()
