from __future__ import annotations

from models.actions import ActionStep, TaskPlan

PORTAL_URL = "https://portal.innolight.com:50001/"
PORTAL_USERNAME = "jinrong.lai"
PORTAL_PASSWORD_CREDENTIAL = "IPORTAL_PASSWORD"
OUT_TH_URL_FRAGMENT = "/outTH/"
MENU_PARENT = "物料"
MENU_CHILD = "外发泰国"
SIDEBAR_PARENT = "扩展"
SIDEBAR_CHILD = "导出"
EXPORT_BUTTON = "开始导出"
FILEVAULT_USERNAME = "admin"
FILEVAULT_PASSWORD_CREDENTIAL = "FILEVAULT_PASSWORD"


def _step(index: int, total: int, description: str, **kwargs) -> ActionStep:
    return ActionStep(description=description, **kwargs)


def build_out_th_export_plan() -> TaskPlan:
    total = 23
    return TaskPlan(
        summary="iPortal → iCoRD → 物料/外发泰国 → OutTH 导出 → 暂存目录 → 飞书推送",
        steps=[
            # 1–6：与 iPortal 工单导出相同
            _step(1, total, "打开或激活 Chrome", action="ensure_app", name="chrome"),
            _step(2, total, "打开 iPortal 门户", action="open_url", url=PORTAL_URL),
            _step(3, total, "等待门户页面加载", action="wait", seconds=2.0),
            _step(4, total, "观察门户首页", action="screenshot"),
            _step(
                5,
                total,
                "检测登录状态，必要时输入 iPortal 账号密码登录",
                action="login_if_needed",
                text=PORTAL_USERNAME,
                credential_id=PORTAL_PASSWORD_CREDENTIAL,
            ),
            _step(6, total, "等待 iPortal 登录完成", action="wait", seconds=2.0),
            # 7–9：与工单导出相同，先进入 iCoRD
            _step(7, total, "识别并点击 iCoRD 入口", action="click_text", text="iCoRD"),
            _step(8, total, "等待 iCoRD 新标签页加载", action="wait", seconds=4.0),
            _step(
                9,
                total,
                "观察 iCoRD 首页：折叠全部菜单并缩放至 50%",
                action="prepare_icord_home",
            ),
            # 10：在 iCoRD 内菜单导航
            _step(
                10,
                total,
                "在 iCoRD 展开「物料」菜单并进入「外发泰国」",
                action="navigate_menu",
                name=MENU_PARENT,
                text=MENU_CHILD,
            ),
            _step(11, total, "等待外发泰国页新标签加载", action="wait", seconds=3.0),
            _step(
                12,
                total,
                f"切换到 URL 含 {OUT_TH_URL_FRAGMENT} 的标签页",
                action="switch_tab",
                url=OUT_TH_URL_FRAGMENT,
            ),
            _step(13, total, "等待外发泰国页稳定", action="wait", seconds=2.0),
            _step(14, total, "观察外发泰国台账页", action="screenshot"),
            _step(
                15,
                total,
                "检测文件库登录状态，必要时输入账号密码",
                action="login_if_needed",
                text=FILEVAULT_USERNAME,
                credential_id=FILEVAULT_PASSWORD_CREDENTIAL,
            ),
            _step(16, total, "等待文件库登录完成", action="wait", seconds=2.0),
            _step(
                17,
                total,
                "观察登录后页面状态，并保留当前现场截图",
                action="screenshot",
            ),
            _step(
                18,
                total,
                "确认页面为外发泰国台账且侧栏可见",
                action="verify_screen",
                verify={
                    "contains_any": ["外发泰国", "OutTH", "扩展", "导出", "物料操作"],
                    "not_contains_any": ["文件库登录", "请输入真实姓名与密码"],
                },
            ),
            _step(
                19,
                total,
                "展开「扩展」菜单并点击「导出」",
                action="navigate_menu",
                name=SIDEBAR_PARENT,
                text=SIDEBAR_CHILD,
            ),
            _step(20, total, "等待导出弹窗出现", action="wait", seconds=1.5),
            _step(
                21,
                total,
                "确认导出弹窗包含「开始导出」按钮",
                action="verify_screen",
                verify={"contains_any": ["开始导出", "月份范围", "工作表"]},
            ),
            _step(
                22,
                total,
                "点击「开始导出」，复制到暂存目录",
                action="download_and_stage",
                text=EXPORT_BUTTON,
                pattern="*.xlsx",
                verify={"file_exists": True},
            ),
            _step(23, total, "导出完成，记录结果（等待服务端推送飞书）", action="screenshot"),
        ],
    )


def plan_out_th_export(instruction: str) -> TaskPlan | None:
    text = instruction.strip().lower()
    if not any(
        k in text
        for k in (
            "outth",
            "out_th",
            "外发泰国",
            "外发 th",
            "10.162.122.141",
            "开始导出",
            "/outth",
        )
    ):
        return None
    return build_out_th_export_plan()
