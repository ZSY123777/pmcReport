from __future__ import annotations

import re
from typing import Any
from urllib.parse import quote

from models.actions import ActionStep, TaskPlan

# 主地址 + 备选：Default 打不开时直开登录页（与菜单失败直开查询页同思路）
LOGIN_URL = "http://server21/Default.aspx,http://server21/QMCSLogin.aspx"
MATERIAL_QUERY_URL = (
    "http://server21/WareHouseManageMent/WHPartStoreInfo/WHPartStoreQuery.aspx?FunctionID=0127"
)
# B 方案：直开物料追溯（跳过查询→Total）；仓位/厂区按现场约定固定
TRACE_STORE_ID = "6010"
TRACE_URL_TMPL = (
    "http://server21/ShopFloorManage/Parts_Traceability/PartsTraceabilityMain.aspx"
    "?strPartNum={part}&strStoreID={store}&strVendorCode=&fac={fac}&Product="
)
USERNAME = "E11073"
PASSWORD_CREDENTIAL = "WMS_SERVER21_PASSWORD"
PLANT = "苏州"
DEFAULT_MATERIAL = "100-0002"
FAC = "1000"
# task.params 标记：已切过 B 方案，避免死循环
FAILOVER_FLAG = "_wmsAltPlan"


def _step(index: int, total: int, description: str, **kwargs) -> ActionStep:
    return ActionStep(description=description, **kwargs)


def _extract_material_no(instruction: str) -> str:
    text = (instruction or "").strip()
    for pattern in (
        r"料号\s*[：:]\s*([A-Za-z0-9\-._/]+)",
        r"material(?:No|Nr|Number)?\s*[：:=\s]\s*([A-Za-z0-9\-._/]+)",
        r"本次料号\s*[：:]\s*([A-Za-z0-9\-._/]+)",
        r"\b(\d{2,4}-\d{3,5})\b",
    ):
        m = re.search(pattern, text, flags=re.I)
        if m:
            return m.group(1).strip()
    return DEFAULT_MATERIAL


def resolve_material_no(instruction: str = "", params: dict[str, Any] | None = None) -> str:
    extra = params or {}
    for key in ("materialNo", "material", "partNo", "query"):
        raw = extra.get(key)
        if raw is not None and str(raw).strip():
            return str(raw).strip()
    return _extract_material_no(instruction)


def build_traceability_url(material_no: str | None = None) -> str:
    material = (material_no or DEFAULT_MATERIAL).strip() or DEFAULT_MATERIAL
    return TRACE_URL_TMPL.format(
        part=quote(material, safe="-._"),
        store=TRACE_STORE_ID,
        fac=FAC,
    )


