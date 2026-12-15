# -*- coding: utf-8 -*-
"""BOM 展开与毛需求 —— 规划书 5.2「BOM 展开与毛需求计算」。

   毛需求 = 投产数量 × Qty-BOM ×（1 + 报废率）
   low_level_code = MIN(该物料作为 BOM料号 出现时的展开层级)

按低层码自 0 层成品逐层向下展开；同一物料多层出现时取最浅层级，
保证下层展开前上层需求已全部计算完毕。替代组内按优先级升序择优（前期不做自动配比扣减）。
"""

from __future__ import annotations

import datetime as _dt
from collections import defaultdict
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

from .config import RunConfig
from .readers import BomLink, InputData
from .routing import RoutingBook, shift_days, shift_week


@dataclass
class DemandNode:
    """一条需求明细（对应 mrp_demand 一行）。"""

    material_no: str
    week_start: _dt.date
    level: int
    demand_qty: float
    demand_type: str                  # 独立需求 / 相关需求
    project_code: str = ""
    parent_material_no: str = ""
    bom_version: str = ""
    requirement_date: Optional[_dt.date] = None
    source_plan_id: Optional[str] = None

    def key(self) -> tuple:
        return (self.material_no, self.week_start, self.level, self.demand_type,
                self.parent_material_no)


@dataclass
class ExpansionResult:
    demands: List[DemandNode] = field(default_factory=list)
    # 有需求但 BOM 缺失的成品（例外信息：缺BOM）
    missing_bom: List[Tuple[str, str, float]] = field(default_factory=list)   # (project, pn, qty)
    # 展开时被替代组规则跳过的料号
    alt_skipped: Dict[str, List[str]] = field(default_factory=dict)


