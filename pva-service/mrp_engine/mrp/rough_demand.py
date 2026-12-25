# -*- coding: utf-8 -*-
"""粗需求（先跑大框）：从计划输入按制程参数逐层倒推，不依赖 BOM、不做库存扣减。

口径（与业务确认的第一版）：
1. 成品需求（最原始，不除良率）：
   - 光学投产-DP：销售预测，来源指标保留计划里的实际名称（如「销售预测（5000）」）
   - 瓶颈分配-物料：瓶颈物料
   - 6+6 组合执行版：前 6 个月瓶颈物料，之后销售预测（实际指标名）
2. 制程每一层数量比例 1:1，但投入 = 父阶需求 × 厂别占比 ÷ 本行良率，四舍五入取整。
   良率按「本阶需求日」取制程参数表对应周的良率（非成品需求日）：
   如成品销售预测 12/2，COC 周期倒推需求日到 11/15，则 COC 用 11/15 所在计划周的良率。
3. 正周期：本阶需求日 = 下阶需求日 − 本阶周期周；同阶取最大周期。
4. 负周期（如 Preform 下级）：相对下阶再提前 = 本大制程正周期 − 负周期值（周，取整）；
   例：BOSA 正周期 2、Preform −1 → 合计相对 Module 提前 2−(−1)=3 周。
5. 厂别占比取计划输入「Module/Optics 投产厂别」；仅对 process_plant 能匹配上的行按占比折算。
   制程参数未在计划中维护厂别占比的制程端按 100%（1:1，只除良率），不在多个制程端之间均分。
   计划厂别与制程厂别完全对不上时，该阶各行均按 100% 并记警告。
"""

from __future__ import annotations

import datetime as _dt
import math
import os
import re
from collections import defaultdict
from dataclasses import dataclass, field
from typing import Any, Dict, Iterable, List, Optional, Tuple

from .config import DbConfig, PathConfig, RunConfig, parse_date
from .db import Database, as_decimal, as_text
from .readers import normalize_cycle_weeks

VERSION_DP = "光学投产-DP"
VERSION_BN = "瓶颈分配-物料"
VERSION_COMBO = "6+6 组合执行版"
VERSIONS = (VERSION_DP, VERSION_BN, VERSION_COMBO)

PLANT_METRIC_RE = re.compile(
    r"^(Module|Optics)\s*投产厂别\s*[（(]\s*([^)）]+?)\s*[)）]\s*$",
    re.IGNORECASE,
)
SALES_RE = re.compile(r"^销售预测\s*[（(]([^)）]+)[)）]\s*$")


@dataclass
class RoutingRow:
    project_code: str
    machine_model: str
    project_name: str
    pc: str
    row_ord: int
    main_process: str
    next_process: str
    process_end_part: str
    process_plant: str
    cycle_weeks: float
    yields: Dict[_dt.date, float] = field(default_factory=dict)

    @property
    def stage(self) -> str:
        return (self.main_process or self.process_end_part or "").strip()


@dataclass
class DemandRow:
    version: str
    project_code: str
    machine_model: str
    project_name: str
    pc: str
    level: int
    kind: str
    source_metric: str
    source_date: Optional[_dt.date]
    stage: str
    process_end_part: str
    process_plant: str
    cycle_weeks: float
    share: float
    yield_rate: float
    parent_qty: float
    demand_qty: float
    demand_date: Optional[_dt.date]
    note: str = ""
    parent_stage: str = ""
    source_qty: float = 0.0
    parent_date: Optional[_dt.date] = None


@dataclass
class RoughResult:
    rows: List[DemandRow] = field(default_factory=list)
    warnings: List[str] = field(default_factory=list)


# ---------------------------------------------------------------- 读取
def _latest_plan_file_id(db: Database) -> Optional[int]:
    return db.scalar(
        """
        SELECT TOP 1 FileId FROM dbo.mrp_production_plan
        WHERE SourceKind = ? AND FileId IS NOT NULL
        ORDER BY UploadTime DESC, FileId DESC
        """,
        ["mps_project_long"],
    )


def _latest_routing_batch(db: Database) -> Optional[str]:
    return db.scalar(
        """
        SELECT TOP 1 upload_batch FROM dbo.mrp_routing
        WHERE upload_batch IS NOT NULL
        ORDER BY updated_at DESC, upload_batch DESC
        """
    )


