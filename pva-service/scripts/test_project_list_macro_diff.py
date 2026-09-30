#!/usr/bin/env python3
"""Simulate VBA ProjectListRowHasChanges rules (snapshot vs current)."""
from __future__ import annotations


def norm(s: str) -> str:
    return (s or "").strip()


def values_differ(cur: str, orig: str) -> bool:
    a, b = norm(cur), norm(orig)
    if a == b:
        return False
    if a and b:
        try:
            return float(a) != float(b)
        except ValueError:
            pass
    return True


def row_has_changes(editable_values: list[tuple[str, str, str]]) -> bool:
    """(header, cur, orig) — skip identity cols handled separately in macro."""
    for _hdr, cur, orig in editable_values:
        if not norm(orig) and not norm(cur):
            continue
        if not norm(orig) and norm(cur):
            return True
        if values_differ(cur, orig):
            return True
    return False


def main() -> int:
    # User case: 说明 D3 test333, export snapshot had empty or old value
    assert row_has_changes([("说明", "test333", "old")])
    assert row_has_changes([("说明", "test333", "")])
    assert not row_has_changes([("说明", "same", "same")])
    # MC/代码/项目号不在 editable 循环里，不会单独触发 has-changes
    print("OK: macro diff rules — 说明 change detected; identical skipped")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
