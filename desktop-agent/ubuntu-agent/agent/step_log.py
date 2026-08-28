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
    return action or "执行步骤"


def result_messages(step: ActionStep, result: dict | None) -> list[str]:
    if not result:
        return []
    action = step.action.strip().lower()
    logs: list[str] = list(result.get("logs") or [])

    if action == "ensure_app":
        if result.get("skippedActivate"):
            logs.append("Chrome 已在运行（未抢占你的工作台浏览器）")
        elif result.get("alreadyOpen"):
            logs.append(f"Chrome 已在运行，已激活窗口")
        else:
            logs.append("已启动 Chrome 浏览器")
    elif action == "open_url":
        title = result.get("title") or ""
        url = result.get("url") or step.url or ""
        logs.append(f"已打开页面：{title or url}")
    elif action == "login_if_needed":
        if result.get("skipped") and not logs:
            logs.append("检测到已登录，跳过登录")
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
