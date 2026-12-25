# -*- coding: utf-8 -*-
"""把 mrp_routing 里占位「504-xxxx」按 BN_BomMaintain 的制程端/PCBA料号替换为真实 504-*。

匹配键：项目代码 + 机种（与制程参数宽表一致）；同一组合只取一条 BOM（优先物料类型含 PCBA）。
"""
from __future__ import annotations

import argparse
import re
import sys

sys.path.insert(0, r"d:\new\pmcReport\pva-service\mrp_engine")

from mrp.config import DbConfig  # noqa: E402
from mrp.db import Database  # noqa: E402

PLACEHOLDER = re.compile(r"^504[-_]x{3,}$", re.I)


def norm_code(v: str) -> str:
    return (v or "").strip().upper()


def norm_model(v: str) -> str:
    return (v or "").strip()


def is_placeholder(part: str) -> bool:
    p = (part or "").strip()
    if not p:
        return False
    if PLACEHOLDER.match(p):
        return True
    return p.upper() in ("504-XXXX", "504_XXXX")


def load_bom_map(db: Database) -> dict[tuple[str, str], str]:
    rows = db.query(
        """
        SELECT LTRIM(RTRIM(ProjectCode)) AS project_code,
               LTRIM(RTRIM(ModelName)) AS machine_model,
               LTRIM(RTRIM(ProcessOrPcba)) AS process_end_part,
               LTRIM(RTRIM(MaterialType)) AS material_type
        FROM dbo.BN_BomMaintain
        WHERE LTRIM(RTRIM(ISNULL(ProcessOrPcba, N''))) LIKE N'504-%'
        """
    )
    buckets: dict[tuple[str, str], list[tuple[int, str]]] = {}
    for r in rows:
        part = (r.get("process_end_part") or "").strip()
        if not part or is_placeholder(part):
            continue
        key = (norm_code(r.get("project_code")), norm_model(r.get("machine_model")))
        mt = (r.get("material_type") or "").upper()
        rank = 0 if "PCBA" in mt or "EVB" in mt else 1
        buckets.setdefault(key, []).append((rank, part))

    out: dict[tuple[str, str], str] = {}
    for key, items in buckets.items():
        items.sort(key=lambda x: (x[0], x[1]))
        # 同组合多料号时取排序后首个（业务上应一致；不一致会打印告警）
        parts = sorted({p for _, p in items}, key=lambda s: s)
        out[key] = parts[0]
        if len(parts) > 1:
            print("WARN multi 504 for", key, "->", parts, "use", out[key])
    return out


def load_project_fallback(db: Database, bom_map: dict[tuple[str, str], str]) -> dict[str, str]:
    by_proj: dict[str, set[str]] = {}
    for (pc, _m), part in bom_map.items():
        by_proj.setdefault(pc, set()).add(part)
    fb: dict[str, str] = {}
    for pc, parts in by_proj.items():
        if len(parts) == 1:
            fb[pc] = next(iter(parts))
    return fb


def fuzzy_part(pc: str, routing_model: str, bom_map: dict[tuple[str, str], str]) -> str | None:
    """产销机种名与 BOM 机种不完全一致时，按关键词重合度匹配。"""
    tokens = [t for t in re.split(r"[\s,./+\\-]+", routing_model or "") if len(t) >= 3]
    if not tokens:
        return None
    scored: list[tuple[int, str]] = []
    for (kpc, km), part in bom_map.items():
        if kpc != pc:
            continue
        km_l = km.lower()
        score = sum(1 for t in tokens if t.lower() in km_l)
        scored.append((score, part))
    if not scored:
        return None
    scored.sort(key=lambda x: (-x[0], x[1]))
    best_score, best_part = scored[0]
    if best_score < 2:
        return None
    tops = [p for s, p in scored if s == best_score]
    uniq = sorted(set(tops))
    if len(uniq) > 1:
        pick = uniq[0]
        print("WARN ambiguous 504", pc, routing_model, uniq, "->", pick)
        return pick
    return best_part


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apply", action="store_true", help="写库（默认只预览）")
    args = ap.parse_args()

    db = Database(DbConfig.from_env())
    db.connect()
    bom_map = load_bom_map(db)
    proj_fb = load_project_fallback(db, bom_map)

    placeholders = db.query(
        """
        SELECT DISTINCT project_code, machine_model, process_end_part
        FROM dbo.mrp_routing
        WHERE LTRIM(RTRIM(ISNULL(process_end_part, N''))) LIKE N'504%'
        """
    )
    todo = []
    missing = []
    for r in placeholders:
        part = (r.get("process_end_part") or "").strip()
        if not is_placeholder(part):
            continue
        pc = norm_code(r.get("project_code"))
        model = norm_model(r.get("machine_model"))
        new_part = (
            bom_map.get((pc, model))
            or fuzzy_part(pc, model, bom_map)
            or proj_fb.get(pc)
        )
        if not new_part:
            missing.append((pc, model, part))
            continue
        todo.append((pc, model, part, new_part))

    print("BOM 504 映射", len(bom_map), "组；待替换占位行", len(todo), "组")
    for pc, model, old, new in sorted(todo)[:30]:
        print(f"  {pc} | {model}: {old} -> {new}")
    if len(todo) > 30:
        print("  ...", len(todo) - 30, "more")

    if missing:
        print("MISSING（BOM 无 504 料号，未改）:")
        for pc, model, old in missing[:20]:
            print(f"  {pc} | {model} | {old}")
        if len(missing) > 20:
            print("  ...", len(missing) - 20, "more")

    if not args.apply:
        print("预览模式，加 --apply 写库")
        db.close()
        return 0 if not missing else 1

    updated = 0
    for pc, model, _old, new_part in todo:
        n = db.execute(
            """
            UPDATE dbo.mrp_routing
            SET process_end_part = ?,
                updated_at = GETDATE()
            WHERE UPPER(LTRIM(RTRIM(project_code))) = ?
              AND LTRIM(RTRIM(machine_model)) = ?
              AND (
                    UPPER(LTRIM(RTRIM(process_end_part))) IN (N'504-XXXX', N'504_XXXX')
                 OR LTRIM(RTRIM(process_end_part)) = N'504-xxxx'
              )
            """,
            [new_part, pc, model],
        )
        updated += int(n or 0)

    db.commit()
    db.close()
    print("UPDATED rows", updated)
    return 0 if not missing else 1


if __name__ == "__main__":
    raise SystemExit(main())