def _load_plan(db: Database, file_id: int, projects: List[str]) -> List[dict]:
    where = " WHERE SourceKind = ? AND FileId = ?"
    params: List[Any] = ["mps_project_long", file_id]
    if projects:
        where += " AND ProjectCode IN (%s)" % ",".join("?" for _ in projects)
        params.extend(projects)
    return db.query(
        """
        SELECT ProjectCode, SuiteSeq, Customer, ModelDpMrp, MajorModel, Pc, Metric,
               TimeLabel, BucketStart, PlanQty, ValueRaw
        FROM dbo.mrp_production_plan
        %s
        ORDER BY ProjectCode, BucketStart, Metric
        """ % where,
        params,
    )


def _load_routing(db: Database, batch: str, projects: List[str]) -> List[RoutingRow]:
    where = " WHERE upload_batch = ?"
    params: List[Any] = [batch]
    if projects:
        where += " AND project_code IN (%s)" % ",".join("?" for _ in projects)
        params.extend(projects)
    rows = db.query(
        """
        SELECT project_code, machine_model, project_name, pc, row_ord,
               main_process, prev_process, process_end_part, process_plant,
               cycle_weeks, bucket_start, yield_rate
        FROM dbo.mrp_routing
        %s
        ORDER BY project_code, row_ord, bucket_start
        """ % where,
        params,
    )
    grouped: Dict[tuple, RoutingRow] = {}
    for r in rows:
        day = _as_date(r.get("bucket_start"))
        key = (
            as_text(r.get("project_code")),
            int(r.get("row_ord") or 0),
            as_text(r.get("main_process")),
            as_text(r.get("process_end_part")),
            as_text(r.get("process_plant")),
        )
        row = grouped.get(key)
        if row is None:
            row = RoutingRow(
                project_code=key[0],
                machine_model=as_text(r.get("machine_model")),
                project_name=as_text(r.get("project_name")),
                pc=as_text(r.get("pc")),
                row_ord=key[1],
                main_process=key[2],
                next_process=as_text(r.get("prev_process")),
                process_end_part=key[3],
                process_plant=key[4],
                cycle_weeks=normalize_cycle_weeks(
                    float(as_decimal(r.get("cycle_weeks"), 0) or 0)
                ),
            )
            grouped[key] = row
        if day is not None:
            rate = as_decimal(r.get("yield_rate"))
            if rate is not None:
                row.yields[day] = float(rate)
    return list(grouped.values())


def _as_date(value: Any) -> Optional[_dt.date]:
    if isinstance(value, _dt.datetime):
        return value.date()
    if isinstance(value, _dt.date):
        return value
    return parse_date(str(value) if value is not None else None)


def _num(value: Any) -> Optional[float]:
    n = as_decimal(value)
    return None if n is None else float(n)


def _share_value(plan_qty: Any, value_raw: Any) -> Optional[float]:
    n = _num(plan_qty)
    if n is None:
        text = as_text(value_raw).replace("%", "").strip()
        if not text:
            return None
        try:
            n = float(text)
        except ValueError:
            return None
    if n > 1.0000001:
        n = n / 100.0
    return n


def _yield_value(rate: Optional[float]) -> float:
    if rate is None or rate <= 0:
        return 1.0
    return rate / 100.0 if rate > 1.0 else rate


def _round_qty(v: float) -> int:
    """正数四舍五入。"""
    if not math.isfinite(v):
        return 0
    return int(math.floor(v + 0.5))


def _fmt_day(day: Optional[_dt.date]) -> str:
    return day.isoformat() if day else ""


# ---------------------------------------------------------------- 计划取值
# 分区 = 项目 × 套序 × 客户（机种）；粗需求按客户拆开算，再挂 BOM 细需求。
PlanPartition = Tuple[str, int, str]


def _plan_partition(r: dict) -> Optional[PlanPartition]:
    code = as_text(r.get("ProjectCode"))
    if not code:
        return None
    suite = int(r.get("SuiteSeq") or 0)
    cust = as_text(r.get("Customer")) or as_text(r.get("ModelDpMrp")) or ""
    return (code, suite, cust)


