from __future__ import annotations

from models.actions import ActionStep, TaskPlan

# ---------- 本阶段范围：做到打开 ZPPR041 查询页即停 ----------
CONNECTION_NAME = "in office"
CLIENT = "800"
ACCOUNT_PRIMARY = "SUNJ"
ACCOUNT_FALLBACK = "LIUHX"
CRED_PRIMARY = "SAP_SUNJ_PASSWORD"
CRED_FALLBACK = "SAP_LIUHX_PASSWORD"
MENU_FOLDER = "生产综合报表查询"
MENU_ITEM = "ZPPR041-物料库存综合查询"
TX_CODE = "ZPPR041"


def _step(index: int, total: int, description: str, **kwargs) -> ActionStep:
    return ActionStep(description=description, **kwargs)


def build_sap_zppr041_from_login_plan() -> TaskPlan:
    """登录窗已打开时：直接填账密（不做 Logon/双击）。"""
    total = 3
    return TaskPlan(
        summary="快速：已有登录窗 → SUNJ/LIUHX 登录（止于进主页）",
        steps=[
            _step(
                1,
                total,
                "确认登录窗已打开",
                action="sap_wait_login_dialog",
            ),
            _step(
                2,
                total,
                f"登录：先 {ACCOUNT_PRIMARY}，占用则终止再试 {ACCOUNT_FALLBACK}",
                action="sap_login_failover",
                text=f"{ACCOUNT_PRIMARY},{ACCOUNT_FALLBACK}",
                name=f"{CRED_PRIMARY},{CRED_FALLBACK}",
            ),
            _step(
                3,
                total,
                "确认已进入轻松访问主页",
                action="sap_wait_login_dialog",
                text="轻松访问,用户菜单,收藏夹",
            ),
        ],
    )


def build_sap_zppr041_to_connection_plan() -> TaskPlan:
    """联调用：只做到双击 in office（图1→第4步），等待尽量短。"""
    total = 3
    return TaskPlan(
        summary="快速：打开 SAP Logon → 双击 in office（止于第4步）",
        steps=[
            _step(1, total, "打开或激活 SAP Logon 740", action="ensure_app", name="saplogon"),
            _step(2, total, "短暂等待窗口", action="wait", seconds=0.4),
            _step(
                3,
                total,
                f"双击右侧连接「{CONNECTION_NAME}」（系统 PRO / 10.160.0.25）",
                action="sap_open_connection",
                text=CONNECTION_NAME,
            ),
        ],
    )


def build_sap_zppr041_plan() -> TaskPlan:
    """
    Phase1：SAP Logon → 双击 in office → 登录（SUNJ 失败/占用则 LIUHX）
    → 主页左侧「生产综合报表查询」→ 打开 ZPPR041-物料库存综合查询。
    查询/去#版/导出/推送尚未接入。
    """
    total = 11
    return TaskPlan(
        summary=(
            "SAP Logon → 双击 in office → SUNJ/LIUHX 登录 → "
            "打开 生产综合报表查询/ZPPR041（本阶段止于此）"
        ),
        steps=[
            _step(1, total, "打开或激活 SAP Logon 740", action="ensure_app", name="saplogon"),
            _step(2, total, "短暂等待窗口", action="wait", seconds=0.4),
            _step(
                3,
                total,
                f"双击右侧连接「{CONNECTION_NAME}」（系统 PRO / 10.160.0.25）",
                action="sap_open_connection",
                text=CONNECTION_NAME,
            ),
            _step(4, total, "等待登录窗", action="wait", seconds=0.4),
            _step(
                5,
                total,
                "确认出现登录界面（窗口标题 SAP / UIA）",
                action="sap_wait_login_dialog",
            ),
            _step(
                6,
                total,
                f"登录：先 {ACCOUNT_PRIMARY}；若多次登录弹窗则选第2项（不结束其他登录）+绿勾；失败再试 {ACCOUNT_FALLBACK}",
                action="sap_login_failover",
                text=f"{ACCOUNT_PRIMARY},{ACCOUNT_FALLBACK}",
                name=f"{CRED_PRIMARY},{CRED_FALLBACK}",
            ),
            _step(7, total, "等待主页", action="wait", seconds=0.35),
            _step(
                8,
                total,
                "确认已进入轻松访问主页（UIA）",
                action="sap_wait_login_dialog",
                text="轻松访问,用户菜单,收藏夹",
            ),
            _step(
                9,
                total,
                f"左侧菜单打开「{MENU_FOLDER}」→「{MENU_ITEM}」（找不到则事务码 {TX_CODE}）",
                action="sap_open_zppr041",
                text=MENU_FOLDER,
                name=MENU_ITEM,
            ),
            _step(10, total, "等待查询页", action="wait", seconds=0.35),
            _step(
                11,
                total,
                "确认已打开物料库存综合查询（UIA，本阶段结束）",
                action="sap_wait_login_dialog",
                text="ZPPR041,物料库存,综合查询,查询研发",
            ),
        ],
    )


def plan_sap_zppr041(instruction: str) -> TaskPlan | None:
    text = (instruction or "").lower()
    if any(k in text for k in ("from_login", "已有登录", "从登录", "只登录")):
        return build_sap_zppr041_from_login_plan()
    if any(k in text for k in ("to_connection", "to_step4", "到第4", "只到连接", "双击 in office")):
        return build_sap_zppr041_to_connection_plan()
    keys = ("zppr041", "物料库存", "sap_zppr041", "生产综合报表", "去#版", "去＃版")
    if "sap" in text and any(k.lower() in text for k in keys):
        return build_sap_zppr041_plan()
    if "zppr041" in text:
        return build_sap_zppr041_plan()
    return None
