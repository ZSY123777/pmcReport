from __future__ import annotations

import platform
import threading
import time
from typing import Any

from client.windows_client import WindowsClient
from config.settings import settings
from services.icord_cookie_store import load_cookies, save_cookies


class IcordCookieCache:
    """Ubuntu / Windows Playwright 登录拿 Cookie，并写入 SQL Server 共用。"""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._cookies = ""
        self._fetched_at = 0.0
        self._ttl_sec = float(getattr(settings, "icord_cookie_ttl_sec", 40 * 60))
        self._username = getattr(settings, "icord_username", "jinrong.lai")
        self._credential_id = getattr(settings, "icord_password_credential_id", "IPORTAL_PASSWORD")
        self._portal_url = getattr(
            settings,
            "icord_portal_url",
            "https://portal.innolight.com:50001/go/iCoRD",
        )
        self._executor_source = (
            "windows-executor" if platform.system() == "Windows" else "ubuntu-executor"
        )

    def _expired(self) -> bool:
        if not self._cookies:
            return True
        return (time.time() - self._fetched_at) >= self._ttl_sec

    def get(self, refresh: bool = False) -> dict[str, Any]:
        with self._lock:
            if not refresh and not self._expired():
                return {
                    "success": True,
                    "complete": True,
                    "cookies": self._cookies,
                    "cached": True,
                    "ageSec": int(time.time() - self._fetched_at),
                    "ttlSec": int(self._ttl_sec),
                    "source": "ubuntu-agent-memory",
                }
            if not refresh:
                from_db = load_cookies()
                if from_db:
                    self._cookies = from_db
                    self._fetched_at = time.time()
                    return {
                        "success": True,
                        "complete": True,
                        "cookies": from_db,
                        "cached": True,
                        "ageSec": 0,
                        "ttlSec": int(self._ttl_sec),
                        "source": "icord-cookie-db",
                    }
            return self._refresh_locked()

    def refresh(self) -> dict[str, Any]:
        with self._lock:
            return self._refresh_locked()

    def _refresh_locked(self) -> dict[str, Any]:
        client = WindowsClient()
        result = client.browser_fetch_icord_cookies(
            username=self._username,
            password_credential_id=self._credential_id,
            portal_url=self._portal_url,
        )
        cookies = str(result.get("cookies") or "").strip()
        complete = bool(result.get("complete") or result.get("success"))
        if complete and cookies:
            self._cookies = cookies
            self._fetched_at = time.time()
            save_cookies(cookies, self._executor_source)
        return {
            "success": complete,
            "complete": complete,
            "cookies": self._cookies if complete else cookies,
            "cached": False,
            "ageSec": 0,
            "ttlSec": int(self._ttl_sec),
            "source": self._executor_source,
            "missing": result.get("missing") or [],
            "logs": result.get("logs") or [],
            "urls": result.get("urls") or [],
            "error": None if complete else (result.get("error") or "failed to fetch icord cookies"),
        }


icord_cookie_cache = IcordCookieCache()