class PlanView:
    def __init__(self, rows: List[dict]):
        self.rows = rows
        self._meta: Dict[PlanPartition, dict] = {}
        self._qty: Dict[Tuple[PlanPartition, _dt.date, str], float] = defaultdict(float)
        self._seed_days: Dict[PlanPartition, set] = defaultdict(set)
        self._shares: Dict[Tuple[PlanPartition, str, _dt.date], Dict[str, float]] = {}
        for r in rows:
            pkey = _plan_partition(r)
            if pkey is None:
                continue
            self._meta.setdefault(pkey, {
                "project_code": pkey[0],
                "suite_seq": pkey[1],
                "customer": pkey[2],
                "machine_model": pkey[2] or as_text(r.get("ModelDpMrp")),
                "project_name": as_text(r.get("MajorModel")),
                "pc": as_text(r.get("Pc")),
            })
            day = _as_date(r.get("BucketStart"))
            if day is None:
                continue
            self._seed_days[pkey].add(day)
            metric = as_text(r.get("Metric"))
            n = _num(r.get("PlanQty"))
            if n is None:
                n = _num(r.get("ValueRaw")) or 0.0
            self._qty[(pkey, day, metric)] += n
            m = PLANT_METRIC_RE.match(metric)
            if m:
                category = m.group(1).lower()
                plant = m.group(2).strip()
                value = _share_value(r.get("PlanQty"), r.get("ValueRaw"))
                if value is not None:
                    key = (pkey, category, day)
                    bucket = self._shares.setdefault(key, {})
                    bucket[plant] = max(value, bucket.get(plant, 0.0))

    def partitions(self) -> List[PlanPartition]:
        return sorted(self._meta.keys())

    def project_codes(self) -> List[str]:
        return sorted({k[0] for k in self._meta})

    def meta(self, pkey: PlanPartition) -> dict:
        return self._meta.get(pkey, {})

    def _qty_match(self, pkey: PlanPartition, predicate, day: _dt.date) -> Tuple[float, str]:
        total = 0.0
        metrics: List[str] = []
        for (pk, d, metric), value in self._qty.items():
            if pk != pkey or d != day:
                continue
            if predicate(metric):
                total += value
                if metric not in metrics:
                    metrics.append(metric)
        return total, " / ".join(metrics)

    def seed_qty(self, version: str, pkey: PlanPartition, day: _dt.date,
                 split_date: _dt.date) -> Tuple[float, str]:
        is_sales = lambda m: bool(SALES_RE.match(m))
        is_bn = lambda m: m.strip() == "瓶颈物料"
        if version == VERSION_DP:
            qty, metric = self._qty_match(pkey, is_sales, day)
            return qty, metric or "销售预测"
        if version == VERSION_BN:
            return self._qty_match(pkey, is_bn, day)
        if day < split_date:
            return self._qty_match(pkey, is_bn, day)
        qty, metric = self._qty_match(pkey, is_sales, day)
        return qty, metric or "销售预测"

    def seed_dates(self, pkey: PlanPartition) -> List[_dt.date]:
        return sorted(self._seed_days.get(pkey, set()))

    def shares(self, pkey: PlanPartition, day: _dt.date, category: str) -> Dict[str, float]:
        return dict(self._shares.get((pkey, category.lower(), day), {}))

    def shares_nearest(self, pkey: PlanPartition, day: _dt.date,
                       category: str) -> Tuple[Dict[str, float], Optional[_dt.date]]:
        """先取当日占比；当天没有则取最近有维护的日期，避免跨周倒推后整阶变 0。"""
        exact = self.shares(pkey, day, category)
        if exact:
            return exact, day
        cat = category.lower()
        candidates = [
            d for (pk, c, d), values in self._shares.items()
            if pk == pkey and c == cat and values
        ]
        if not candidates:
            return {}, None
        nearest = min(candidates, key=lambda d: (abs((d - day).days), d))
        return self.shares(pkey, nearest, category), nearest


# ---------------------------------------------------------------- 制程结构
def _stage_rows(routing: List[RoutingRow]) -> Dict[str, Dict[str, List[RoutingRow]]]:
    by_project: Dict[str, List[RoutingRow]] = defaultdict(list)
    for r in routing:
        by_project[r.project_code].append(r)
    out: Dict[str, Dict[str, List[RoutingRow]]] = {}
    for project, rows in by_project.items():
        stages: Dict[str, List[RoutingRow]] = defaultdict(list)
        for r in rows:
            if r.stage:
                stages[r.stage].append(r)
        out[project] = dict(stages)
    return out


def _stage_cycle(rows: List[RoutingRow]) -> float:
    positive = [r.cycle_weeks for r in rows if r.cycle_weeks > 0]
    if positive:
        return max(positive)
    negative = [r.cycle_weeks for r in rows if r.cycle_weeks < 0]
    return max(negative) if negative else 0.0


