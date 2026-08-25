from __future__ import annotations

from enum import Enum
from typing import Any

from pydantic import BaseModel, Field

from models.actions import StepProgressItem, TaskStatus


class BusinessType(str, Enum):
    PORTAL_ICORD = "portal_icord"
    OUT_TH_EXPORT = "out_th_export"
    BAIDU_SEARCH = "baidu_search"
    SAP = "sap"
    CUSTOM = "custom"


DEFAULT_INSTRUCTIONS: dict[BusinessType, str] = {
    BusinessType.PORTAL_ICORD: (
        "打开 https://portal.innolight.com:50001/ ，登录后进入 iCoRD，"
        "左侧菜单进入生产-工单信息（苏州），输入工单号 FO6841268L01，点击查询，"
        "等待出现已加载全部数据后，再点击 Excel导出 并打开文件"
    ),
    BusinessType.OUT_TH_EXPORT: (
        "打开 iPortal 登录后进入 iCoRD，一级菜单物料-外发泰国，"
        "切换到 outTH 标签页，侧栏扩展-导出，点击开始导出并暂存 xlsx"
    ),
    BusinessType.SAP: "打开 SAP Logon 并导出销售数据",
    BusinessType.CUSTOM: "",
}


def build_instruction(
    business_type: BusinessType,
    instruction: str | None,
    params: dict[str, Any] | None,
) -> str:
    if instruction and instruction.strip():
        return instruction.strip()
    extra = params or {}
    if business_type == BusinessType.BAIDU_SEARCH:
        query = extra.get("query")
        if not query:
            raise ValueError("businessType=baidu_search 时需提供 instruction 或 params.query")
        return f'打开Chrome，进入百度，搜索"{query}"'
    default = DEFAULT_INSTRUCTIONS.get(business_type, "")
    if not default:
        raise ValueError(f"businessType={business_type.value} 时需提供 instruction")
    return default


class CommandDispatchIn(BaseModel):
    commandId: str | None = None
    businessType: BusinessType
    instruction: str | None = None
    params: dict[str, Any] = Field(default_factory=dict)
    source: str = "feishu_miaoda"
    externalRef: str | None = None


class CommandDispatchOut(BaseModel):
    commandId: str
    businessType: BusinessType
    status: TaskStatus


class CommandProgressOut(BaseModel):
    current: int = 0
    total: int = 0
    currentDescription: str = ""
    steps: list[StepProgressItem] = Field(default_factory=list)
    log: list[str] = Field(default_factory=list)


def build_progress_log(current: int, total: int, description: str, steps: list[Any]) -> list[str]:
    lines: list[str] = []
    for step in steps or []:
        if isinstance(step, dict):
            index = int(step.get("index") or 0)
            status = str(step.get("status") or "")
            desc = str(step.get("description") or step.get("action") or "").strip()
            extra_logs = step.get("logs") or []
        else:
            index = int(getattr(step, "index", 0) or 0)
            status = str(getattr(step, "status", "") or "")
            desc = str(getattr(step, "description", None) or getattr(step, "action", "") or "").strip()
            extra_logs = getattr(step, "logs", None) or []
        if index <= 0 or current <= 0 or index > current:
            continue
        suffix = f" [{status}]" if status and status.lower() != "pending" else ""
        lines.append(f"{index}/{total} {desc}{suffix}")
        for log in extra_logs:
            text = str(log).strip()
            if text:
                lines.append(f"  {text}")
    if not lines and current > 0 and description:
        lines.append(f"{current}/{total} {description}")
    return lines


class CommandEventOut(BaseModel):
    timestamp: str
    eventType: str
    message: str | None = None
    step: int | None = None
    result: str | None = None


class CommandStatusOut(BaseModel):
    commandId: str
    businessType: BusinessType
    instruction: str
    status: TaskStatus
    source: str
    externalRef: str | None = None
    progress: CommandProgressOut | None = None
    progressLog: str | None = None
    filePath: str | None = None
    stagedPath: str | None = None
    error: str | None = None
    reason: str | None = None
    planSummary: str | None = None
    createdAt: str
    updatedAt: str
    recentEvents: list[CommandEventOut] = Field(default_factory=list)
