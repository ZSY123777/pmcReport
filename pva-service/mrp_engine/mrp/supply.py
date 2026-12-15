# -*- coding: utf-8 -*-
"""供给池 —— 规划书 5.2「当周供给计算」。

    供给 = 可用库存 + 当周到料量 + 上阶计划订单
    可用库存 = 库存数量 − 预留数量

库存取快照日；在途按 OPO 未结数量与预计交货日期推算到料周次；
三类供给统一写入 mrp_supply，按来源留痕。
"""

from __future__ import annotations

import datetime as _dt
from collections import defaultdict
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

from .config import RunConfig, week_start_of
from .readers import InputData, StockRow


SUPPLY_STOCK = "库存快照"
SUPPLY_TRANSIT = "在途 OPO"
SUPPLY_PLANNED = "计划订单"


@dataclass
class SupplyLot:
    """一笔供给（对应 mrp_supply 一行）。"""

    material_no: str
    week_start: _dt.date
    supply_type: str
    supply_qty: float
    available_qty: float = 0.0
    source_ref: str = ""

    @property
    def remaining(self) -> float:
        return self.available_qty


@dataclass
class SupplyPool:
    lots: List[SupplyLot] = field(default_factory=list)
    # 物料 → 周 → 各类供给数量
    by_material_week: Dict[Tuple[str, _dt.date], Dict[str, float]] = field(default_factory=dict)
    # 负库存物料（例外信息：负库存）
    negative_stock: List[Tuple[str, float]] = field(default_factory=list)

    def lots_of(self, material_no: str) -> List[SupplyLot]:
        return [lot for lot in self.lots if lot.material_no == material_no]

    def total_in_week(self, material_no: str, week: _dt.date) -> float:
        bucket = self.by_material_week.get((material_no, week), {})
        return sum(bucket.values())


def build_pool(data: InputData, cfg: RunConfig,
               earliest_week: Optional[_dt.date] = None) -> SupplyPool:
    """按快照建供给池。

    期初库存落在 ``min(快照所在周, 计划期首周)``。
    不为「计划期外倒推需求」把库存前置到更早周 —— 这类缺口由 PC 调整投产计划，
    系统不自动补扣。
    """
    del earliest_week  # 保留形参兼容旧调用，逻辑已不再前移库存周
    pool = SupplyPool()
    snapshot = cfg.snapshot_date or cfg.scope_start
    stock_week = week_start_of(snapshot)
    if cfg.scope_start and cfg.scope_start < stock_week:
        stock_week = cfg.scope_start

    # 同一物料多工厂/多库位 → 按物料汇总
    stock_sum: Dict[str, float] = defaultdict(float)
    transit: Dict[str, Dict[_dt.date, float]] = defaultdict(lambda: defaultdict(float))

    for row in data.stock:
        stock_sum[row.material_no] += row.stock_summary
        if row.in_transit and row.in_transit > 0:
            eta = row.eta_date or snapshot
            week = week_start_of(eta)
            if week < stock_week:
                week = stock_week  # 已到货期但仍在途：视为最早可到
            transit[row.material_no][week] += row.in_transit

    for material_no, qty in stock_sum.items():
        if qty < 0:
            pool.negative_stock.append((material_no, qty))
            # 负库存不参与扣减，但仍在明细里留痕（available=0）
            pool.lots.append(SupplyLot(
                material_no=material_no,
                week_start=stock_week,
                supply_type=SUPPLY_STOCK,
                supply_qty=qty,
                available_qty=0.0,
                source_ref="快照 %s" % snapshot.isoformat(),
            ))
            continue
        if qty == 0:
            continue
        pool.lots.append(SupplyLot(
            material_no=material_no,
            week_start=stock_week,
            supply_type=SUPPLY_STOCK,
            supply_qty=qty,
            available_qty=qty,
            source_ref="快照 %s" % snapshot.isoformat(),
        ))

    for material_no, weeks in transit.items():
        for week, qty in sorted(weeks.items()):
            if qty <= 0:
                continue
            pool.lots.append(SupplyLot(
                material_no=material_no,
                week_start=week,
                supply_type=SUPPLY_TRANSIT,
                supply_qty=qty,
                available_qty=qty,
                source_ref="OPO 未结",
            ))

    # 索引
    index: Dict[Tuple[str, _dt.date], Dict[str, float]] = defaultdict(lambda: defaultdict(float))
    for lot in pool.lots:
        if lot.available_qty > 0:
            index[(lot.material_no, lot.week_start)][lot.supply_type] += lot.available_qty
    pool.by_material_week = {k: dict(v) for k, v in index.items()}
    return pool


def add_planned_orders(pool: SupplyPool, material_no: str, week: _dt.date,
                       qty: float, ref: str = "") -> SupplyLot:
    """上阶计划订单计入供给：某阶的产出，就是下阶的可用供给。"""
    lot = SupplyLot(
        material_no=material_no,
        week_start=week,
        supply_type=SUPPLY_PLANNED,
        supply_qty=qty,
        available_qty=qty,
        source_ref=ref or "计划订单",
    )
    pool.lots.append(lot)
    bucket = pool.by_material_week.setdefault((material_no, week), {})
    bucket[SUPPLY_PLANNED] = bucket.get(SUPPLY_PLANNED, 0.0) + qty
    return lot