def _stage_positive_cycle_weeks(rows: List[RoutingRow]) -> int:
    """大制程对外正周期（周，取整）；负周期行不参与。"""
    positive = [r.cycle_weeks for r in rows if r.cycle_weeks > 0]
    if not positive:
        return 0
    return int(round(max(positive)))


def _negative_row_offset_weeks(stage_rows: List[RoutingRow], row: RoutingRow) -> int:
    """相对下阶需求日再提前的总周数 = 大制程正周期 − 本行负周期。"""
    base = _stage_positive_cycle_weeks(stage_rows)
    return int(round(base - row.cycle_weeks))


def _stage_levels(next_map: Dict[str, set]) -> Dict[str, int]:
    """按到末端的距离定层：Module=1，BOSA=2，CB=3，COC/PCBA 同为 4。"""
    levels: Dict[str, int] = {}

    def depth(stage: str, visiting: set) -> int:
        if stage in levels:
            return levels[stage]
        if stage in visiting:
            return 1
        visiting.add(stage)
        nxts = next_map.get(stage, set())
        level = 1 if not nxts else 1 + max(depth(n, visiting) for n in nxts)
        visiting.discard(stage)
        levels[stage] = level
        return level

    for stage in next_map:
        depth(stage, set())
    return levels


def _stage_graph(stages: Dict[str, List[RoutingRow]]) -> Tuple[Dict[str, set], List[str]]:
    """stage → 下阶集合；以及没有下阶的末端 stage。"""
    next_map: Dict[str, set] = {s: set() for s in stages}
    referenced = set()
    for stage, rows in stages.items():
        for r in rows:
            nxt = (r.next_process or "").strip()
            if nxt:
                next_map.setdefault(stage, set()).add(nxt)
                referenced.add(nxt)
                next_map.setdefault(nxt, set())
    terminals = [s for s, nxts in next_map.items() if not nxts]
    if not terminals:
        # 有环时兜底：取没被当上阶引用的 stage
        terminals = [s for s in next_map if s not in referenced] or list(next_map)[:1]
    return next_map, terminals


def _shift_period(day: _dt.date, periods: List[_dt.date], offset: int) -> _dt.date:
    """按计划周序列平移：27/1/1 上一个周期是 26/12/22（不是减 7 天）。

    倒推出的日期可能已经落到计划期第一周之前，此时仍要保留“第几周”的相对位置，
    下一阶才能继续往前，而不是每次都被吸附回第一周。
    """
    if not periods or not offset:
        return day
    first, last = periods[0], periods[-1]
    first_step = 7 if len(periods) == 1 else max(1, (periods[1] - first).days)
    last_step = 7 if len(periods) == 1 else max(1, (last - periods[-2]).days)

    if day < first:
        idx = -int(math.ceil((first - day).days / first_step))
    elif day > last:
        idx = len(periods) - 1 + int(math.ceil((day - last).days / last_step))
    else:
        idx = 0
        for i, period in enumerate(periods):
            if period <= day:
                idx = i
            else:
                break

    target = idx + int(offset)
    if 0 <= target < len(periods):
        return periods[target]
    if target < 0:
        return first - _dt.timedelta(days=first_step * (-target))
    return last + _dt.timedelta(
        days=last_step * (target - len(periods) + 1)
    )


def _stage_dates(stages: Dict[str, List[RoutingRow]], seed_day: _dt.date,
                 periods: List[_dt.date], warnings: List[str],
                 project: str) -> Dict[str, _dt.date]:
    next_map, terminals = _stage_graph(stages)
    dates: Dict[str, _dt.date] = {}
    for s in terminals:
        dates[s] = _shift_period(
            seed_day, periods, -int(round(_stage_cycle(stages.get(s, []))))
        )
    guard = 0
    while len(dates) < len(next_map) and guard < len(next_map) + 2:
        guard += 1
        changed = False
        for stage, nxts in next_map.items():
            if stage in dates or not nxts:
                continue
            known = [dates[n] for n in nxts if n in dates]
            if not known:
                continue
            downstream_day = max(known)
            dates[stage] = _shift_period(
                downstream_day, periods,
                -int(round(_stage_cycle(stages.get(stage, []))))
            )
            changed = True
        if not changed:
            break
    for stage in next_map:
        if stage not in dates:
            warnings.append(f"{project} 制程 {stage} 未接入主链，按成品日期兜底")
            dates[stage] = seed_day
    return dates


