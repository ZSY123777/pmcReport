# -*- coding: utf-8 -*-
"""BOM 细需求：把粗需求各制程端的数量按 BOM 真实用量向下展开（单层）。

数据口径（与 `budget/src/pages/pvaMrpShared/mrpRulesGuide.js` 一致）：

1. BOM 表按**制程阶段**平铺：`ProcessOrPcba` 就是制程参数里的「制程端/PCBA 料号」，
   取值可能是阶段名（Module / BOSA / CB / COC / OE …）或 PCBA 料号（504-2590）。
2. 一个阶段下有多颗 `ParentPn`（并行组件），子件互不重叠 → **单层展开**，不递归。
3. 用量取该制程端自己的**产出量**（`demand_qty`，已含良率），
   例如 Module 产 25930 个，就按 25930 × 真实用量算它的组件。
4. 阶段匹配顺序：`process_end_part` → `stage`。
   同一 BOM 阶段只允许被一个制程端占用（取需求量最大的那个），
   其余（OB/OE 共享 BOSA、Preform 分配节点）跳过并记 warning，避免重复放大。
5. 机种匹配：BOM `ModelName` 需含计划 `Customer` 的任一代号
   （`699&国际others` → `699` / `国际others`）；都对不上时退回该阶段全部 BOM 行。
"""

from __future__ import annotations

import datetime as _dt
import re
from collections import defaultdict
from dataclasses import dataclass
from typing import Dict, List, Optional, Set, Tuple

from .bom_rules import real_usage_qty
from .readers import BomLink, InputData

_CUSTOMER_SPLIT = re.compile(r"[&＋+,，/、]")


@dataclass
class FineDemandRow:
    project_code: str
    machine_model: str
    material_no: str
    parent_material_no: str
    level: int
    demand_qty: float
    requirement_date: _dt.date
    source_date: Optional[_dt.date]
    source_metric: str
    process_stage: str
    process_plant: str
    parent_qty: float
    parent_date: Optional[_dt.date]
    source_qty: float
    bom_version: str = ""
    top_pn: str = ""


def customer_tokens(customer: str) -> Set[str]:
    """`699&国际others` → {'699', '国际others'}；小写便于包含匹配。"""
    out: Set[str] = set()
    for part in _CUSTOMER_SPLIT.split(customer or ""):
        token = part.strip().lower()
        if token:
            out.add(token)
    return out


def _model_matches(model: str, tokens: Set[str]) -> bool:
    if not tokens:
        return True
    text = (model or "").lower()
    if not text:
        return False
    return any(t in text for t in tokens)


def _key(value: str) -> str:
    return (value or "").strip().upper()


def build_stage_index(data: InputData) -> Dict[Tuple[str, str], List[BomLink]]:
    """(project, 阶段键) → BOM 行；阶段键 = ProcessOrPcba 大写。"""
    index: Dict[Tuple[str, str], List[BomLink]] = defaultdict(list)
    for link in data.bom:
        key = _key(link.pcba_part_no)
        if not key:
            continue
        index[(link.project_code, key)].append(link)
    return index


