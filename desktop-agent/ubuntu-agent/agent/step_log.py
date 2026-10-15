from __future__ import annotations

from models.actions import ActionStep


def next_step_message(step: ActionStep, index: int, total: int) -> str:
    desc = (step.description or _default_description(step)).strip()
    return f"下一步 [{index}/{total}]：{desc}"


def _default_description(step: ActionStep) -> str:
    action = step.action.strip().lower()
    if action == "ensure_app":
        return f"打开或激活 {step.name or '应用'}"
    if action == "open_url":
        return f"打开网址 {step.url or ''}"
    if action == "login_if_needed":
        return "检测登录状态，必要时自动登录"
    if action == "wms_login":
        return f"WMS 登录（厂区 {step.name or '苏州'} / 用户 {step.text or ''}）"
    if action == "flux_open_wms_entry":
        return "打开 WMS(新) 或直开 FLUX"
    if action == "flux_wms_login":
        return f"FLUX 登录（用户 {step.text or ''}）"
    if action == "flux_open_pmc_query":
        return "打开 PMC 材料库存查询(新-PMC)"
    if action == "flux_query_plants":
        return f"勾选厂区并查询：{step.text or ''}"
    if action == "flux_wait_inventory":
        return "耐心等待库存加载（每20秒截图；本地最长10分钟/生产最长20分钟）"
    if action == "flux_export_and_stage":
        return "全选导出并暂存"
    if action == "ensure_select":
        return f"下拉「{step.name or ''}」选中「{step.text or ''}」（已是则跳过）"
    if action == "click_search":
        return "点击筛选区搜索图标"
    if action == "click_total_link":
        return "点击 Total 列下的库存链接"
    if action == "require_results_or_finish":
        return "检查查询结果；无结果则结束"
    if action == "click_text":
        return f"点击页面上的「{step.text or ''}」"
    if action == "navigate_menu":
        return f"菜单导航：{step.name or ''} → {step.text or ''}" + (
            f"（失败则直开 {step.url}）" if step.url else ""
        )
    if action == "prepare_icord_home":
        return "观察 iCoRD 首页：折叠全部菜单并缩放至 50%"
    if action == "switch_tab":
        return f"切换到 URL 含「{step.url or step.text or ''}」的标签页"
    if action == "download_and_open":
        return f"点击「{step.text or 'Excel导出'}」下载并打开文件"
    if action == "download_and_stage":
        return f"点击「{step.text or 'Excel导出'}」下载并复制到暂存目录"
    if action == "wait":
        return f"等待 {step.seconds or 0} 秒"
    if action == "screenshot":
        return "截取当前页面"
    if action == "verify_screen":
        return "校验页面内容"
    if action == "sap_login_failover":
        return "SAP 登录（主账号失败/占用则切换备用账号）"
    if action == "sap_open_zppr041":
        return "打开生产综合报表查询 → ZPPR041"
    if action == "double_click":
        return f"双击「{(step.target.value if step.target else None) or step.text or ''}」"
    return action or "执行步骤"


def result_messages(step: ActionStep, result: dict | None) -> list[str]:
    if not result:
        return []
    action = step.action.strip().lower()
    logs: list[str] = list(result.get("logs") or [])

    if action == "ensure_app":
        app = step.name or result.get("name") or "应用"
        if result.get("skippedActivate"):
            logs.append(f"{app} 已在运行（未额外抢焦点）")
        elif result.get("alreadyOpen"):
            logs.append(f"{app} 已在运行，已激活窗口")
        else:
            logs.append(f"已启动 {app}")
    elif action == "sap_open_connection":
        if result.get("method"):
            logs.append(f"连接项定位方式：{result.get('method')}")
    elif action == "open_url":
        title = result.get("title") or ""
        url = result.get("url") or step.url or ""
        if result.get("fallback") == "alt_url":
            logs.append(f"B 方案已直开备选登录页：{result.get('fallbackUrl') or url}")
        logs.append(f"已打开页面：{title or url}")
    elif action == "login_if_needed":
        if result.get("skipped") and not logs:
            logs.append("检测到已登录，跳过登录")
    elif action == "wms_login":
        if result.get("skipped") and not any("跳过" in line for line in logs):
            logs.append("已在系统内，跳过登录")
    elif action == "ensure_select":
        if result.get("skipped") and not any("跳过" in line for line in logs):
            logs.append(f"「{result.get('label') or step.name}」已是目标值，跳过")
    elif action == "require_results_or_finish":
        if result.get("earlyComplete"):
            logs.append(str(result.get("reason") or "无结果，提前结束"))
    elif action == "click_text":
        if result.get("newTab") and not any("标签页" in line for line in logs):
            logs.append(f"已打开新标签页：{result.get('title') or result.get('url') or ''}")
    elif action == "navigate_menu":
        if result.get("fallback") == "direct_url" or result.get("path") == "direct_url":
            logs.append(f"B 方案已直开：{result.get('fallbackUrl') or step.url or ''}")
        elif result.get("expanded"):
            logs.append(f"已展开一级菜单「{result.get('parent') or step.name}」")
        elif result.get("path") == "menu":
            logs.append(f"A 方案菜单成功：{step.name or ''} → {step.text or ''}")
    elif action == "switch_tab":
        if not any("标签页" in line for line in logs):
            logs.append(f"当前标签：{result.get('title') or result.get('url') or ''}")
    elif action == "download_and_open":
        path = result.get("path") or result.get("filePath") or ""
        filename = result.get("filename") or (path.rsplit("\\", 1)[-1] if path else "")
        if filename:
            logs.append(f"文件已下载：{filename}")
        if result.get("opened"):
            logs.append("已用系统默认程序打开文件")
    elif action == "download_and_stage":
        staged = result.get("stagedPath") or result.get("path") or ""
        filename = result.get("filename") or (staged.rsplit("\\", 1)[-1] if staged else "")
        size = result.get("size")
        if staged:
            logs.append(f"文件已暂存：{staged}")
        if filename:
            logs.append(f"暂存文件名：{filename}")
        if size is not None:
            logs.append(f"文件大小：{size} 字节，内容可读")
    elif action == "wait":
        logs.append(f"等待完成（{result.get('waited', step.seconds)} 秒）")
    elif action == "verify_screen":
        logs.append("页面校验通过")

    seen: set[str] = set()
    out: list[str] = []
    for item in logs:
        text = str(item).strip()
        if text and text not in seen:
            seen.add(text)
            out.append(text)
    return out
