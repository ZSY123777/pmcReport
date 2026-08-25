from __future__ import annotations

import keyring

from keyboard.controller import type_text

__all__ = ["get_secret", "type_credential", "has_credential", "fill_credential", "CredentialError"]

SERVICE = "desktop-agent"


class CredentialError(LookupError):
    pass


def get_secret(credential_id: str) -> str:
    secret = keyring.get_password(SERVICE, credential_id)
    if not secret:
        raise CredentialError(f"credential not found: {credential_id}")
    return secret


def type_credential(credential_id: str) -> dict:
    secret = get_secret(credential_id)
    result = type_text(secret)
    return {"success": True, "credential_id": credential_id, "method": result.get("method")}


def has_credential(credential_id: str) -> dict:
    secret = keyring.get_password(SERVICE, credential_id)
    return {"success": True, "credential_id": credential_id, "exists": bool(secret)}


def fill_credential(selector: str, credential_id: str) -> dict:
    from browser.playwright_driver import fill_credential as browser_fill_credential

    return browser_fill_credential(selector, credential_id)
