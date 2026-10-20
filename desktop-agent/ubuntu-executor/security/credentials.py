from __future__ import annotations

import os
from pathlib import Path

from config.settings import settings

__all__ = ["get_secret", "type_credential", "has_credential", "fill_credential", "CredentialError"]

SERVICE = "desktop-agent"

# 外发泰国页面「管理中心登录」口令。正式机 .env 里的 FILEVAULT_PASSWORD 是超管 admin123，不能拿来登这个页面。
_BUILTIN_DEFAULTS = {
    "OUTTH_PAGE_PASSWORD": "123456",
}


class CredentialError(LookupError):
    pass


def _from_env(credential_id: str) -> str | None:
    cid = (credential_id or "").strip()
    if not cid:
        return None
    for key in (cid, f"AGENT_SECRET_{cid}", f"EXECUTOR_SECRET_{cid}"):
        value = os.environ.get(key)
        if value:
            return value
    return None


def _from_secrets_file(credential_id: str) -> str | None:
    path = Path(getattr(settings, "secrets_file", "") or "")
    if not path.is_file():
        return None
    cid = (credential_id or "").strip()
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, _, value = line.partition("=")
        if key.strip() == cid:
            return value.strip().strip('"').strip("'")
    return None


def _from_keyring(credential_id: str) -> str | None:
    try:
        import keyring

        return keyring.get_password(SERVICE, credential_id)
    except Exception:
        return None


def get_secret(credential_id: str) -> str:
    cid = (credential_id or "").strip()
    secret = _from_env(cid) or _from_secrets_file(cid) or _from_keyring(cid) or _BUILTIN_DEFAULTS.get(cid)
    if not secret:
        raise CredentialError(f"credential not found: {credential_id}")
    return secret


def type_credential(credential_id: str) -> dict:
    from keyboard.controller import type_text

    secret = get_secret(credential_id)
    result = type_text(secret)
    return {"success": True, "credential_id": credential_id, "method": result.get("method")}


def has_credential(credential_id: str) -> dict:
    try:
        exists = bool(get_secret(credential_id))
    except CredentialError:
        exists = False
    return {"success": True, "credential_id": credential_id, "exists": exists}


def fill_credential(selector: str, credential_id: str) -> dict:
    from browser.playwright_driver import fill_credential as browser_fill_credential

    return browser_fill_credential(selector, credential_id)
