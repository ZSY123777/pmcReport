from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict


ROOT = Path(__file__).resolve().parents[1]
PROJECT_ROOT = ROOT.parent


def _default_report_root() -> str:
    parent = PROJECT_ROOT.parent
    if (parent / "poi-service").is_dir():
        return str(parent)
    sibling = parent / "report"
    if sibling.is_dir():
        return str(sibling)
    return str(parent)


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=(PROJECT_ROOT / ".env", ROOT / ".env"),
        extra="ignore",
    )

    windows_executor_url: str = "http://127.0.0.1:18080"
    # MaaFramework 引擎（Node，图像识别 RPA）。out_th_export / wms_flux_material_stock 由此承载。
    maa_rpa_url: str = "http://127.0.0.1:18082"
    maa_rpa_poll_seconds: float = 3.0
    # FLUX 多厂区查询最长 15 分钟，整体超时留足余量
    maa_rpa_timeout_seconds: float = 1800.0
    agent_host: str = "0.0.0.0"
    agent_port: int = 18081
    wait_after_action: float = 0.2
    action_max_retry: int = 2
    screenshot_stability_seconds: float = 0.25
    # 任意硬等/轮询间隙上限（秒）；长操作靠短轮询+实时日志，禁止闷等
    max_wait_seconds: float = 2.0
    file_wait_timeout: float = 90
    ocr_engine: str = "auto"
    vision_api_base: str = ""
    vision_api_key: str = ""
    vision_model: str = "gpt-4o-mini"
    llm_api_base: str = ""
    llm_api_key: str = ""
    llm_model: str = "gpt-4o-mini"
    request_timeout: float = 90
    data_dir: str = str(ROOT / "data")
    db_backend: str = "mssql"
    db_path: str = str(ROOT / "data" / "agent.db")
    report_root: str = _default_report_root()
    report_profile: str = "dev"
    mssql_host: str = ""
    mssql_port: int = 1433
    mssql_database: str = ""
    mssql_username: str = ""
    mssql_password: str = ""
    mssql_driver: str = "ODBC Driver 17 for SQL Server"
    staging_dir: str = str(PROJECT_ROOT / "data" / "staging")
    browser_download_dir: str = str(PROJECT_ROOT / "data" / "downloads")
    icord_cookie_ttl_sec: int = 40 * 60
    icord_username: str = "jinrong.lai"
    icord_password_credential_id: str = "IPORTAL_PASSWORD"
    icord_portal_url: str = "https://portal.innolight.com:50001/go/iCoRD"
    # 外发泰国 / 管理中心超级管理员（Agent 固定用此账号登录）
    filevault_username: str = "admin"
    filevault_password_credential_id: str = "FILEVAULT_PASSWORD"


settings = Settings()
