from pathlib import Path
import sys

from pydantic_settings import BaseSettings, SettingsConfigDict


ROOT = Path(__file__).resolve().parents[1]
PROJECT_ROOT = ROOT.parent
IS_WINDOWS = sys.platform.startswith("win")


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
    # Linux Scheme B：默认本机 data 目录；Windows 可在 .env 覆盖
    allowed_file_roots: str = (
        f"{PROJECT_ROOT / 'data' / 'staging'};{PROJECT_ROOT / 'data' / 'downloads'}"
        if not IS_WINDOWS
        else r"D:\Download;C:\Users\Public\Downloads"
    )
    allowed_apps: str = "chrome,msedge,excel,saplogon,notepad,chromium"
    chrome_cdp_port: int = 9222
    action_ttl_seconds: int = 3600
    action_cache_size: int = 500
    # Scheme B：Linux 默认无头；Windows 桌面调试可设 EXECUTOR_HEADLESS=false
    headless: bool = not IS_WINDOWS
    # 空=用 Playwright 自带 chromium；Windows 可填 chrome
    browser_channel: str = "chrome" if IS_WINDOWS else ""
    secrets_file: str = str(PROJECT_ROOT / "data" / "secrets.env")
    # 浏览器视口 / 窗口尺寸（侧栏菜单自动化依赖稳定分辨率）
    viewport_width: int = 1920
    viewport_height: int = 1080
    # 页面缩放：0.75=75%，同窗口能看到更多侧栏菜单；过小会影响点击精度
    browser_zoom: float = 0.75

    @property
    def allowed_file_root_list(self) -> list[Path]:
        roots = [Path(p.strip()) for p in self.allowed_file_roots.split(";") if p.strip()]
        # 始终允许项目 data 目录
        for extra in (Path(self.staging_dir), Path(self.browser_download_dir), PROJECT_ROOT / "data"):
            if extra not in roots:
                roots.append(extra)
        return roots

    @property
    def allowed_app_list(self) -> set[str]:
        return {x.strip().lower() for x in self.allowed_apps.split(",") if x.strip()}

    @property
    def viewport(self) -> dict[str, int]:
        return {"width": int(self.viewport_width), "height": int(self.viewport_height)}

    @property
    def zoom(self) -> float:
        value = float(self.browser_zoom or 1.0)
        if value > 2.5:
            value = value / 100.0
        return max(0.5, min(1.5, value))


settings = Settings()
