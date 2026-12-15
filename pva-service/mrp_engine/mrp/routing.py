# -*- coding: utf-8 -*-
"""制程周期级联 + 按日良率 —— 规划书 5.2「制程周期级联」。

规则（逐条对应规划书）：

1. 起始节点：`prev_process` 为空的行是最上阶制程，作为整条链的起点。
2. 正向推进：上阶投产日 + 上阶制程周期 = 上阶产出可用日 = 下阶投产日。
3. 负周期提前：周期为负时该制程端须先于父阶开工，需求日 = 父阶投产日 + 周期。
4. 同阶取最大：同一大制程下多个制程端并行生产，阶段周期取组内最大值，不逐行累加。
5. 良率：按 `yield_date` 取当日值折算投入数量（投入 = 需求 ÷ 良率），未维护按 100%。

实现方式：对每个项目求「各制程端相对最上阶投产周的偏移周数」
`offset_weeks(process)`，然后
    物料需求周 = 投产周 + offset_weeks(该物料所在制程)
offset 的求解用迭代松弛（允许负权），迭代次数上限防环。
"""

from __future__ import annotations

import datetime as _dt
from collections import defaultdict
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

from .readers import RoutingRow


@dataclass
class RoutingChain:
    """一个项目的制程网络。"""

    project_code: str
    # 制程名 → 相对最上阶投产周的偏移（周）。负值表示提前。
    offsets: Dict[str, float] = field(default_factory=dict)
    # 制程名 → 该阶段的周期（周，同阶取最大）
    stage_cycle: Dict[str, float] = field(default_factory=dict)
    # 制程名 → 该阶段涉及的制程端
    stage_parts: Dict[str, List[str]] = field(default_factory=dict)
    # 最上阶制程名
    roots: List[str] = field(default_factory=list)
    # 未接线（上阶制程在本项目里找不到）的制程端，供例外信息使用
    orphans: List[str] = field(default_factory=list)

    def offset_of(self, process: str) -> Optional[float]:
        if not process:
            return 0.0 if not self.offsets else None
        return self.offsets.get(process)

    def cycle_of(self, process: str) -> float:
        return self.stage_cycle.get(process, 0.0)


class RoutingBook:
    """全部项目的制程网络 + 良率表。"""

    def __init__(self, rows: List[RoutingRow], yield_map: Optional[Dict[tuple, float]] = None):
        self.rows = rows
        self.yield_map = yield_map or {}
        self.chains: Dict[str, RoutingChain] = {}
        for project in {r.project_code for r in rows}:
            self.chains[project] = _build_chain(project, [r for r in rows if r.project_code == project])

    def chain(self, project_code: str) -> Optional[RoutingChain]:
        return self.chains.get(project_code)

    def offset_weeks(self, project_code: str, process: str) -> float:
        chain = self.chains.get(project_code)
        if chain is None:
            return 0.0
        value = chain.offset_of(process)
        return 0.0 if value is None else float(value)

    def stage_cycle(self, project_code: str, process: str) -> float:
        chain = self.chains.get(project_code)
        if chain is None:
            return 0.0
        return chain.cycle_of(process)

    def yield_rate(self, project_code: str, day: _dt.date) -> float:
        """未维护良率的日期按 100% 处理。"""
        value = self.yield_map.get((project_code, day))
        if value is None:
            return 100.0
        try:
            rate = float(value)
        except (TypeError, ValueError):
            return 100.0
        if rate <= 0:
            return 100.0
        # 源表可能存 0.6 也可能存 60，统一到百分数
        return rate * 100.0 if rate <= 1.0 else rate

    def invest_qty(self, project_code: str, day: _dt.date, demand: float) -> float:
        """投入 = 需求 ÷ 良率。"""
        rate = self.yield_rate(project_code, day)
        if rate <= 0:
            return demand
        return demand / (rate / 100.0)


def build_book(routing_rows: List[RoutingRow],
               yield_rows: Optional[List[Tuple[str, _dt.date, float]]] = None) -> RoutingBook:
    yield_map: Dict[tuple, float] = {}
    for project, day, rate in (yield_rows or []):
        if not project or not isinstance(day, _dt.date):
            continue
        yield_map[(project, day)] = rate
    return RoutingBook(routing_rows, yield_map)


