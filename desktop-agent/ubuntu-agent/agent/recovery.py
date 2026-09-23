from __future__ import annotations

import time

from client.windows_client import WindowsClient
from models.actions import ActionStep


class Recovery:
    def recover(self, client: WindowsClient, step: ActionStep, reason: str) -> None:
        if reason.startswith("HUMAN_REQUIRED"):
            return
        time.sleep(0.25)
        try:
            client.press("ESC")
        except Exception:
            pass
        _ = step
