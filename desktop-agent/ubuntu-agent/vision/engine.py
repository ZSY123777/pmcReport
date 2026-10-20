from __future__ import annotations

import json
from typing import Any

import requests

from config.settings import settings
from ocr.engine import find_text


class VisionEngine:
    """Optional vision model. Falls back to OCR text matching when no API key is set."""

    def find_element(self, image_b64: str, description: str, ocr_elements: list[dict[str, Any]] | None = None) -> dict[str, Any] | None:
        ocr_hit = find_text(ocr_elements or [], description)
        if ocr_hit:
            return {"element": description, "bbox": ocr_hit["bbox"], "source": "ocr-fallback", "confidence": ocr_hit.get("confidence")}
        if not settings.vision_api_key:
            return None
        return self._call_vision(image_b64, description)

    def _call_vision(self, image_b64: str, description: str) -> dict[str, Any] | None:
        url = (settings.vision_api_base or "https://api.openai.com/v1").rstrip("/") + "/chat/completions"
        payload = {
            "model": settings.vision_model,
            "messages": [
                {
                    "role": "system",
                    "content": "You locate UI elements. Return JSON only: {\"element\": \"...\", \"bbox\": [x1,y1,x2,y2], \"confidence\": 0.0}",
                },
                {
                    "role": "user",
                    "content": [
                        {"type": "text", "text": f"Find: {description}"},
                        {"type": "image_url", "image_url": {"url": f"data:image/png;base64,{image_b64}"}},
                    ],
                },
            ],
            "temperature": 0,
        }
        headers = {"Authorization": f"Bearer {settings.vision_api_key}"}
        resp = requests.post(url, json=payload, headers=headers, timeout=60)
        resp.raise_for_status()
        content = resp.json()["choices"][0]["message"]["content"]
        start = content.find("{")
        end = content.rfind("}")
        if start < 0 or end < 0:
            return None
        data = json.loads(content[start : end + 1])
        data["source"] = "vision"
        return data

    def judge_step(self, image_b64: str, step_text: str, error: str, logs: list[str]) -> dict[str, Any] | None:
        """把失败现场的截图和日志交给视觉模型，判断这一步的目标画面是否已经出现。"""
        key = settings.vision_api_key or settings.llm_api_key
        if not key or not image_b64:
            return None
        url = (settings.vision_api_base or settings.llm_api_base or "https://api.openai.com/v1").rstrip("/") + "/chat/completions"
        model = settings.vision_model or settings.llm_model
        log_text = "\n".join(str(x) for x in (logs or [])[-12:])
        payload = {
            "model": model,
            "messages": [
                {
                    "role": "system",
                    "content": (
                        "你在判断自动化步骤失败后，页面是否已经达到该步骤的目标。"
                        "只返回 JSON：{\"satisfied\": true/false, \"reason\": \"一句话\"}。"
                        "点不到「扩展」不算失败，不需要点击扩展。"
                        "登录框不存在但台账已经打开，算登录步骤已完成。"
                        "目标按钮或弹窗已经在画面上，也算这一步已完成。"
                    ),
                },
                {
                    "role": "user",
                    "content": [
                        {"type": "text", "text": f"步骤：{step_text}\n报错：{error}\n日志：\n{log_text}"},
                        {"type": "image_url", "image_url": {"url": f"data:image/png;base64,{image_b64}"}},
                    ],
                },
            ],
            "temperature": 0,
        }
        headers = {"Authorization": f"Bearer {key}"}
        resp = requests.post(url, json=payload, headers=headers, timeout=60)
        resp.raise_for_status()
        content = resp.json()["choices"][0]["message"]["content"]
        start = content.find("{")
        end = content.rfind("}")
        if start < 0 or end < 0:
            return None
        data = json.loads(content[start : end + 1])
        data["source"] = "vision"
        data["satisfied"] = bool(data.get("satisfied"))
        data["reason"] = str(data.get("reason") or "")
        return data
