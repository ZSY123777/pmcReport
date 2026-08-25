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