class Expander:
    def __init__(self, data: InputData, book: RoutingBook, cfg: RunConfig):
        self.data = data
        self.book = book
        self.cfg = cfg
        # 项目 + 制程端 → 制程名（用于按料号找它所属的制程）
        self.part_process: Dict[tuple, str] = {}
        for row in data.routing:
            part = (row.process_end_part or "").strip()
            if not part:
                continue
            self.part_process[(row.project_code, part)] = row.main_process or part
        # 替代组被跳过的料号：alt_group -> [料号]
        self.alt_skipped: Dict[str, List[str]] = {}

    # ------------------------------------------------------------ 主入口
    def expand(self) -> ExpansionResult:
        result = ExpansionResult()

        # 1) 独立需求：投产计划 Plan Input × 成品
        seed: Dict[tuple, float] = defaultdict(float)
        seed_meta: Dict[tuple, dict] = {}
        for plan in self.data.plans:
            project = plan.project_code
            root = self.data.root_pn.get(project)
            if not root:
                # 该项目没有 BOM → 记为缺 BOM 例外，不阻断其它项目
                result.missing_bom.append((project, plan.project_name or project, plan.plan_qty))
                continue
            # 投产计划填的就是**成品**的投产周，因此根件偏移固定为 0；
            # 上游各阶由 _relative_offset 逐层往前推（负值 = 提前）。
            offset = 0.0
            week = shift_week(plan.week_start, offset)
            key = (project, root, week)
            seed[key] += plan.plan_qty
            seed_meta.setdefault(key, {
                "plan": plan,
                "requirement_date": plan.week_start,
            })

        # 2) 写入 0 层独立需求
        frontier: Dict[tuple, List[DemandNode]] = defaultdict(list)
        for (project, pn, week), qty in seed.items():
            meta = seed_meta.get((project, pn, week), {})
            plan = meta.get("plan")
            node = DemandNode(
                material_no=pn,
                week_start=week,
                level=0,
                demand_qty=qty,
                demand_type="独立需求",
                project_code=project,
                requirement_date=meta.get("requirement_date"),
                source_plan_id=getattr(plan, "id", None),
            )
            result.demands.append(node)
            frontier[0].append(node)

        # 3) 按层级向下展开（层序 BFS，天然满足低层码顺序）
        level = 0
        guard = 0
        while frontier.get(level) and guard < 40:
            guard += 1
            next_nodes: List[DemandNode] = []
            for node in frontier[level]:
                children = self._children_of(node.project_code, node.material_no)
                if not children:
                    continue
                for link, child_qty in children:
                    week = node.week_start
                    # 子件相对父件提前（父件投产前子件必须到料）
                    offset = self._relative_offset(
                        node.project_code, node.material_no, link.bom_pn
                    )
                    child_week = shift_week(week, offset)
                    child = DemandNode(
                        material_no=link.bom_pn,
                        week_start=child_week,
                        level=node.level + 1,
                        demand_qty=child_qty * node.demand_qty,
                        demand_type="相关需求",
                        project_code=node.project_code,
                        parent_material_no=node.material_no,
                        bom_version=link.bom_version,
                        requirement_date=shift_days(week, offset),
                    )
                    next_nodes.append(child)
            # 同层同料同周合并，避免明细行爆炸
            merged = _merge(next_nodes)
            for node in merged:
                result.demands.append(node)
            frontier[level + 1] = merged
            level += 1

        return result

    # ------------------------------------------------------------ 子件
    def _children_of(self, project: str, parent: str) -> List[Tuple[BomLink, float]]:
        """取一个父件的子件清单，替代组内按优先级只留一个。"""
        links = self.data.children_of(project, parent)
        if not links:
            return []

        # 替代组：同组按 alt_priority 升序择优（规划书 5.2「替代料规则」）
        chosen: List[BomLink] = []
        by_alt: Dict[str, List[BomLink]] = defaultdict(list)
        for link in links:
            if link.alt_group:
                by_alt[link.alt_group].append(link)
            else:
                chosen.append(link)

        for alt_group, group in by_alt.items():
            group.sort(key=lambda x: (
                x.alt_priority if x.alt_priority is not None else 999,
                x.bom_pn,
            ))
            pick = group[0]
            chosen.append(pick)
            skipped = [g.bom_pn for g in group[1:]]
            if skipped:
                self.alt_skipped.setdefault(alt_group, []).extend(skipped)

        item = self.data.item(parent)
        out: List[Tuple[BomLink, float]] = []
        for link in chosen:
            # 父件自身的装配报废率也计入用量（规划书：1+报废率，BOM 报废率优先）
            rate = link.scrap_rate if link.scrap_rate else item.assembly_scrap_rate
            qty = link.qty_bom * (1.0 + (rate or 0) / 100.0)
            out.append((link, qty))
        return out

    # ------------------------------------------------------------ 制程偏移
    def _relative_offset(self, project: str, parent: str, child: str) -> float:
        """子件相对**父件**的需求周偏移（周）—— 逐层展开时只能用它。

        制程表把从「链起点」到「成品」的时序排好了：

            最上阶投产 → +周期 → CB 投产 → +周期 → BOSA → … → Module 出货

        投产计划填的是**成品**的投产周，所以成品自身偏移 0；
        上游阶段相对成品为负（必须提前）。逐层展开时取相邻两层之差：

            偏移(子相对父) = offset(子) − offset(父)

        这样累加下来正好还原成「成品需求周 − 下游各阶段周期累计」（规划书规则 6）。

        外购件不配制程（厂内自制=否），它在上阶投产当周就要到料，
        因此相对偏移取 0；交期只影响「建议下单周次」，不把需求周提前，
        否则缺口会显示在物料还没真正需要的周。
        """
        child_offset = self._process_offset(project, child)
        if child_offset is None:
            return 0.0
        parent_offset = self._process_offset(project, parent)
        if parent_offset is None:
            # 父件没有制程（如外购件直接由投产计划驱动），子件的绝对偏移即相对偏移
            parent_offset = 0.0
        return float(child_offset) - float(parent_offset)

    def _process_offset(self, project: str, material_no: str):
        """该物料对应制程的绝对偏移；没有制程（外购件）返回 None。"""
        process = self.part_process.get((project, material_no))
        if not process:
            return None
        chain = self.book.chain(project)
        if chain is None:
            return None
        value = chain.offset_of(process)
        return None if value is None else float(value)


def _merge(nodes: List[DemandNode]) -> List[DemandNode]:
    """同料号 + 同周 + 同层 + 同父件合并数量。"""
    merged: Dict[tuple, DemandNode] = {}
    for node in nodes:
        key = node.key()
        existing = merged.get(key)
        if existing is None:
            merged[key] = node
        else:
            existing.demand_qty += node.demand_qty
    return sorted(merged.values(), key=lambda n: (n.level, n.material_no, n.week_start))


def aggregate_by_material_week(nodes: List[DemandNode]) -> Dict[Tuple[str, str, _dt.date], float]:
    """物料 × 项目 × 周 的毛需求合计（供给扣减用）。"""
    out: Dict[Tuple[str, str, _dt.date], float] = defaultdict(float)
    for node in nodes:
        out[(node.material_no, node.project_code, node.week_start)] += node.demand_qty
    return dict(out)