# ---------------------------------------------------------------- 内部
def _build_chain(project_code: str, rows: List[RoutingRow]) -> RoutingChain:
    chain = RoutingChain(project_code=project_code)

    # 1) 同一大制程下多个制程端并行 → 阶段周期取组内最大值（只累加各阶段一次）
    by_stage: Dict[str, List[RoutingRow]] = defaultdict(list)
    for row in rows:
        stage = row.main_process or row.process_end_part
        by_stage[stage].append(row)

    for stage, group in by_stage.items():
        # 阶段周期 = 组内正向周期的最大值；全为负时取绝对值最小的负值
        cycles = [r.cycle_weeks for r in group if r.cycle_weeks is not None]
        positive = [c for c in cycles if c > 0]
        chain.stage_cycle[stage] = max(positive) if positive else (max(cycles) if cycles else 0.0)
        chain.stage_parts[stage] = [r.process_end_part for r in group if r.process_end_part]

    # 2) 建边：prev_process → stage，权重 = 该阶段的周期
    #    上阶产出即下阶投产，所以子阶段起点 = 父阶段起点 + 父阶段周期
    parents: Dict[str, set] = defaultdict(set)
    stages = set(by_stage.keys())
    for row in rows:
        prev = (row.prev_process or "").strip()
        stage = row.main_process or row.process_end_part
        if not prev:
            if stage not in chain.roots:
                chain.roots.append(stage)
            continue
        if prev not in stages:
            chain.orphans.append("%s(上阶 %s 不存在)" % (stage, prev))
            continue
        parents[stage].add(prev)

    if not chain.roots:
        # 没有明确起点时，用「没有任何上阶」的候选兜底
        linked = {s for s, ps in parents.items() if ps}
        candidates = sorted(stages - linked)
        chain.roots = candidates[:1]

    # 3) 正向累计（规划书 5.2 规则 2「下阶投产日 = 上阶投产日 + 上阶制程周期」）
    #
    #    制程表描述的是**从链起点向成品推进**的时序，最上阶（prev_process 为空）
    #    是时间上最早的一环，Module 等成品位于链末端：
    #
    #        2027/1/1 最上阶投产(周期 7) → 2/19 CB 投产(周期 12) → 5/14 BOSA → Module 出货
    #
    #    因此子阶段的偏移 = 父阶段偏移 + **父阶段的周期**（父产出即可用）。
    #    负周期的制程端单独处理（规则 3）：需求日 = 父阶投产日 + 自身周期，
    #    例如 Preform 周期 -7 周 → 落在父阶投产日之前 7 周。
    #
    #    offsets 是「相对链起点」的绝对偏移，供 expander 换算成相对成品的位移。
    offsets: Dict[str, float] = {root: 0.0 for root in chain.roots}
    for _ in range(max(1, len(stages) * 2)):
        changed = False
        for stage in stages:
            ps = parents.get(stage)
            if not ps:
                continue
            # 该阶段自身周期是负值时，按规则 3 提前于父阶
            own_cycle = chain.stage_cycle.get(stage, 0.0)
            if own_cycle < 0:
                delta_self = own_cycle
                use_parent_cycle = False
            else:
                delta_self = 0.0
                use_parent_cycle = True
            # 一个阶段有多个上阶时取**最晚**可用点，避免过早开工压库存
            best: Optional[float] = None
            for parent in ps:
                if parent not in offsets:
                    continue
                if use_parent_cycle:
                    candidate = offsets[parent] + chain.stage_cycle.get(parent, 0.0)
                else:
                    candidate = offsets[parent] + delta_self
                if best is None or candidate > best:
                    best = candidate
            if best is None:
                continue
            if stage not in offsets or abs(best - offsets[stage]) > 1e-9:
                offsets[stage] = best
                changed = True
        if not changed:
            break

    # 4) 负周期制程端：单独立点（按制程端料号可查），需求日 = 父阶投产日 + 周期
    for row in rows:
        if row.cycle_weeks is None or row.cycle_weeks >= 0:
            continue
        part = row.process_end_part or row.main_process
        prev = (row.prev_process or "").strip()
        if not part:
            continue
        base = offsets.get(prev, 0.0) if prev else 0.0
        offsets[part] = base + row.cycle_weeks

    # 5) 制程端名 → 与所属阶段同偏移，方便按料号查
    for stage, parts in chain.stage_parts.items():
        if stage in offsets:
            for part in parts:
                offsets.setdefault(part, offsets[stage])

    chain.offsets = offsets
    return chain


# ---------------------------------------------------------------- 周次换算
def shift_week(week: _dt.date, offset_weeks: float) -> _dt.date:
    """把投产周按偏移周数换算成需求周（四舍五入到整周，并归到周一）。"""
    if not offset_weeks:
        return week
    weeks = int(round(float(offset_weeks)))
    return week + _dt.timedelta(weeks=weeks)


def shift_days(week: _dt.date, offset_weeks: float) -> _dt.date:
    """保留小数周期时的按天换算（供 requirement_date 用）。"""
    return week + _dt.timedelta(days=int(round(float(offset_weeks) * 7)))
