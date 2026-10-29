from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict


ROOT = Path(__file__).resolve().parents[1]
PROJECT_ROOT = ROOT.parent


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_prefix="EXECUTOR_",
        env_file=(PROJECT_ROOT / ".env", ROOT / ".env"),
        extra="ignore",
    )

    host: str = "127.0.0.1"
    port: int = 18080
    wait_after_action: float = 0.3
    screenshot_dir: str = str(ROOT / "data" / "screenshots")
    chrome_profile_dir: str = str(PROJECT_ROOT / "data" / "chrome-profile")
    browser_download_dir: str = str(PROJECT_ROOT / "data" / "downloads")
    staging_dir: str = str(PROJECT_ROOT / "data" / "staging")
    allowed_file_roots: str = (
        rf"{PROJECT_ROOT / 'data' / 'staging'};"
        rf"{PROJECT_ROOT / 'data' / 'downloads'};"
        r"D:\Download;"
        r"C:\Users\Public\Downloads;"
        rf"{Path.home() / 'Downloads'}"
    )

    allowed_apps: str = "chrome,msedge,excel,saplogon,notepad"
    chrome_cdp_port: int = 9222
    action_ttl_seconds: int = 3600
    action_cache_size: int = 500
    # 浏览器视口 / 窗口尺寸（侧栏菜单自动化依赖稳定分辨率）
    viewport_width: int = 1920
    viewport_height: int = 1080
    # 页面缩放：最大化后缩到 50%，侧栏一次能看到更多菜单
    browser_zoom: float = 0.5

    @property
    def allowed_file_root_list(self) -> list[Path]:
        return [Path(p.strip()) for p in self.allowed_file_roots.split(";") if p.strip()]

    @property
    def allowed_app_list(self) -> set[str]:
        return {x.strip().lower() for x in self.allowed_apps.split(",") if x.strip()}

    @property
    def viewport(self) -> dict[str, int]:
        return {"width": int(self.viewport_width), "height": int(self.viewport_height)}

    @property
    def zoom(self) -> float:
        value = float(self.browser_zoom or 1.0)
        # 允许 0.5~1.5；也兼容传 75 表示 75%
        if value > 2.5:
            value = value / 100.0
        return max(0.4, min(1.5, value))


settings = Settings()
