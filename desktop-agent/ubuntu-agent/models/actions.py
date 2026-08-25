from __future__ import annotations

from enum import Enum
from typing import Any, Literal

from pydantic import BaseModel, Field


class TaskStatus(str, Enum):
    CREATED = "CREATED"
    PLANNING = "PLANNING"
    EXECUTING = "EXECUTING"
    WAITING = "WAITING"
    VERIFYING = "VERIFYING"
    SUCCESS = "SUCCESS"
    FAILED = "FAILED"
    RETRY = "RETRY"
    HUMAN_REQUIRED = "HUMAN_REQUIRED"
    CANCELLED = "CANCELLED"


class Target(BaseModel):
    type: Literal["text", "selector", "uia", "image", "vision", "coord", "window", "auto"] = "auto"
    value: str | None = None
    x: int | None = None
    y: int | None = None
    name: str | None = None
    process: str | None = None
    automationId: str | None = None
    controlType: str | None = None


class ActionStep(BaseModel):
    action: str
    actionId: str | None = None
    requestId: str | None = None
    target: Target | None = None
    text: str | None = None
    key: str | None = None
    keys: list[str] | None = None
    url: str | None = None
    x: int | None = None
    y: int | None = None
    amount: int | None = None
    seconds: float | None = None
    path: str | None = None
    directory: str | None = None
    pattern: str | None = None
    credential_id: str | None = None
    name: str | None = None
    title: str | None = None
    process: str | None = None
    verify: dict[str, Any] | None = None
    description: str = ""


class StepProgressItem(BaseModel):
    index: int
    action: str = ""
    description: str = ""
    status: Literal["pending", "running", "success", "failed", "skipped"] = "pending"
    logs: list[str] = Field(default_factory=list)
    screenshot: str | None = None
    screenshotFormat: str | None = None
    screenshotAt: int | None = None


class TaskProgress(BaseModel):
    current: int = 0
    total: int = 0
    currentDescription: str = ""
    steps: list[StepProgressItem] = Field(default_factory=list)


class TaskPlan(BaseModel):
    summary: str = ""
    steps: list[ActionStep] = Field(default_factory=list)


class TaskRecord(BaseModel):
    taskId: str
    instruction: str
    businessType: str | None = None
    source: str | None = None
    externalRef: str | None = None
    params: dict[str, Any] = Field(default_factory=dict)
    status: TaskStatus = TaskStatus.CREATED
    plan: TaskPlan | None = None
    progress: TaskProgress | None = None
    filePath: str | None = None
    stagedPath: str | None = None
    error: str | None = None
    reason: str | None = None
    errorScreenshot: str | None = None
    errorScreenshotFormat: str | None = None
    errorScreenshotAt: int | None = None
    retryCount: int = 0
    events: list[dict[str, Any]] = Field(default_factory=list)
