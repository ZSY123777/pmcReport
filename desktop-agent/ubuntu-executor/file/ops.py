from __future__ import annotations

import fnmatch
import shutil
import time
from pathlib import Path
from typing import Any

from security.guard import assert_safe_path

def exists(path: str) -> dict[str, Any]:
    target = assert_safe_path(path)
    return {"success": True, "path": str(target), "exists": target.exists(), "isFile": target.is_file()}


def list_dir(directory: str, pattern: str = "*") -> dict[str, Any]:
    root = assert_safe_path(directory)
    if not root.is_dir():
        raise FileNotFoundError(f"not a directory: {root}")
    files = []
    for item in sorted(root.iterdir()):
        if fnmatch.fnmatch(item.name, pattern):
            files.append(
                {
                    "name": item.name,
                    "path": str(item),
                    "isFile": item.is_file(),
                    "size": item.stat().st_size if item.exists() else 0,
                }
            )
    return {"success": True, "directory": str(root), "pattern": pattern, "files": files}


def wait_file(path: str | None = None, directory: str | None = None, pattern: str = "*", timeout: float = 60.0) -> dict[str, Any]:
    deadline = time.time() + timeout
    last: dict[str, Any] | None = None
    while time.time() < deadline:
        if path:
            last = exists(path)
            if last.get("exists"):
                return last
        elif directory:
            last = list_dir(directory, pattern)
            files = [f for f in last.get("files", []) if f.get("isFile")]
            if files:
                newest = max(files, key=lambda f: Path(f["path"]).stat().st_mtime)
                return {"success": True, "exists": True, "file": newest, **last}
        else:
            raise ValueError("path or directory is required")
        time.sleep(0.5)
    return {"success": False, "exists": False, "timeout": True, "last": last}


def open_file(path: str) -> dict[str, Any]:
    import os
    import subprocess
    import sys

    target = assert_safe_path(path)
    if not target.is_file():
        raise FileNotFoundError(f"file not found: {target}")
    if sys.platform.startswith("win"):
        os.startfile(str(target))
        return {
            "success": True,
            "path": str(target),
            "opened": True,
            "logs": [f"已用系统默认程序打开文件：{target.name}"],
        }
    try:
        subprocess.Popen(["xdg-open", str(target)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        return {
            "success": True,
            "path": str(target),
            "opened": True,
            "logs": [f"已尝试用 xdg-open 打开：{target.name}"],
        }
    except Exception:
        return {
            "success": True,
            "path": str(target),
            "opened": False,
            "logs": [f"文件已就绪（未打开桌面程序）：{target}"],
        }


def copy_file(source: str, dest_dir: str, dest_name: str | None = None) -> dict[str, Any]:
    src = assert_safe_path(source)
    if not src.is_file():
        raise FileNotFoundError(f"file not found: {src}")
    dest_root = assert_safe_path(dest_dir)
    dest_root.mkdir(parents=True, exist_ok=True)
    target = dest_root / (dest_name or src.name)
    shutil.copy2(src, target)
    size = target.stat().st_size
    if size <= 0:
        raise RuntimeError(f"copied file is empty: {target}")
    return {
        "success": True,
        "source": str(src.resolve()),
        "path": str(target.resolve()),
        "filename": target.name,
        "size": size,
        "logs": [
            f"文件已复制到暂存目录：{target}",
            f"文件大小：{size} 字节，可供后续上传",
        ],
    }


def file_info(path: str) -> dict[str, Any]:
    target = assert_safe_path(path)
    if not target.is_file():
        raise FileNotFoundError(f"file not found: {target}")
    size = target.stat().st_size
    return {"success": True, "path": str(target.resolve()), "filename": target.name, "size": size, "exists": True}
