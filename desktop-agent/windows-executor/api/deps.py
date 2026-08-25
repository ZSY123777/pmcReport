from __future__ import annotations

import time
import uuid
from typing import Any, Callable

from fastapi import Header, Request
from pydantic import BaseModel, Field

from security.idempotency import store


class Envelope(BaseModel):
    requestId: str | None = None
    actionId: str | None = None


def new_ids(body: Envelope | None = None, x_request_id: str | None = None) -> tuple[str, str | None]:
    request_id = (body.requestId if body else None) or x_request_id or f"REQ-{uuid.uuid4().hex[:10]}"
    action_id = body.actionId if body else None
    return request_id, action_id


def run_action(action_id: str | None, request_id: str, fn: Callable[[], dict[str, Any]]) -> dict[str, Any]:
    cached = store.get(action_id)
    if cached:
        cached["requestId"] = cached.get("requestId") or request_id
        return cached
    started = time.perf_counter()
    payload = fn()
    payload.setdefault("success", True)
    payload["requestId"] = request_id
    payload["actionId"] = action_id
    payload["duration"] = round(time.perf_counter() - started, 4)
    store.put(action_id, payload)
    return payload


async def read_request_id(request: Request, x_request_id: str | None = Header(default=None, alias="X-Request-Id")) -> str:
    return x_request_id or request.headers.get("x-request-id") or f"REQ-{uuid.uuid4().hex[:10]}"
