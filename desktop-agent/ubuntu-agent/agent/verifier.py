from __future__ import annotations

from typing import Any

from models.actions import ActionStep
from ocr.engine import find_text


HUMAN_REQUIRED_HINTS = ("验证码", "captcha", "短信验证", "mfa", "两步验证", "选择您")


class Verifier:
    def verify(self, step: ActionStep, result: dict[str, Any], ocr_elements: list[dict[str, Any]] | None = None) -> tuple[bool, str]:
        if result.get("success") is False:
            return False, str(result.get("error") or "action failed")
        if result.get("earlyComplete"):
            return True, str(result.get("reason") or "early complete")
        text_blob = " ".join(str(el.get("text") or "") for el in (ocr_elements or []))
        for hint in HUMAN_REQUIRED_HINTS:
            if hint.lower() in text_blob.lower():
                return False, f"HUMAN_REQUIRED:{hint}"
        spec = step.verify or {}
        if not spec:
            return True, "ok"
        notes: list[str] = []
        if "contains" in spec:
            needle = str(spec["contains"])
            if find_text(ocr_elements or [], needle) or needle in text_blob:
                notes.append(f"found {needle}")
            else:
                return False, f"missing text: {needle}"
        if "contains_any" in spec:
            needles = spec["contains_any"]
            found = None
            for needle in needles:
                if find_text(ocr_elements or [], str(needle)) or str(needle) in text_blob:
                    found = needle
                    break
            if found is None:
                return False, f"missing any of: {needles}"
            notes.append(f"found {found}")
        if "not_contains_any" in spec:
            # 禁止项只用「原文包含」判断，避免模糊匹配把「管理中心」误判成「管理中心登录」
            blob_lower = text_blob.lower()
            for needle in spec["not_contains_any"]:
                n = str(needle or "").strip()
                if not n:
                    continue
                if n.lower() in blob_lower:
                    return False, f"unexpected text: {needle}"
                # 精确 OCR 命中（完全相等或子串），不用 fuzzy find_text
                for el in ocr_elements or []:
                    hay = str(el.get("text") or "")
                    if n == hay or n in hay:
                        return False, f"unexpected text: {needle}"
        if spec.get("file_exists"):
            if result.get("exists") or result.get("file") or result.get("path") or result.get("filePath"):
                notes.append("file exists")
            else:
                return False, "file not found"
        return True, notes[0] if notes else "ok"
