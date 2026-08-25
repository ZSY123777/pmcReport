from __future__ import annotations

import base64
import io
import logging
from typing import Any

from PIL import Image

from config.settings import settings

logger = logging.getLogger(__name__)


class OcrEngine:
    def __init__(self) -> None:
        self._impl = None
        self._backend = "none"
        self._warned = False

    def _load(self):
        if self._impl is not None or self._backend == "none":
            return self._impl
        engine = settings.ocr_engine.lower()
        candidates = [engine] if engine != "auto" else ["rapidocr"]
        for name in candidates:
            if name != "rapidocr":
                continue
            try:
                from rapidocr_onnxruntime import RapidOCR

                self._impl = RapidOCR()
                self._backend = "rapidocr"
                return self._impl
            except Exception as exc:
                if not self._warned:
                    logger.warning("RapidOCR unavailable (%s); fallback to browser DOM text only", exc)
                    self._warned = True
        self._backend = "none"
        return None

    def run_image(self, image: Image.Image) -> list[dict[str, Any]]:
        engine = self._load()
        if engine is None:
            return []
        result, _ = engine(image)
        elements: list[dict[str, Any]] = []
        if not result:
            return elements
        for item in result:
            box, text, score = item
            xs = [p[0] for p in box]
            ys = [p[1] for p in box]
            elements.append(
                {
                    "text": text,
                    "bbox": [float(min(xs)), float(min(ys)), float(max(xs)), float(max(ys))],
                    "confidence": float(score),
                }
            )
        return elements

    def run_base64(self, image_b64: str) -> list[dict[str, Any]]:
        raw = base64.b64decode(image_b64)
        image = Image.open(io.BytesIO(raw)).convert("RGB")
        return self.run_image(image)


def center_of(bbox: list[float]) -> tuple[int, int]:
    return int((bbox[0] + bbox[2]) / 2), int((bbox[1] + bbox[3]) / 2)


def find_text(elements: list[dict[str, Any]], query: str, min_score: float = 0.4) -> dict[str, Any] | None:
    q = (query or "").strip().lower()
    if not q:
        return None
    best = None
    best_score = -1.0
    for el in elements:
        text = str(el.get("text") or "")
        hay = text.lower()
        conf = float(el.get("confidence") or 1.0)
        if q == hay:
            score = 2.0 + conf
        elif q in hay:
            score = 1.0 + conf
        else:
            continue
        if score > best_score and conf >= min_score:
            best = el
            best_score = score
    return best
