from __future__ import annotations

import platform
import uuid
from typing import Any

import requests

from config.settings import settings

# 这几类在 Windows 上走本机 Maa（18082）。Ubuntu 上 18082 没有这条服务，必须走本机浏览器步骤。
MAA_BUSINESS_TYPES = {"out_th_export", "out_th_export_direct", "wms_flux_material_stock", "wms_material_stock"}


def use_maa_engine(business_type: str | None, platform_name: str | None = None) -> bool:
    name = platform_name or platform.system()
    if name != "Windows":
        return False
    return str(business_type or "").strip() in MAA_BUSINESS_TYPES


class MaaRpaClient:
    """转发到 maa-rpa（MaaFramework，18082）的轻量 HTTP 客户端。

    契约（与 poi-service 的 agent 指令契约同构）：
      GET/POST /api/agent/commands/dispatch?businessType=&commandId=
          -> { id, taskId, taskName, commandId, businessType, status:'running', steps, logs, staged, ... }
      GET /api/runs/:id
          -> { status:'running'|'success'|'failed', steps, logs, staged, screenshots, error, ... }
    """

    def __init__(self, base_url: str | None = None, timeout: float | None = None) -> None:
        self.base_url = (base_url or settings.maa_rpa_url).rstrip("/")
        self.timeout = timeout or settings.request_timeout
        self.session = requests.Session()

    def _detail(self, resp: requests.Response) -> str:
        try:
            body = resp.json()
            return str(body.get("error") or body)
        except Exception:
            return resp.text

    def dispatch(self, business_type: str, command_id: str | None) -> dict[str, Any]:
        cid = command_id or f"CMD-{uuid.uuid4().hex[:8]}"
        resp = self.session.post(
            f"{self.base_url}/api/agent/commands/dispatch",
            params={"businessType": business_type, "commandId": cid},
            timeout=self.timeout,
        )
        if not resp.ok:
            raise RuntimeError(f"Maa RPA dispatch HTTP {resp.status_code}: {self._detail(resp)}")
        return resp.json()

    def get_run(self, run_id: str) -> dict[str, Any]:
        resp = self.session.get(f"{self.base_url}/api/runs/{run_id}", timeout=self.timeout)
        if not resp.ok:
            raise RuntimeError(f"Maa RPA get_run HTTP {resp.status_code}: {self._detail(resp)}")
        return resp.json()