def build_wms_material_stock_plan(material_no: str | None = None) -> TaskPlan:
    material = (material_no or DEFAULT_MATERIAL).strip() or DEFAULT_MATERIAL
    total = 15
    return TaskPlan(
        summary=(
            f"WMS 登录(苏州/{USERNAME}) → 材料库存查询 → "
            f"料号 {material} / fac {FAC} → Total → 新标签导出All库存 → 暂存(PMC飞书)"
        ),
        steps=[
            _step(1, total, "打开或激活 Chrome", action="ensure_app", name="chrome"),
            _step(
                2,
                total,
                "打开 WMS 登录页（失败则直开 QMCSLogin）",
                action="open_url",
                url=LOGIN_URL,
            ),
            _step(3, total, "等待登录页", action="wait", seconds=0.2),
            _step(
                4,
                total,
                f"厂区苏州；账号 {USERNAME} 登录",
                action="wms_login",
                text=USERNAME,
                credential_id=PASSWORD_CREDENTIAL,
                name=PLANT,
            ),
            _step(5, total, "等待进入主页", action="wait", seconds=0.3),
            _step(
                6,
                total,
                "打开材料库存查询页",
                action="frame_goto",
                name="main",
                url=MATERIAL_QUERY_URL,
            ),
            _step(7, total, "等待查询页", action="wait", seconds=0.2),
            _step(
                8,
                total,
                f"填写料号 {material}",
                action="type",
                target={
                    "type": "selector",
                    "value": (
                        "#txtPartNum,"
                        "input#txtPartNum,"
                        "xpath=//*[contains(normalize-space(),'料号')]/following::input[not(@type='hidden')][1],"
                        "xpath=//input[contains(@name,'Part') or contains(@id,'Part')]"
                    ),
                },
                text=material,
            ),
            _step(
                9,
                total,
                f"fac 选中 {FAC}",
                action="ensure_select",
                name="fac",
                text=FAC,
            ),
            _step(
                10,
                total,
                "点击搜索",
                action="click_search",
                text="每页显示",
            ),
            _step(11, total, "等待查询结果加载（异步出表，最长约60s）", action="wait", seconds=1.0),
            _step(
                12,
                total,
                "检查表格结果（轮询近义特征；确认无结果才结束）",
                action="require_results_or_finish",
                text="StoreID,storloc,品名,料号,total,Total,电容,原料仓",
                name="表格无查询结果，任务结束",
                seconds=60.0,
            ),
            _step(
                13,
                total,
                "点击 Total（会新开物料追溯标签）",
                action="click_total_link",
            ),
            _step(
                14,
                total,
                "切到新标签 ShopFloor/物料追溯（不要回查询页）",
                action="switch_tab",
                url="ShopFloorManage,PartsTraceability,Traceability,MaterialDetail",
            ),
            _step(
                15,
                total,
                "在新标签点击「导出All库存」并暂存（成功后推飞书）",
                action="download_and_stage",
                text="导出All库存",
                pattern="*",
                verify={"file_exists": True},
            ),
        ],
    )


def build_wms_material_stock_failover_plan(material_no: str | None = None) -> TaskPlan:
    """
    主流程失败后的 B 方案。
    Ubuntu 无会话直开业务 URL 会 ASP.NET 黄页（未将对象引用…）再跳登录，
    因此必须先打开登录页并登录，再打开物料追溯。
    """
    material = (material_no or DEFAULT_MATERIAL).strip() or DEFAULT_MATERIAL
    trace_url = build_traceability_url(material)
    total = 7
    return TaskPlan(
        summary=(
            f"B方案：先登录(苏州/{USERNAME}) → 再打开物料追溯 "
            f"料号{material}/仓{TRACE_STORE_ID}/fac{FAC} → 导出All库存 → 暂存(PMC飞书)"
        ),
        steps=[
            _step(1, total, "打开或激活 Chrome", action="ensure_app", name="chrome"),
            _step(
                2,
                total,
                "打开 WMS 登录页（失败则直开 QMCSLogin）",
                action="open_url",
                url=LOGIN_URL,
            ),
            _step(3, total, "等待登录页", action="wait", seconds=0.35),
            _step(
                4,
                total,
                f"厂区苏州；账号 {USERNAME} 登录",
                action="wms_login",
                text=USERNAME,
                credential_id=PASSWORD_CREDENTIAL,
                name=PLANT,
            ),
            _step(5, total, "等待进入主页", action="wait", seconds=0.4),
            _step(
                6,
                total,
                f"登录后打开物料追溯页（料号 {material}，StoreID={TRACE_STORE_ID}）",
                action="open_url",
                url=trace_url,
            ),
            _step(
                7,
                total,
                "点击「导出All库存」并暂存（成功后推飞书）",
                action="download_and_stage",
                text="导出All库存",
                pattern="*",
                verify={"file_exists": True},
            ),
        ],
    )


def plan_wms_material_stock(instruction: str) -> TaskPlan | None:
    text = instruction.strip().lower()
    if not any(
        k in text
        for k in (
            "wms_material_stock",
            "材料库存",
            "原料仓",
            "server21",
            "导出all库存",
            "物料追溯",
            "wms材料",
        )
    ):
        return None
    return build_wms_material_stock_plan(_extract_material_no(instruction))