def _yield_bucket_day(day: _dt.date, periods: List[_dt.date]) -> _dt.date:
    """本阶需求日落在哪一计划周，良率就对齐该周 bucket_start（与 routing 日期列一致）。"""
    if not periods:
        return day
    if day in periods:
        return day
    first, last = periods[0], periods[-1]
    if day <= first:
        return first
    if day >= last:
        return last
    bucket = first
    for period in periods:
        if period <= day:
            bucket = period
        else:
            break
    return bucket


def _yield_for(
    row: RoutingRow,
    demand_day: _dt.date,
    warnings: List[str],
    project: str,
    periods: Optional[List[_dt.date]] = None,
) -> float:
    """按本阶需求日 demand_day 取良率，不用成品 source_date。"""
    lookup = _yield_bucket_day(demand_day, periods or [])
    for key in (lookup, demand_day):
        if key in row.yields:
            return _yield_value(row.yields[key])
    if row.yields:
        nearest = min(row.yields, key=lambda d: (abs((d - lookup).days), d))
        return _yield_value(row.yields[nearest])
    warnings.append(
        f"{project}/{row.process_end_part} 需求日 {demand_day} 无良率，按 100%"
    )
    return 1.0


def _share_for(plan: PlanView, pkey: PlanPartition, project: str, day: _dt.date,
               stage: str, stage_rows: List[RoutingRow],
               warnings: List[str]) -> Dict[int, float]:
    category = "Module" if stage.strip().lower() == "module" else "Optics"
    planned, used_day = plan.shares_nearest(pkey, day, category)
    planned = {p: v for p, v in planned.items() if v > 0}
    if not planned:
        return {id(r): 1.0 for r in stage_rows}

    routing_plants = {(r.process_plant or "").strip() for r in stage_rows}
    if not any(planned.get(p, 0) > 0 for p in routing_plants if p):
        warnings.append(
            f"{project}/{stage} 计划厂别 {list(planned)} 与制程厂别 "
            f"{sorted(routing_plants)} 无交集，各行按 100% 展开"
        )
        return {id(r): 1.0 for r in stage_rows}

    result: Dict[int, float] = {}
    unmatched_plants: List[str] = []
    for r in stage_rows:
        plant = (r.process_plant or "").strip()
        if plant and plant in planned:
            result[id(r)] = planned[plant]
        else:
            result[id(r)] = 1.0
            if plant:
                unmatched_plants.append(plant)
    if unmatched_plants:
        warnings.append(
            f"{project}/{stage} 制程厂别 {sorted(set(unmatched_plants))} "
            f"未在计划厂别 {list(planned)} 中维护占比，按 100%"
        )
    represented = {p for p in planned if any((r.process_plant or "").strip() == p for r in stage_rows)}
    missing = [p for p in planned if p not in represented]
    if missing:
        warnings.append(
            f"{project}/{stage} 计划厂别 {missing} 无对应制程行，该部分需求未展开"
        )
    total = sum(planned.values())
    if abs(total - 1.0) > 1e-6:
        warnings.append(f"{project}/{stage} 计划厂别占比合计 {total:.4f}，不等于 100%")
    return result


