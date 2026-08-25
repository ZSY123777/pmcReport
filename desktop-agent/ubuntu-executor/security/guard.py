from pathlib import Path

from config.settings import settings


DANGEROUS_BLOCKED = {
    "shutdown",
    "format",
    "rmdir",
    "del",
    "remove",
    "regedit",
    "powershell",
    "cmd",
    "bash",
    "wscript",
    "cscript",
    "msiexec",
    "bcdedit",
}


class SafetyError(ValueError):
    pass


def assert_allowed_app(name: str) -> str:
    key = (name or "").strip().lower()
    key = key.removesuffix(".exe")
    if key in DANGEROUS_BLOCKED:
        raise SafetyError(f"blocked app: {name}")
    if key not in settings.allowed_app_list:
        raise SafetyError(f"app not in whitelist: {name}")
    return key


def assert_safe_path(path: str | Path) -> Path:
    target = Path(path).expanduser().resolve()
    allowed = [p.expanduser().resolve() for p in settings.allowed_file_root_list]
    if not allowed:
        raise SafetyError("no allowed file roots configured")
    for root in allowed:
        try:
            target.relative_to(root)
            return target
        except ValueError:
            continue
    raise SafetyError(f"path not under allowed roots: {target}")
