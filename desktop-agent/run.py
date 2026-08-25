#!/usr/bin/env python3
"""Cross-platform desktop-agent launcher.

Usage:
  python run.py          # start agent
  python run.py start    # start agent
  python run.py stop     # stop agent
"""

from __future__ import annotations

import platform
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SCRIPTS = ROOT / "scripts"


def _run_windows(action: str, extra: list[str]) -> int:
    script = SCRIPTS / "win" / ("start.ps1" if action == "start" else "stop.ps1")
    cmd = [
        "powershell",
        "-ExecutionPolicy",
        "Bypass",
        "-File",
        str(script),
        *extra,
    ]
    return subprocess.call(cmd)


def _run_unix(action: str, extra: list[str]) -> int:
    script = SCRIPTS / "ubuntu" / ("start.sh" if action == "start" else "stop.sh")
    cmd = ["bash", str(script), *extra]
    return subprocess.call(cmd)


def main(argv: list[str] | None = None) -> int:
    args = list(argv or sys.argv[1:])
    action = "start"
    if args and args[0] in {"start", "stop"}:
        action = args[0]
        args = args[1:]

    system = platform.system()
    if system == "Windows":
        return _run_windows(action, args)
    if system in {"Linux", "Darwin"}:
        return _run_unix(action, args)

    print(f"Unsupported platform: {system}", file=sys.stderr)
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
