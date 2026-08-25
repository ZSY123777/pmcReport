from __future__ import annotations

from collections import OrderedDict
from threading import Lock
from time import time
from typing import Any


class IdempotencyStore:
    def __init__(self, max_size: int = 500, ttl_seconds: int = 3600) -> None:
        self.max_size = max_size
        self.ttl_seconds = ttl_seconds
        self._data: OrderedDict[str, tuple[float, dict[str, Any]]] = OrderedDict()
        self._lock = Lock()

    def get(self, action_id: str | None) -> dict[str, Any] | None:
        if not action_id:
            return None
        with self._lock:
            self._purge_locked()
            item = self._data.get(action_id)
            if not item:
                return None
            ts, payload = item
            if time() - ts > self.ttl_seconds:
                self._data.pop(action_id, None)
                return None
            self._data.move_to_end(action_id)
            replay = dict(payload)
            replay["idempotentReplay"] = True
            return replay

    def put(self, action_id: str | None, payload: dict[str, Any]) -> None:
        if not action_id:
            return
        with self._lock:
            self._data[action_id] = (time(), dict(payload))
            self._data.move_to_end(action_id)
            while len(self._data) > self.max_size:
                self._data.popitem(last=False)

    def _purge_locked(self) -> None:
        now = time()
        expired = [k for k, (ts, _) in self._data.items() if now - ts > self.ttl_seconds]
        for key in expired:
            self._data.pop(key, None)


store = IdempotencyStore()