def calculate(db: Database, cfg: RunConfig, version: str,
              split_date: Optional[_dt.date] = None) -> RoughResult:
    result = RoughResult()
    file_id = _latest_plan_file_id(db)
    batch = _latest_routing_batch(db)
    if not file_id:
        result.warnings.append("没有计划输入（mps_project_long）数据")
        return result
    if not batch:
        result.warnings.append("没有制程参数（mrp_routing）数据")
        return result

    plan = PlanView(_load_plan(db, int(file_id), cfg.project_scope))
    routing = _load_routing(db, str(batch), cfg.project_scope)
    stages_by_project = _stage_rows(routing)
    split = split_date or cfg.combo_split_date

    for pkey in plan.partitions():
        project = pkey[0]
        meta = plan.meta(pkey)
        customer = meta.get("customer") or meta.get("machine_model") or ""
        stages = stages_by_project.get(project, {})
        if not stages:
            result.warnings.append(f"{project} 无制程参数")
            continue

        periods = plan.seed_dates(pkey)
        for seed_day in periods:
            base_qty, metric_label = plan.seed_qty(version, pkey, seed_day, split)
            if base_qty <= 0:
                continue

            result.rows.append(DemandRow(
                version=version,
                project_code=project,
                machine_model=customer,
                project_name=meta.get("project_name", ""),
                pc=meta.get("pc", ""),
                level=0,
                kind="成品需求",
                source_metric=metric_label,
                source_date=seed_day,
                stage="成品需求",
                process_end_part="",
                process_plant="",
                cycle_weeks=0,
                share=1,
                yield_rate=1,
                parent_qty=base_qty,
                demand_qty=base_qty,
                demand_date=seed_day,
                source_qty=base_qty,
            ))

            dates = _stage_dates(stages, seed_day, periods, result.warnings, project)
            next_map, terminals = _stage_graph(stages)
            stage_levels = _stage_levels(next_map)
            # 从末端（Module）往上游算
            stage_order: List[str] = []
            seen = set()

            def visit(stage: str) -> None:
                if stage in seen:
                    return
                seen.add(stage)
                for nxt in sorted(next_map.get(stage, set())):
                    visit(nxt)
                stage_order.append(stage)

            # visit 先走到末端再回退，得到「下游→上游」
            for s in sorted(next_map):
                visit(s)
            stage_order = stage_order

            downstream_total: Dict[str, float] = {}
            for stage in stage_order:
                rows = stages.get(stage, [])
                nxts = next_map.get(stage, set())
                if not rows:
                    # 缺制程行时数量透传
                    downstream_total[stage] = sum(
                        downstream_total.get(n, 0.0) for n in nxts
                    ) or base_qty
                    result.warnings.append(f"{project}/{stage} 缺制程行，数量按透传")
                    continue

                if not nxts:
                    parent_total = base_qty
                else:
                    parent_total = sum(downstream_total.get(n, 0.0) for n in nxts)
                if parent_total <= 0:
                    downstream_total[stage] = 0.0
                    continue

                stage_day = dates.get(stage, seed_day)
                # 厂别占比看「下阶需求日」（Module 看成品需求日）
                downstream_days = [dates[n] for n in nxts if n in dates]
                share_day = max(downstream_days) if downstream_days else seed_day
                shares = _share_for(
                    plan, pkey, project, share_day, stage, rows, result.warnings
                )

                stage_rows_out: List[DemandRow] = []
                for r in rows:
                    share = shares.get(id(r), 1.0)
                    if r.cycle_weeks < 0:
                        back = _negative_row_offset_weeks(rows, r)
                        demand_day = _shift_period(share_day, periods, -back)
                    else:
                        demand_day = stage_day
                    if r.cycle_weeks < 0:
                        # Preform 下级属于当前大制程，直接来源显示为 BOSA/CB
                        row_parent_stage = stage
                        row_parent_date = stage_day
                    else:
                        row_parent_stage = (
                            "成品需求" if not nxts else " / ".join(sorted(nxts))
                        )
                        row_parent_date = share_day
                    if share <= 0:
                        stage_rows_out.append(DemandRow(
                            version=version,
                            project_code=project,
                            machine_model=customer,
                            project_name=meta.get("project_name", ""),
                            pc=meta.get("pc", ""),
                            level=1,
                            kind="制程需求",
                            source_metric=metric_label,
                            source_date=seed_day,
                            stage=stage,
                            process_end_part=r.process_end_part,
                            process_plant=r.process_plant,
                            cycle_weeks=r.cycle_weeks,
                            share=0,
                            yield_rate=0,
                            parent_qty=parent_total,
                            demand_qty=0,
                            demand_date=demand_day,
                            note="计划厂别占比 0/无对应制程厂别",
                            parent_stage=row_parent_stage,
                            source_qty=base_qty,
                            parent_date=row_parent_date,
                        ))
                        continue
                    rate = _yield_for(
                        r, demand_day, result.warnings, project, periods
                    )
                    qty = _round_qty(parent_total * share / rate)
                    if qty <= 0:
                        continue
                    stage_rows_out.append(DemandRow(
                        version=version,
                        project_code=project,
                        machine_model=customer,
                        project_name=meta.get("project_name", ""),
                        pc=meta.get("pc", ""),
                        level=1,
                        kind="制程需求",
                        source_metric=metric_label,
                        source_date=seed_day,
                        stage=stage,
                        process_end_part=r.process_end_part,
                        process_plant=r.process_plant,
                        cycle_weeks=r.cycle_weeks,
                        share=share,
                        yield_rate=rate,
                        parent_qty=parent_total,
                        demand_qty=qty,
                        demand_date=demand_day,
                        note="负周期" if r.cycle_weeks < 0 else "",
                        parent_stage=row_parent_stage,
                        source_qty=base_qty,
                        parent_date=row_parent_date,
                    ))
                for row in stage_rows_out:
                    row.level = stage_levels.get(stage, 1)
                result.rows.extend(stage_rows_out)
                active_shares = [
                    shares.get(id(r), 1.0)
                    for r in rows
                    if shares.get(id(r), 0) > 0
                ]
                stage_qty_sum = sum(x.demand_qty for x in stage_rows_out)
                # 多制程端并行且各行均为 100% 时，上游父阶仍 1:1，不把多行数量相加
                if (
                    len(active_shares) > 1
                    and all(s >= 1.0 - 1e-9 for s in active_shares)
                ):
                    downstream_total[stage] = parent_total
                else:
                    downstream_total[stage] = stage_qty_sum

    return result


