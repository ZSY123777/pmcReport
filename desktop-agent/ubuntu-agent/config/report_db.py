from __future__ import annotations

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
    url = ds.get("url")
    username = ds.get("username")
    password = ds.get("password")
    if not url or not username or password is None:
        raise ValueError(f"{yml_path} 中缺少 spring.datasource.url/username/password")

    host, port, database = _parse_jdbc_url(str(url))
    return MssqlConfig(
        host=host,
        port=port,
        database=database,
        username=str(username),
        password=str(password),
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
