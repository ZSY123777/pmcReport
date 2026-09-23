from __future__ import annotations

import base64
import io
import logging
import sys
from pathlib import Path
from typing import Any

from PIL import Image

from config.settings import settings

_DESKTOP_ROOT = Path(__file__).resolve().parents[2]
if str(_DESKTOP_ROOT) not in sys.path:
    sys.path.insert(0, str(_DESKTOP_ROOT))

from common.text_match import find_best_text  # noqa: E402

logger = logging.getLogger(__name__)


class OcrEngine:
    def __init__(self) -> None:
        self._impl = None
        self._backend = "pending"
        self._warned = False

    def _load(self):
        if self._impl is not None:
            return self._impl
        if self._backend == "unavailable":
            return None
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
        self._backend = "unavailable"
        return None

    def run_image(self, image: Image.Image) -> list[dict[str, Any]]:
        engine = self._load()
        if engine is None:
            return []
        import numpy as np

        arr = np.array(image.convert("RGB"))
        result, _ = engine(arr)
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


def find_text(
    elements: list[dict[str, Any]],
    query: str,
    min_score: float = 0.35,
    min_similarity: float = 0.72,
) -> dict[str, Any] | None:
    """Exact / substring first, then fuzzy (OCR noise, spacing, aliases)."""
    return find_best_text(
        elements or [],
        query,
        min_confidence=min_score,
        min_similarity=min_similarity,
    )
