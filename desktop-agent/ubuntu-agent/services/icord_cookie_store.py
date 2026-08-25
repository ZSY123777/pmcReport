from __future__ import annotations

import logging
from typing import Any

from config.report_db import load_report_mssql_config, mssql_connection_string

log = logging.getLogger(__name__)

COOKIE_KEY = "icord_shared"


def _connect():
    import pyodbc

    cfg = load_report_mssql_config()
    return pyodbc.connect(mssql_connection_string(cfg), autocommit=True)


def load_cookies() -> str:
    try:
        conn = _connect()
        try:
            cur = conn.cursor()
            cur.execute(
                "SELECT cookies FROM dbo.icord_cookie WHERE cookie_key = ?",
                COOKIE_KEY,
            )
            row = cur.fetchone()
            if not row:
                return ""
            return str(row[0] or "").strip()
        finally:
            conn.close()
    except Exception as exc:
        log.warning("load icord_cookie from mssql failed: %s", exc)
        return ""


def save_cookies(cookies: str, source: str) -> None:
    text = (cookies or "").strip()
    if not text:
        return
    try:
        conn = _connect()
        try:
            cur = conn.cursor()
            cur.execute(
                """
                UPDATE dbo.icord_cookie
                SET cookies = ?,
                    alive = 1,
                    source = ?,
                    last_fetched_at = SYSDATETIME(),
                    last_verified_at = SYSDATETIME(),
                    updated_at = SYSDATETIME()
                WHERE cookie_key = ?
                """,
                text,
                source or "ubuntu-executor",
                COOKIE_KEY,
            )
            if cur.rowcount == 0:
                cur.execute(
                    """
                    INSERT INTO dbo.icord_cookie
                        (cookie_key, cookies, alive, source, last_fetched_at, last_verified_at)
                    VALUES (?, ?, 1, ?, SYSDATETIME(), SYSDATETIME())
                    """,
                    COOKIE_KEY,
                    text,
                    source or "ubuntu-executor",
                )
        finally:
            conn.close()
    except Exception as exc:
        log.warning("save icord_cookie to mssql failed: %s", exc)


def to_payload(cookies: str, *, cached: bool, source: str) -> dict[str, Any]:
    complete = "ASP.NET_SessionId=" in cookies and "token_ICORD_api=" in cookies
    return {
        "success": complete,
        "complete": complete,
        "cookies": cookies,
        "cached": cached,
        "source": source,
        "error": None if complete else "cookie incomplete",
    }
