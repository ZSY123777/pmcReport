from __future__ import annotations

import json
from pathlib import Path
from typing import Any


def _agent_root() -> Path:
    # ubuntu-agent/.../deploy_version.py -> desktop-agent
    return Path(__file__).resolve().parents[1]


def read_deploy_version() -> dict[str, Any]:
    path = _agent_root() / "DEPLOY_VERSION.json"
    if not path.is_file():
        return {}
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        return data if isinstance(data, dict) else {}
    except Exception:
        return {}


def deploy_version_payload() -> dict[str, Any]:
    info = read_deploy_version()
    if not info:
        return {}
    return {
        "deployVersion": info.get("version"),
        "deployBuiltAt": info.get("builtAt"),
        "deployGitCommit": info.get("gitCommit"),
        "deployComponent": info.get("component"),
    }
