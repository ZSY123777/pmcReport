# -*- coding: utf-8 -*-
"""净需求扣减 + 供需匹配 —— 规划书 5.2「缺口计算」。

    净需求 = MAX(0, 毛需求 − 期初库存 − 当期供给)
    缺口   = MAX(0, 毛需求 − 供给)
    建议数量 = MAX(最小起订量, 缺口)，再按 MOQ / 最小包装量向上取整
    计划订单量 = 按 MOQ 取整后的净需求

逐物料逐周滚动：期初库存取上周结余，期末结余结转下周；
同时记录 pegging（哪笔供给满足了哪条需求），使任一周缺料可回溯。
"""

from __future__ import annotations

import datetime as _dt
import math
from collections import defaultdict
from dataclasses import dataclass, field
from typing import Dict, List, Tuple

from .config import RunConfig
from .expansion import DemandNode
from .readers import InputData
from .supply import SupplyPool


@dataclass
class NettingRow:
    """一行净需求扣减（对应 mrp_netting）。"""

    material_no: str
    week_start: _dt.date
    level: int
    opening_inventory: float
    gross_req_qty: float
    supply_qty: float
    net_req_qty: float
    planned_order_qty: float
    ending_inventory: float
    shortage_qty: float


@dataclass
class PeggingRow:
    """一行供需匹配（对应 mrp_pegging）。"""

    demand_index: int          # 指向 demands 列表下标
    supply_index: int          # 指向 pool.lots 下标
    matched_qty: float
    match_type: str = "自动匹配"


@dataclass
class NettingResult:
    rows: List[NettingRow] = field(default_factory=list)
    pegging: List[PeggingRow] = field(default_factory=list)
    # 物料 → 首次缺口周（供建议生成用）
    first_shortage: Dict[str, _dt.date] = field(default_factory=dict)
    # 物料 → 逐周缺口合计
    shortage_by_material: Dict[str, float] = field(default_factory=dict)
    # 物料 → 逐周缺口（用于建议按周拆分）
    shortage_by_material_week: Dict[Tuple[str, _dt.date], float] = field(default_factory=dict)


def round_to_moq(qty: float, moq: float, min_pack: float = 0.0) -> float:
    """建议数量按 MOQ / 最小包装量向上取整（不足 MOQ 直接取 MOQ）。"""
    if qty <= 0:
        return 0.0
    step = moq if (moq and moq > 0) else (min_pack if (min_pack and min_pack > 0) else 0.0)
    if step <= 0:
        return qty
    multiples = math.ceil(qty / step - 1e-9)
    return round(multiples * step, 6)


