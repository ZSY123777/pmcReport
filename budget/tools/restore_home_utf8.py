# -*- coding: utf-8 -*-
"""
Home.vue 唯一安全修复入口：从 Git 二进制恢复 UTF-8，再依次打补丁。
禁止用 PowerShell / IDE 批量替换改 Home.vue，否则会二次编码乱码。
"""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HOME = ROOT / "budget/src/pages/pvaProdDemandPlan/views/Home.vue"
TOOLS = Path(__file__).resolve().parent

PATCHES = (
    "patch_home_full.py",
    "patch_home_diff.py",
    "patch_home_rollups.py",
    "patch_home_diff_methods.py",
    "patch_home_yield_rollups.py",
    "patch_home_numof_import.py",
    "patch_home_yield_prefix.py",
    "patch_home_qty_display.py",
    "patch_home_manual_zero.py",
)


def main() -> int:
    raw = subprocess.check_output(
        ["git", "-C", str(ROOT), "show", "HEAD:budget/src/pages/pvaProdDemandPlan/views/Home.vue"]
    )
    HOME.write_bytes(raw)
    print("restored from git", len(raw), "bytes ->", HOME)

    for name in PATCHES:
        script = TOOLS / name
        print("run", name)
        r = subprocess.run([sys.executable, str(script)], cwd=str(TOOLS), capture_output=True, text=True)
        if r.stdout:
            print(r.stdout.rstrip())
        if r.returncode != 0:
            print(r.stderr, file=sys.stderr)
            return r.returncode

    data = HOME.read_bytes()
    bad = data.count(bytes([0xC3, 0xA6]))
    logic = data.count(bytes([0xE9, 0x80, 0xBB, 0xE8, 0xBE, 0x91]))
    module = data.count(bytes([0xE6, 0xA8, 0xA1, 0xE5, 0x9D, 0x97]))
    checks = [
        (bad == 0, f"c3a6 mojibake count={bad}"),
        (logic >= 1, f"逻辑 utf8 count={logic}"),
        (module >= 1, f"模块 utf8 count={module}"),
        (b"  numOf," in data, "numOf import"),
        (b"diffFixedColWidth(col)" in data, "diff tab methods"),
        (b"yieldPrefixes(row)" in data, "yield key fix"),
    ]
    ok = True
    for passed, msg in checks:
        print(("ok" if passed else "FAIL"), msg)
        ok = ok and passed
    if not ok:
        return 1
    print("Home.vue ready:", HOME)
    return 0


if __name__ == "__main__":
    sys.exit(main())
