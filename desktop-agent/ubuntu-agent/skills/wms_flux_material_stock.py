from __future__ import annotations

from models.actions import ActionStep, TaskPlan

PORTAL_URL = "https://portal.innolight.com:50001/"
PORTAL_USERNAME = "jinrong.lai"
PORTAL_PASSWORD_CREDENTIAL = "IPORTAL_PASSWORD"
FLUX_USERNAME = "E265P4"
FLUX_PASSWORD_CREDENTIAL = "WMS_FLUX_PASSWORD"
PLANTS_LOCAL = "2000"
PLANTS_PROD = "1000,2000,5000,5001"
# 查询结果加载：每 20 秒截图识别；本地(dev)最长 10 分钟，生产(prod)最长 20 分钟
QUERY_WAIT_SEC_LOCAL = 600.0
QUERY_WAIT_SEC_PROD = 1200.0
QUERY_POLL_SEC = 20.0


def _report_profile() -> str:
    try:
        from config.settings import settings

        return (getattr(settings, "report_profile", None) or "dev").strip().lower()
    except Exception:
        return "dev"


def query_plants() -> str:
    """本地只查 2000，生产仍查 1000,2000,5000,5001。"""
    return PLANTS_PROD if _report_profile() == "prod" else PLANTS_LOCAL


def query_wait_seconds() -> float:
    """按 REPORT_PROFILE 区分：prod=20 分钟，其余（含本地 dev）=10 分钟。"""
    return QUERY_WAIT_SEC_PROD if _report_profile() == "prod" else QUERY_WAIT_SEC_LOCAL


def _step(index: int, total: int, description: str, **kwargs) -> ActionStep:
    return ActionStep(description=description, **kwargs)


def build_wms_flux_material_stock_plan() -> TaskPlan:
    wait_sec = query_wait_seconds()
    wait_min = int(wait_sec // 60)
    plants = query_plants()
    total = 10
    return TaskPlan(
        summary=(
            "iPortal → WMS(新)/直开 FLUX → 登录 E265P4 → 仓库确认 → "
            f"PMC材料库存查询 → 厂区 {plants} 查询 → 全选导出 → 暂存(PMC飞书)"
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
                f"当前厂区勾选 {plants} 并查询",
                action="flux_query_plants",
                text=plants,
            ),
            _step(
                8,
                total,
                f"耐心等待库存加载（每20秒截图识别底栏「总数/总共/合计 N」且 N>0；有数据立刻下一步；本环境最长约{wait_min}分钟）",
                action="flux_wait_inventory",
                seconds=wait_sec,
            ),
            _step(
                9,
                total,
                "正常尺寸下：表头全选→导出→导出所选→确认所有页→导出配置「导出」→后台下载「下载」→等完成再下文件并暂存",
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