class Netter:
    def __init__(self, data: InputData, pool: SupplyPool, cfg: RunConfig):
        self.data = data
        self.pool = pool
        self.cfg = cfg
        self._demands: List[DemandNode] = []

    # ------------------------------------------------------------ 主入口
    def run(self, demands: List[DemandNode]) -> NettingResult:
        result = NettingResult()
        self._demands = demands

        # 1) 需求按 物料 × 周 汇总；同周的需求下标保留顺序用于 pegging
        gross: Dict[Tuple[str, _dt.date], float] = defaultdict(float)
        level_of: Dict[str, int] = {}
        demand_indexes: Dict[Tuple[str, _dt.date], List[int]] = defaultdict(list)

        floor = self.cfg.scope_start
        for idx, node in enumerate(demands):
            # 制程倒推落在计划期前的需求：明细仍入库，但不参与自动扣减。
            # PC 应在投产计划中把需求挪到「今天所在周及之后」，属手工调整口径。
            if floor and node.week_start < floor:
                continue
            key = (node.material_no, node.week_start)
            gross[key] += node.demand_qty
            demand_indexes[key].append(idx)
            prev_level = level_of.get(node.material_no)
            if prev_level is None or node.level < prev_level:
                level_of[node.material_no] = node.level

        # 2) 供给按 物料 × 周 汇总，并记录来源 lot 下标（pegging 要用）
        supply_by_week: Dict[Tuple[str, _dt.date], float] = defaultdict(float)
        lots_by_week: Dict[Tuple[str, _dt.date], List[int]] = defaultdict(list)
        for lot_idx, lot in enumerate(self.pool.lots):
            if lot.available_qty <= 0:
                continue
            key = (lot.material_no, lot.week_start)
            supply_by_week[key] += lot.available_qty
            lots_by_week[key].append(lot_idx)

        materials = sorted({m for (m, _w) in gross} | {m for (m, _w) in supply_by_week})

        # 3) 周轴：仅计划期内（与落入计划期的需求/供给周）。
        week_axis = sorted(
            set(self.cfg.scope_weeks)
            | {w for (_m, w) in gross}
            | {w for (_m, w) in supply_by_week if not floor or w >= floor}
        )

        # 4) 逐物料逐周滚动
        for material_no in materials:
            item = self.data.item(material_no)
            opening = 0.0
            # 逐周累积「还没用完的供给 lot」（FIFO）：上周没用掉的库存要能结转下来
            carry_lots: List[int] = []
            for week in week_axis:
                key = (material_no, week)
                gross_qty = gross.get(key, 0.0)
                supply_qty = supply_by_week.get(key, 0.0)

                net_req = max(0.0, gross_qty - opening - supply_qty)
                shortage = max(0.0, gross_qty - opening - supply_qty)
                planned = round_to_moq(net_req, item.moq, item.min_pack_qty)

                available = opening + supply_qty
                ending = max(0.0, available - gross_qty)
                if planned > 0:
                    # 计划订单本周到货，结转下周可用
                    ending += planned

                result.rows.append(NettingRow(
                    material_no=material_no,
                    week_start=week,
                    level=level_of.get(material_no, 0),
                    opening_inventory=round(opening, 6),
                    gross_req_qty=round(gross_qty, 6),
                    supply_qty=round(supply_qty, 6),
                    net_req_qty=round(net_req, 6),
                    planned_order_qty=round(planned, 6),
                    ending_inventory=round(ending, 6),
                    shortage_qty=round(shortage, 6),
                ))

                if shortage > 0:
                    result.first_shortage.setdefault(material_no, week)
                    result.shortage_by_material[material_no] = (
                        result.shortage_by_material.get(material_no, 0.0) + shortage
                    )
                    result.shortage_by_material_week[(material_no, week)] = shortage

                # 5) pegging：本周新增的 lot 并入 carry，再按 FIFO 满足本周需求
                carry_lots.extend(lots_by_week.get(key, []))
                self._peg(carry_lots, demand_indexes.get(key, []), result)

                opening = ending

        return result

    # ------------------------------------------------------------ pegging
    def _peg(self, lot_indexes: List[int], demand_indexes: List[int],
             result: NettingResult) -> None:
        """把可用供给 lot 按 FIFO 分配给同周需求，并消耗 lot.available_qty。

        ``lot_indexes`` 是该物料**到此周为止**所有还没用完的供给
        （上周库存结转下来的也在里面），因此期初库存能被后面周次的需求消费掉，
        pegging 才能反映真实的「哪笔库存满足了哪条需求」。
        """
        if not lot_indexes or not demand_indexes:
            return

        # 需求剩余待满足量
        remaining = {idx: self._demand_qty(idx) for idx in demand_indexes}
        remaining = {idx: qty for idx, qty in remaining.items() if qty > 0}
        if not remaining:
            return

        for lot_idx in lot_indexes:
            lot = self.pool.lots[lot_idx]
            if lot.available_qty <= 0:
                continue
            for demand_idx in demand_indexes:
                if lot.available_qty <= 0:
                    break
                need = remaining.get(demand_idx, 0.0)
                if need <= 0:
                    continue
                take = min(lot.available_qty, need)
                if take <= 0:
                    continue
                result.pegging.append(PeggingRow(
                    demand_index=demand_idx,
                    supply_index=lot_idx,
                    matched_qty=round(take, 6),
                ))
                lot.available_qty = round(lot.available_qty - take, 6)
                remaining[demand_idx] = need - take
            if not any(q > 0 for q in remaining.values()):
                break

    def _demand_qty(self, index: int) -> float:
        """取某条需求的原始数量（pegging 分配用）。"""
        if 0 <= index < len(self._demands):
            return float(self._demands[index].demand_qty)
        return 0.0
