from __future__ import annotations

import os
import re
from dataclasses import dataclass
from pathlib import Path

import yaml

from config.settings import settings


@dataclass(frozen=True)
class MssqlConfig:
    host: str
    port: int
    database: str
    username: str
    password: str
    driver: str = "ODBC Driver 17 for SQL Server"


_JDBC_RE = re.compile(
    r"jdbc:sqlserver://(?P<host>[^:;]+):(?P<port>\d+);databaseName=(?P<database>[^;]+)",
    re.IGNORECASE,
)
# Spring: ${NAME} 或 ${NAME:default}（整段值）
_SPRING_PLACEHOLDER_RE = re.compile(r"^\$\{([^}:]+)(?::(.*))?\}$")


def _resolve_spring_value(raw: object | None) -> str | None:
    """解析 application-*.yml 中的 ${ENV:default}；未设置环境变量时用 default。"""
    if raw is None:
        return None
    text = str(raw).strip()
    match = _SPRING_PLACEHOLDER_RE.match(text)
    if not match:
        return text
    key = match.group(1)
    default = match.group(2) if match.group(2) is not None else ""
    if key in os.environ:
        return os.environ.get(key, "")
    return default


def _parse_jdbc_url(url: str) -> tuple[str, int, str]:
    match = _JDBC_RE.search(url.strip())
    if not match:
        raise ValueError(f"无法解析 SQL Server JDBC URL: {url}")
    return match.group("host"), int(match.group("port")), match.group("database")


def _report_yml_path(profile: str | None = None) -> Path:
    active = profile or settings.report_profile
    return (
        Path(settings.report_root)
        / "poi-service"
        / "src"
        / "main"
        / "resources"
        / f"application-{active}.yml"
    )


def load_report_mssql_config(profile: str | None = None) -> MssqlConfig:
    """从 report/poi-service 的 application-{profile}.yml 读取 spring.datasource 主库配置。"""
    if settings.mssql_host and settings.mssql_database:
        return MssqlConfig(
            host=settings.mssql_host,
            port=settings.mssql_port,
            database=settings.mssql_database,
            username=settings.mssql_username or "",
            password=settings.mssql_password or "",
            driver=settings.mssql_driver,
        )

    yml_path = _report_yml_path(profile)
    if not yml_path.is_file():
        raise FileNotFoundError(f"未找到 report 数据库配置: {yml_path}")

    data = yaml.safe_load(yml_path.read_text(encoding="utf-8")) or {}
    ds = (data.get("spring") or {}).get("datasource") or {}
    url = _resolve_spring_value(ds.get("url"))
    username = _resolve_spring_value(ds.get("username"))
    password = _resolve_spring_value(ds.get("password"))
    if not url or not username or password is None:
        raise ValueError(f"{yml_path} 中缺少 spring.datasource.url/username/password")

    host, port, database = _parse_jdbc_url(url)
    return MssqlConfig(
        host=host,
        port=port,
        database=database,
        username=username,
        password=password,
        driver=settings.mssql_driver,
    )


def mssql_connection_string(cfg: MssqlConfig) -> str:
    return (
        f"DRIVER={{{cfg.driver}}};"
        f"SERVER={cfg.host},{cfg.port};"
        f"DATABASE={cfg.database};"
        f"UID={cfg.username};"
        f"PWD={cfg.password};"
        f"TrustServerCertificate=yes;"
    )