def expand_from_rough_rows(
    rough_rows: list,
    data: InputData,
    *,
    warnings: Optional[List[str]] = None,
) -> List[FineDemandRow]:
    """粗需求各制程端 → BOM 细需求（单层，每阶段只展开一次）。"""
    warn = warnings if warnings is not None else []
    stage_index = build_stage_index(data)
    if not stage_index:
        warn.append("BOM 无数据（mrp_bom 与 BN_BomMaintain 均为空），BOM 细需求未展开")
        return []

    # 1) 候选：每个「制程端 × 成品需求日」一条
    candidates: List[dict] = []
    for r in rough_rows:
        if getattr(r, "kind", "") != "制程需求":
            continue
        qty = float(getattr(r, "demand_qty", 0) or 0)
        if qty <= 0:
            continue
        stage = (getattr(r, "stage", "") or "").strip()
        if not stage or stage == "成品需求":
            continue
        req_day = getattr(r, "demand_date", None)
        if not isinstance(req_day, _dt.date):
            continue
        candidates.append({
            "row": r,
            "project": r.project_code,
            "customer": (r.machine_model or "").strip(),
            "stage": stage,
            "part": (getattr(r, "process_end_part", "") or "").strip(),
            "seed_day": getattr(r, "source_date", None),
            "req_day": req_day,
            "qty": qty,
        })

    if not candidates:
        return []

    # 1.5) 该项目下「本身就是制程端/PCBA 料号」的料号集合：
    #      它们有自己的阶段，不能再从父阶段的 BOM 里展开一次（否则 504-2590 会被算两遍）
    own_stage_parts: Dict[str, Set[str]] = defaultdict(set)
    for c in candidates:
        if c["part"]:
            own_stage_parts[c["project"]].add(_key(c["part"]))

    # 2) 每个候选决定用哪个 BOM 阶段键：先 process_end_part，再 stage
    for c in candidates:
        project = c["project"]
        keys: List[str] = []
        part_key = _key(c["part"])
        if part_key and (project, part_key) in stage_index:
            keys.append(part_key)
        stage_key = _key(c["stage"])
        if stage_key and stage_key not in keys and (project, stage_key) in stage_index:
            keys.append(stage_key)
        c["bom_keys"] = keys

    # 3) 同一 BOM 阶段只保留需求量最大的制程端（避免 OB/OE/Preform 重复乘同一份 BOM）
    winner: Dict[tuple, dict] = {}
    skipped: Dict[tuple, List[str]] = defaultdict(list)
    for c in candidates:
        for k in c["bom_keys"]:
            slot_key = (c["project"], c["customer"], k, c["seed_day"])
            current = winner.get(slot_key)
            if current is None or c["qty"] > current["qty"]:
                if current is not None:
                    skipped[slot_key].append(
                        f"{current['stage']}/{current['part'] or '-'}"
                    )
                winner[slot_key] = c
            else:
                skipped[slot_key].append(f"{c['stage']}/{c['part'] or '-'}")

    # 4) 展开
    merged: Dict[tuple, FineDemandRow] = {}
    missing_stage: Dict[str, int] = defaultdict(int)

    for c in candidates:
        if not c["bom_keys"]:
            missing_stage[f"{c['stage']}/{c['part'] or '-'}"] += 1
            continue
        taken = False
        links: List[BomLink] = []
        for k in c["bom_keys"]:
            slot_key = (c["project"], c["customer"], k, c["seed_day"])
            if winner.get(slot_key) is not c:
                continue
            taken = True
            links.extend(stage_index.get((c["project"], k), []))
        if not taken or not links:
            continue

        tokens = customer_tokens(c["customer"])
        matched = [x for x in links if _model_matches(x.machine_model, tokens)]
        if not matched:
            warn.append(
                f"{c['project']}/{c['stage']} 客户 {c['customer'] or '（空）'}"
                f" 未匹配到 BOM 机种，按该阶段全部 BOM 行展开"
            )
            matched = links

        row = c["row"]
        base_qty = c["qty"]
        req_day = c["req_day"]
        own_parts = own_stage_parts.get(c["project"], set())
        for link in matched:
            # 子件自己就是制程端（有独立阶段）→ 由它自己的阶段展开，这里跳过
            if _key(link.bom_pn) in own_parts:
                continue
            base = real_usage_qty(link)
            if base <= 0:
                continue
            rate = link.scrap_rate or 0.0
            qty = base_qty * base * (1.0 + rate / 100.0)
            if qty <= 0:
                continue
            # 同一料号同一天跨多个 ParentPn 合并：需求就是「这颗料这天要多少」
            mkey = (
                c["project"],
                c["customer"],
                link.bom_pn,
                req_day,
                c["stage"],
            )
            existing = merged.get(mkey)
            if existing is None:
                merged[mkey] = FineDemandRow(
                    project_code=c["project"],
                    machine_model=c["customer"],
                    material_no=link.bom_pn,
                    parent_material_no=(link.parent_pn or "").strip(),
                    level=int(getattr(row, "level", 1) or 1) + 1,
                    demand_qty=qty,
                    requirement_date=req_day,
                    source_date=c["seed_day"],
                    source_metric=getattr(row, "source_metric", "") or "",
                    process_stage=c["stage"],
                    process_plant=getattr(row, "process_plant", "") or "",
                    parent_qty=base_qty,
                    parent_date=req_day,
                    source_qty=float(getattr(row, "source_qty", 0) or 0),
                    bom_version=link.bom_version or "",
                    top_pn=link.top_pn or "",
                )
            else:
                existing.demand_qty += qty

    # 5) 汇总提示（同一阶段被多个制程端共享时说明取了哪一个）
    for (project, customer, bom_key, seed_day), parts in sorted(
        skipped.items(), key=lambda x: str(x[0])
    ):
        chosen = winner.get((project, customer, bom_key, seed_day))
        if chosen is None or not parts:
            continue
        uniq = sorted(set(parts))
        warn.append(
            f"{project}/{customer} 阶段 {bom_key} 由 {chosen['stage']}/"
            f"{chosen['part'] or '-'} 展开（{seed_day}），"
            f"同阶段其余 {uniq} 不重复计算"
        )

    for stage, n in sorted(missing_stage.items()):
        warn.append(f"{stage} 在 BOM 中无对应阶段，{n} 个批次未展开细需求")
    return sorted(
        merged.values(),
        key=lambda r: (
            r.project_code,
            r.machine_model,
            r.level,
            r.process_stage,
            r.material_no,
            r.requirement_date,
        ),
    )