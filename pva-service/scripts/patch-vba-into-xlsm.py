#!/usr/bin/env python3
"""Inject latest PvaSubmitInventory.bas into an existing xlsm for quick macro tests."""
from __future__ import annotations

import sys
from pathlib import Path

from pyopenvba import ExcelFile

ROOT = Path(__file__).resolve().parent
BAS = ROOT / "PvaSubmitInventory.bas"


def patch(path: Path) -> None:
    text = BAS.read_text(encoding="utf-8")
    if text.startswith("\ufeff"):
        text = text[1:]
    text = text.replace("\r\n", "\n").replace("\n", "\r\n")
    with ExcelFile(path) as xf:
        names = list(xf.vba_modules().keys())
        target = "Module1" if "Module1" in names else names[0]
        xf.set_module(target, text)
        xf.save(path)


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: patch-vba-into-xlsm.py <file.xlsm>", file=sys.stderr)
        return 1
    path = Path(sys.argv[1]).resolve()
    patch(path)
    print("patched", path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
