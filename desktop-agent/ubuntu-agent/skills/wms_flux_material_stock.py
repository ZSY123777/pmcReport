from __future__ import annotations

from models.actions import ActionStep, TaskPlan

PORTAL_URL = "https://portal.innolight.com:50001/"
PORTAL_USERNAME = "jinrong.lai"
PORTAL_PASSWORD_CREDENTIAL = "IPORTAL_PASSWORD"
FLUX_USERNAME = "E265P4"
FLUX_PASSWORD_CREDENTIAL = "WMS_FLUX_PASSWORD"
PLANTS = "1000,2000,5000,5001"
# 查询结果加载：用户说约 1~5 分钟
QUERY_WAIT_SEC = 300.0


def _step(index: int, total: int, description: str, **kwargs) -> ActionStep:
    return ActionStep(description=description, **kwargs)


def build_wms_flux_material_stock_plan() -> TaskPlan:
    total = 10
    return TaskPlan(
        summary=(
            "iPortal → WMS(新)/直开 FLUX → 登录 E265P4 → 仓库确认 → "
            f"PMC材料库存查询 → 厂区 {PLANTS} 查询 → 全选导出 → 暂存(PMC飞书)"
        ),
        steps=[
            _step(1, total, "打开或激活 Chrome", action="ensure_app", name="chrome"),
            _step(2, total, "打开 iPortal 门户", action="open_url", url=PORTAL_URL),
            _step(
                3,
                total,
                "必要时登录 iPortal",
                action="login_if_needed",
                text=PORTAL_USERNAME,
                credential_id=PORTAL_PASSWORD_CREDENTIAL,
            ),
            _step(
                4,
                total,
                "点击「WMS(新)」；失败则直开 FLUX URL",
                action="flux_open_wms_entry",
            ),
            _step(
                5,
                total,
                f"FLUX 登录 {FLUX_USERNAME}（含强制登录/选择仓库确认）",
                action="flux_wms_login",
                text=FLUX_USERNAME,
                credential_id=FLUX_PASSWORD_CREDENTIAL,
            ),
            _step(
                6,
                total,
                "打开菜单 → PMC操作 → 材料库存查询(新-PMC)",
                action="flux_open_pmc_query",
            ),
            _step(
                7,
                total,
                f"当前厂区勾选 {PLANTS} 并查询",
                action="flux_query_plants",
                text=PLANTS,
            ),
            _step(
                8,
                total,
                "等待库存加载出数据（表格底栏近义匹配「总数/总共/合计 N」且 N>0；约1~5分钟）",
                action="flux_wait_inventory",
                seconds=QUERY_WAIT_SEC,
            ),
            _step(
                9,
                total,
                "全选 → 导出 → 导出所选数据 → 弹窗导出并暂存",
                action="flux_export_and_stage",
                pattern="*",
                verify={"file_exists": True},
            ),
            _step(
                10,
                total,
                "导出完成（成功后推 PMC 飞书群）",
                action="screenshot",
            ),
        ],
    )


def plan_wms_flux_material_stock(instruction: str) -> TaskPlan | None:
    text = (instruction or "").strip().lower()
    if not any(
        k in text
        for k in (
            "wms_flux_material_stock",
            "wms材料库存导出（新）",
            "wms材料库存导出(新)",
            "flux wms",
            "材料库存查询(新-pmc)",
            "材料库存查询（新-pmc）",
            "wms(新)",
            "wms（新）",
        )
    ):
        return None
    return build_wms_flux_material_stock_plan()