# ---------------------------------------------------------------- 输出
def write_workbook(path: str, by_version: Dict[str, RoughResult]) -> None:
    from openpyxl import Workbook
    from openpyxl.styles import Alignment, Font, PatternFill

    wb = Workbook()
    wb.remove(wb.active)
    headers = [
        "版本", "项目代码", "机种", "项目名称", "PC", "层级", "类型",
        "来源指标", "成品需求日", "大制程", "制程端/PCBA料号", "厂别",
        "周期(周)", "厂别占比", "良率", "父阶需求", "本阶需求", "需求日期", "备注",
    ]
    for version in VERSIONS:
        if version not in by_version:
            continue
        ws = wb.create_sheet(version[:31])
        ws.append(headers)
        for c in ws[1]:
            c.font = Font(bold=True, color="FFFFFF")
            c.fill = PatternFill("solid", fgColor="4A6B8F")
            c.alignment = Alignment(horizontal="center", vertical="center")
        result = by_version[version]
        for r in result.rows:
            ws.append([
                r.version, r.project_code, r.machine_model, r.project_name, r.pc,
                r.level, r.kind, r.source_metric, r.source_date, r.stage,
                r.process_end_part, r.process_plant, r.cycle_weeks,
                r.share, r.yield_rate, r.parent_qty, r.demand_qty,
                r.demand_date, r.note,
            ])
        ws.freeze_panes = "A2"
        widths = [16, 12, 24, 28, 10, 6, 10, 20, 12, 10, 24, 8, 8, 10, 8, 12, 12, 12, 10]
        for i, w in enumerate(widths, start=1):
            ws.column_dimensions[chr(64 + i)].width = w
    wb.save(path)


def run_rough_demand(db_cfg: Optional[DbConfig] = None,
                     paths: Optional[PathConfig] = None,
                     versions: Optional[Iterable[str]] = None,
                     projects: Optional[List[str]] = None,
                     output: str = "",
                     split_date: Optional[_dt.date] = None) -> dict:
    """导出粗需求。正式口径为单次 MRP 运算选中的一个版本；
    只有显式传 versions=VERSIONS 时才做三版本开发对照。
    """
    db_cfg = db_cfg or DbConfig.from_env()
    paths = paths or PathConfig()
    paths.ensure()
    if versions is None:
        versions = (VERSION_COMBO,)
    by_version: Dict[str, RoughResult] = {}
    with Database(db_cfg) as db:
        for version in versions:
            cfg = RunConfig(
                calc_version=version,
                project_scope=list(projects or []),
            )
            by_version[version] = calculate(db, cfg, version, split_date)

    if not output:
        stamp = _dt.datetime.now().strftime("%Y%m%d_%H%M%S")
        output = os.path.join(paths.output_dir, f"粗需求_{stamp}.xlsx")
    os.makedirs(os.path.dirname(os.path.abspath(output)), exist_ok=True)
    write_workbook(output, by_version)

    summary = {}
    warnings: List[str] = []
    seen_warn = set()
    for version, result in by_version.items():
        summary[version] = len(result.rows)
        for w in result.warnings:
            if w not in seen_warn:
                seen_warn.add(w)
                warnings.append(w)
    return {
        "ok": True,
        "output": output,
        "rows": summary,
        "warnings": warnings[:30],
        "warningCount": len(warnings),
    }