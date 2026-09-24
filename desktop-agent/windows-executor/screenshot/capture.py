from __future__ import annotations

import io
import time
from typing import Any

import mss
from PIL import Image

from config.settings import settings


def _grab(monitor: int = 1) -> Image.Image:
    with mss.mss() as sct:
        monitors = sct.monitors
        idx = monitor if 0 <= monitor < len(monitors) else 1
        raw = sct.grab(monitors[idx])
        return Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")


def capture(monitor: int = 1, image_format: str = "png") -> dict[str, Any]:
    with mss.mss() as sct:
        monitors = sct.monitors
        idx = monitor if 0 <= monitor < len(monitors) else 1
        mon = monitors[idx]
        raw = sct.grab(mon)
        image = Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")
    buf = io.BytesIO()
    fmt = "JPEG" if image_format.lower() in {"jpg", "jpeg"} else "PNG"
    if fmt == "JPEG":
        image.save(buf, format=fmt, quality=85)
    else:
        image.save(buf, format=fmt)
    import base64

    return {
        "success": True,
        "width": image.width,
        "height": image.height,
        "left": int(mon.get("left") or 0),
        "top": int(mon.get("top") or 0),
        "image": base64.b64encode(buf.getvalue()).decode("ascii"),
        "format": fmt.lower(),
        "timestamp": int(time.time() * 1000),
    }


def wait_stable(timeout: float | None = None, interval: float = 0.25) -> dict[str, Any]:
    timeout = timeout if timeout is not None else max(settings.wait_after_action, 0.5)
    deadline = time.time() + timeout
    prev = _grab().resize((64, 36)).tobytes()
    time.sleep(interval)
    while time.time() < deadline:
        current = _grab().resize((64, 36)).tobytes()
        if current == prev:
            return {"success": True, "stable": True}
        prev = current
        time.sleep(interval)
    return {"success": True, "stable": False}


def capture_after_stable(monitor: int = 1, image_format: str = "png") -> dict[str, Any]:
    wait_stable()
    return capture(monitor=monitor, image_format=image_format)
