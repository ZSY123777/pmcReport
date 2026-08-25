#!/usr/bin/env python3
"""Fetch iCoRD cookies via local executor; auto-picks Windows or Ubuntu script."""

from __future__ import annotations

import platform
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCRIPTS = Path(__file__).resolve().parent


def main() -> int:
    system = platform.system()
    if system == "Windows":
        script = SCRIPTS / "fetch_cookies_win.ps1"
        cmd = ["powershell", "-ExecutionPolicy", "Bypass", "-File", str(script), *sys.argv[1:]]
    elif system in {"Linux", "Darwin"}:
        script = SCRIPTS / "fetch_cookies_ubuntu.sh"
        cmd = ["bash", str(script), *sys.argv[1:]]
    else:
        print(f"Unsupported platform: {system}", file=sys.stderr)
        return 1
    return subprocess.call(cmd, cwd=str(ROOT))


if __name__ == "__main__":
    raise SystemExit(main())
