from __future__ import annotations

from models.actions import ActionStep, TaskPlan

PORTAL_URL = "https://portal.innolight.com:50001/"
PORTAL_USERNAME = "jinrong.lai"
PORTAL_PASSWORD_CREDENTIAL = "IPORTAL_PASSWORD"
MENU_PARENT = "生产"
MENU_CHILD = "工单信息(苏州)"
WORKORDER_NO = "FO6841268L01"
EXPORT_BUTTON = "Excel导出"


def _step(index: int, total: int, description: str, **kwargs) -> ActionStep:
    return ActionStep(description=description, **kwargs)


def build_portal_icord_plan() -> TaskPlan:
    total = 18
    return TaskPlan(
        summary="iPortal 登录 → iCoRD → 工单信息（苏州）→ 输入工单号查询 → Excel 导出 → 暂存目录",
        steps=[
            _step(1, total, "打开或激活 Chrome", action="ensure_app", name="chrome"),
            _step(2, total, "打开 iPortal 门户", action="open_url", url=PORTAL_URL),
            _step(3, total, "等待门户页面加载", action="wait", seconds=0.2),
            _step(4, total, "观察门户首页", action="screenshot"),
            _step(
                5,
                total,
                "检测登录状态，必要时输入账号密码登录",
                action="login_if_needed",
                text=PORTAL_USERNAME,
                credential_id=PORTAL_PASSWORD_CREDENTIAL,
            ),
            _step(6, total, "等待登录完成", action="wait", seconds=0.2),
            _step(7, total, "识别并点击 iCoRD 入口", action="click_text", text="iCoRD"),
            _step(8, total, "等待 iCoRD 新标签页加载", action="wait", seconds=0.4),
            _step(
                9,
                total,
                "观察 iCoRD 首页：折叠全部菜单并缩放至 50%",
                action="prepare_icord_home",
            ),
            _step(
                10,
                total,
                "展开「生产」菜单并进入「工单信息(苏州)」",
                action="navigate_menu",
                name=MENU_PARENT,
                text=MENU_CHILD,
            ),
            _step(11, total, "等待工单列表页面加载", action="wait", seconds=0.2),
            _step(12, total, "观察工单页面", action="screenshot"),
            _step(
                13,
                total,
                "在工单号输入框填入 FO6841268L01",
                action="type",
                target={
                    "type": "selector",
                    "value": "xpath=(//*[normalize-space(text())='工单号'])[1]/following::input[1]"
                },
                text=WORKORDER_NO,
            ),
            _step(
                14,
                total,
                "点击页面内查询按钮（非侧栏菜单）",
                action="click",
                target={
                    "type": "selector",
                    # 表单区蓝色「查询」：与「清除条件」同排的按钮，避免点到侧栏「查询项目工时」
                    "value": (
                        "xpath=//button[.//*[normalize-space()='查询'] "
                        "and following-sibling::button[.//*[normalize-space()='清除条件']]],"
                        "xpath=//*[normalize-space(text())='清除条件']/ancestor::button[1]/preceding-sibling::button[1],"
                        "xpath=//button[normalize-space()='查询']"
                    ),
                },
            ),
            _step(15, total, "等待工单查询加载完成", action="wait", seconds=0.2),
            _step(
                16,
                total,
                "确认页面已加载完成且可导出",
                action="verify_screen",
                verify={"contains_any": [WORKORDER_NO, "已加载全部数据", "✔", "Excel导出", "Excel"]},
            ),
            _step(
                17,
                total,
                "点击 Excel 导出，复制到暂存目录（模拟后续上传）",
                action="download_and_stage",
                text=EXPORT_BUTTON,
                pattern="*.xlsx",
                verify={"file_exists": True},
            ),
            _step(18, total, "导出完成，记录结果", action="screenshot"),
        ],
    )


def plan_portal_icord(instruction: str) -> TaskPlan | None:
    text = instruction.strip().lower()
    if not any(k in text for k in ("innolight", "iportal", "icord", "portal.innolight", "50001", "工单", "excel")):
        return None
    return build_portal_icord_plan()
