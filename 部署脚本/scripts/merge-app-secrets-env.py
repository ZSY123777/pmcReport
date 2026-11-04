#!/usr/bin/env python3
"""Merge KEY=VALUE env files. Fragment overrides base only for non-empty values."""
from __future__ import annotations

import os
import sys


def parse(text: str) -> tuple[list[str], dict[str, str]]:
    order: list[str] = []
    kv: dict[str, str] = {}
    for raw in text.splitlines():
        line = raw.rstrip("\r")
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if "=" not in line:
            continue
        key, val = line.split("=", 1)
        key = key.strip()
        if not key:
            continue
        if key not in kv:
            order.append(key)
        kv[key] = val
    return order, kv


def read(path: str) -> str:
    if not os.path.isfile(path):
        return ""
    with open(path, "r", encoding="utf-8", errors="replace") as f:
        return f.read()


def write(path: str, order: list[str], kv: dict[str, str]) -> None:
    lines = ["# merged by merge-app-secrets-env.py"]
    for key in order:
        if key in kv:
            lines.append(f"{key}={kv[key]}")
    text = "\n".join(lines) + "\n"
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def merge(base_path: str, fragment_path: str, out_path: str | None = None) -> None:
    out_path = out_path or base_path
    base_order, base_kv = parse(read(base_path))
    frag_order, frag_kv = parse(read(fragment_path))
    for key, val in frag_kv.items():
        if val is None or not str(val).strip():
            continue
        if key not in base_kv:
            base_order.append(key)
        base_kv[key] = val
    write(out_path, base_order, base_kv)
    print(f"[merge-app-secrets] wrote {out_path} ({len(base_kv)} keys)")


def main() -> int:
    if len(sys.argv) < 3:
        print("usage: merge-app-secrets-env.py <base.env> <fragment.env> [out.env]", file=sys.stderr)
        return 2
    base = sys.argv[1]
    frag = sys.argv[2]
    out = sys.argv[3] if len(sys.argv) > 3 else base
    if not os.path.isfile(frag):
        print(f"[merge-app-secrets] missing fragment: {frag}", file=sys.stderr)
        return 1
    merge(base, frag, out)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
