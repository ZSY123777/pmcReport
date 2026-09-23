from __future__ import annotations

import json
import re
from datetime import datetime

import requests

from config.settings import settings
from models.actions import ActionStep, Target, TaskPlan
from models.commands import BusinessType
from skills.baidu_search import build_baidu_search_plan, plan_baidu_search
from skills.out_th_export import build_out_th_export_plan, plan_out_th_export
from skills.portal_icord import build_portal_icord_plan, plan_portal_icord
from skills.sap_zppr041 import build_sap_zppr041_plan, plan_sap_zppr041
from skills.wms_flux_material_stock import build_wms_flux_material_stock_plan, plan_wms_flux_material_stock
from skills.wms_material_stock import build_wms_material_stock_plan, plan_wms_material_stock


HUMAN_HINTS = ("验证码", "短信", "mfa", "captcha", "人工")


class Planner:
    def plan(self, instruction: str, business_type: BusinessType | str | None = None) -> TaskPlan:
        if isinstance(business_type, str):
            business_type = BusinessType(business_type)
        if business_type == BusinessType.PORTAL_ICORD:
            return build_portal_icord_plan()
        if business_type == BusinessType.OUT_TH_EXPORT:
            return build_out_th_export_plan()
        if business_type == BusinessType.BAIDU_SEARCH:
            query = extract_quoted(instruction)
            if not query:
                raise ValueError("baidu_search 指令中未找到搜索关键词")
            return build_baidu_search_plan(query)
        if business_type == BusinessType.SAP_ZPPR041:
            return plan_sap_zppr041(instruction) or build_sap_zppr041_plan()
        if business_type == BusinessType.WMS_MATERIAL_STOCK:
            return plan_wms_material_stock(instruction) or build_wms_material_stock_plan()
        if business_type == BusinessType.WMS_FLUX_MATERIAL_STOCK:
            return plan_wms_flux_material_stock(instruction) or build_wms_flux_material_stock_plan()
        if business_type == BusinessType.SAP:
            # 旧占位：若指令像 ZPPR041 则走新业务，否则保留 3 步骨架
            zppr = plan_sap_zppr041(instruction)
            if zppr:
                return zppr
            sap = self._plan_sap(instruction)
            if sap:
                return sap
            raise ValueError("SAP 业务规划失败")
        if business_type == BusinessType.CUSTOM and settings.llm_api_key:
            return self._plan_llm(instruction)

        portal = plan_portal_icord(instruction)
        if portal:
            return portal
        out_th = plan_out_th_export(instruction)
        if out_th:
            return out_th
        baidu = plan_baidu_search(instruction)
        if baidu:
            return baidu
        wms = plan_wms_material_stock(instruction)
        if wms:
            return wms
        wms_flux = plan_wms_flux_material_stock(instruction)
        if wms_flux:
            return wms_flux
        zppr = plan_sap_zppr041(instruction)
        if zppr:
            return zppr
        sap = self._plan_sap(instruction)
        if sap:
            return sap
        if settings.llm_api_key:
            return self._plan_llm(instruction)
        raise ValueError(
            "暂无匹配技能，且未配置 LLM。当前 MVP 支持百度搜索示例；"
            "配置 LLM_API_KEY 后可对其他自然语言做规划。"
        )

    def _plan_sap(self, instruction: str) -> TaskPlan | None:
        if "sap" not in instruction.lower():
            return None
        return TaskPlan(
            summary="SAP 任务骨架（Phase 后续完善登录/查询/导出）",
            steps=[
                ActionStep(action="ensure_app", name="saplogon", description="确保 SAP Logon 可用"),
                ActionStep(action="screenshot", description="观察 SAP 当前界面"),
                ActionStep(
                    action="find_text",
                    target=Target(type="text", value="SAP"),
                    verify={"contains": "SAP"},
                    description="确认 SAP 窗口文字",
                ),
            ],
        )

    def _plan_llm(self, instruction: str) -> TaskPlan:
        today = datetime.now().strftime("%Y-%m-%d")
        url = (settings.llm_api_base or "https://api.openai.com/v1").rstrip("/") + "/chat/completions"
        system = (
            "You are a Windows desktop agent planner. "
            "Output JSON only: {\"summary\":\"\",\"steps\":[...]} . "
            "Allowed actions: screenshot, click, double_click, right_click, move, scroll, drag, type, press, "
            "hotkey, wait, open_url, activate_window, close_window, find_text, find_element, file_exists, "
            "wait_file, ensure_app, type_credential. "
            f"Today is {today}. Never put raw passwords in steps; use credential_id. "
            "Prefer selector for Chrome, uia for SAP, text/OCR otherwise. Never use raw coordinates as the primary strategy."
        )
        payload = {
            "model": settings.llm_model,
            "messages": [
                {"role": "system", "content": system},
                {"role": "user", "content": instruction},
            ],
            "temperature": 0,
        }
        headers = {"Authorization": f"Bearer {settings.llm_api_key}"}
        resp = requests.post(url, json=payload, headers=headers, timeout=60)
        resp.raise_for_status()
        content = resp.json()["choices"][0]["message"]["content"]
        start = content.find("{")
        end = content.rfind("}")
        data = json.loads(content[start : end + 1])
        steps = [ActionStep.model_validate(s) for s in data.get("steps", [])]
        return TaskPlan(summary=data.get("summary") or "", steps=steps)


def extract_quoted(instruction: str) -> str | None:
    match = re.search(r"[“\"'](.+?)[”\"']", instruction)
    return match.group(1) if match else None
