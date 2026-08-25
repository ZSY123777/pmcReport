from __future__ import annotations

import re

from models.actions import ActionStep, Target, TaskPlan


def build_baidu_search_plan(query: str) -> TaskPlan:
    return TaskPlan(
        summary=f"打开 Chrome 进入百度并搜索 {query}",
        steps=[
            ActionStep(action="ensure_app", name="chrome", description="打开或激活 Chrome"),
            ActionStep(action="open_url", url="https://www.baidu.com", description="打开百度"),
            ActionStep(action="wait", seconds=1.2, description="等待首页稳定"),
            ActionStep(action="screenshot", description="截取百度首页"),
            ActionStep(
                action="type",
                target=Target(type="selector", value="#chat-textarea,input[name='wd'],#kw"),
                text=query,
                description="定位搜索框并输入关键词（DOM 优先）",
            ),
            ActionStep(action="press", key="ENTER", description="提交搜索"),
            ActionStep(action="wait", seconds=1.5, description="等待搜索结果"),
            ActionStep(action="screenshot", description="截取搜索结果"),
            ActionStep(
                action="verify_screen",
                verify={"contains_any": [query, "百度为您找到", "搜索", "中际旭创", "chat-textarea"]},
                description="确认搜索结果出现",
            ),
        ],
    )


def plan_baidu_search(instruction: str) -> TaskPlan | None:
    text = instruction.strip()
    if "百度" not in text and "baidu" not in text.lower():
        return None
    query = _extract_query(text)
    if not query:
        return None
    return build_baidu_search_plan(query)


def _extract_query(instruction: str) -> str | None:
    for pattern in (
        r"搜索\s*[“\"'「『](.+?)[”\"'」』]",
        r"搜索\s+(.+)$",
        r"baidu[^\w]*.*[“\"'](.+?)[”\"']",
    ):
        match = re.search(pattern, instruction, re.I)
        if match:
            return match.group(1).strip().rstrip("。.")
    return None
