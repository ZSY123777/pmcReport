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
    SAP_ZPPR041 = "sap_zppr041"
    WMS_MATERIAL_STOCK = "wms_material_stock"
    WMS_FLUX_MATERIAL_STOCK = "wms_flux_material_stock"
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
    BusinessType.SAP_ZPPR041: (
        "打开 SAP Logon 740，双击连接 in office，用 SUNJ（失败或占用则 LIUHX）登录，"
        "进入轻松访问后打开左侧「生产综合报表查询」文件夹下的 ZPPR041-物料库存综合查询"
    ),
    BusinessType.WMS_MATERIAL_STOCK: (
        "打开 http://server21/Default.aspx ，厂区苏州，用户名 E11073 登录 WMS（旧），"
        "左侧原料仓管理 → 材料库存查询，料号 100-0002，fac 1000，搜索后点 Total，"
        "在物料追溯页点击导出All库存并暂存，由 PMC 导出机器人推群"
    ),
    BusinessType.WMS_FLUX_MATERIAL_STOCK: (
        "打开 https://portal.innolight.com:50001/ ，点击 WMS(新)（失败则直开 "
        "https://wms.apps.innolight.com:18888/?culture=zh&ssoclient=WMS ），"
        "FLUX 账号 E265P4 登录，强制登录/选择仓库确认后，打开 PMC操作→材料库存查询(新-PMC)，"
        "当前厂区勾选（本地仅 2000，生产 1000/2000/5000/5001）查询，全选后导出并暂存推群"
    ),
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
    if business_type == BusinessType.WMS_MATERIAL_STOCK:
        material = (
            extra.get("materialNo")
            or extra.get("material")
            or extra.get("partNo")
            or extra.get("query")
            or "100-0002"
        )
        base = DEFAULT_INSTRUCTIONS[BusinessType.WMS_MATERIAL_STOCK]
        return f"{base}；本次料号：{material}"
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
    """生成人类可读步骤日志：含全部步骤及状态（待执行/执行中/成功/失败）。"""
    lines: list[str] = []
    status_cn = {
        "pending": "待执行",
        "running": "执行中",
        "success": "成功",
        "failed": "失败",
        "skipped": "跳过",
    }
    for step in steps or []:
        if isinstance(step, dict):
            index = int(step.get("index") or 0)
            status = str(step.get("status") or "pending")
            desc = str(step.get("description") or step.get("action") or "").strip()
            extra_logs = step.get("logs") or []
        else:
            index = int(getattr(step, "index", 0) or 0)
            status = str(getattr(step, "status", "") or "pending")
            desc = str(getattr(step, "description", None) or getattr(step, "action", "") or "").strip()
            extra_logs = getattr(step, "logs", None) or []
        if index <= 0:
            continue
        label = status_cn.get(status.lower(), status)
        mark = {"success": "✓", "failed": "×", "running": "…", "pending": "○", "skipped": "–"}.get(
            status.lower(), "·"
        )
        lines.append(f"{mark} {index}/{total or len(steps)} {desc} [{label}]")
        if status.lower() in {"running", "success", "failed"}:
            for log in extra_logs:
                text = str(log).strip()
                if text:
                    lines.append(f"    {text}")
    if not lines and current > 0 and description:
        lines.append(f"… {current}/{total} {description} [执行中]")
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
