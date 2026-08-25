from __future__ import annotations

import base64
import io
import time
from typing import Any

from PIL import Image

from config.settings import settings


def _grab_via_browser() -> Image.Image | None:
    try:
        from browser import playwright_driver as browser

        raw = browser.screenshot_png()
        if not raw:
            return None
        return Image.open(io.BytesIO(raw)).convert("RGB")
    except Exception:
        return None


def _grab_via_mss(monitor: int = 1) -> Image.Image:
    import mss

    with mss.mss() as sct:
        monitors = sct.monitors
        idx = monitor if 0 <= monitor < len(monitors) else 1
        raw = sct.grab(monitors[idx])
        return Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")


def _grab(monitor: int = 1) -> Image.Image:
    # Scheme B：优先 Playwright 当前页截图（无头可用）
    image = _grab_via_browser()
    if image is not None:
        return image
    try:
        return _grab_via_mss(monitor)
    except Exception as exc:
        raise RuntimeError(
            "screenshot unavailable: browser page not open and desktop capture failed"
        ) from exc


def capture(monitor: int = 1, image_format: str = "png") -> dict[str, Any]:
    image = _grab(monitor)
    buf = io.BytesIO()
    fmt = "JPEG" if image_format.lower() in {"jpg", "jpeg"} else "PNG"
    if fmt == "JPEG":
        image.save(buf, format=fmt, quality=85)
    else:
        image.save(buf, format=fmt)

    return {
        "success": True,
        "width": image.width,
        "height": image.height,
        "image": base64.b64encode(buf.getvalue()).decode("ascii"),
        "format": fmt.lower(),
        "timestamp": int(time.time() * 1000),
    }


def wait_stable(timeout: float | None = None, interval: float = 0.25) -> dict[str, Any]:
    timeout = timeout if timeout is not None else max(settings.wait_after_action, 0.5)
    deadline = time.time() + timeout
    try:
        prev = _grab().resize((64, 36)).tobytes()
    except Exception:
        return {"success": True, "stable": True, "skipped": True}
    time.sleep(interval)
    while time.time() < deadline:
        try:
            current = _grab().resize((64, 36)).tobytes()
        except Exception:
            return {"success": True, "stable": True, "skipped": True}
        if current == prev:
            return {"success": True, "stable": True}
        prev = current
        time.sleep(interval)
    return {"success": True, "stable": False}


def capture_after_stable(monitor: int = 1, image_format: str = "png") -> dict[str, Any]:
    wait_stable()
    return capture(monitor=monitor, image_format=image_format)
