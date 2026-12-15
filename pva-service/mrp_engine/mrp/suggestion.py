# -*- coding: utf-8 -*-
"""输出：运算结果 / 采购建议 / 生产建议 / 例外信息

对应规划书 3.3 的 4 张输出表，以及 5.2「建议数量与下单周次」：

    外购件：下单周次 = 到料周次 −（交货时间 + 收货处理时间）
    自制件：开工周次 = 完工周次 − 制程周期（投产参数表）
    建议数量 = MAX(最小起订量, 缺口)
"""

from __future__ import annotations

import datetime as _dt
from collections import defaultdict
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

from .config import RunConfig, week_start_of
from .expansion import DemandNode
from .netting import NettingResult, round_to_moq
from .readers import InputData
from .routing import RoutingBook


ACTION_BUY = "采购"
ACTION_MAKE = "生产"

EXC_MISSING_BOM = "缺BOM"
EXC_MISSING_LEAD = "缺提前期"
EXC_NEGATIVE_STOCK = "负库存"
EXC_OVERDUE = "需求逾期"
EXC_NO_SUPPLIER = "供应商缺失"
EXC_ALT_CONFLICT = "替代组冲突"


# ---------------------------------------------------------------- 运算结果
@dataclass
class ResultRow:
    material_no: str
    description: str
    low_level_code: int
    week_start: _dt.date
    bucket_kind: str
    gross_req_qty: float
    on_hand_qty: float
    in_transit_qty: float
    supply_qty: float
    gap_qty: float
    suggested_qty: float
    suggested_release_week: Optional[_dt.date]
    demand_week: Optional[_dt.date]
    parent_material_no: str = ""
    project_code: str = ""
    action_type: str = ""
    exception_code: str = ""


@dataclass
class PurchaseSuggestion:
    suggestion_no: str
    material_no: str
    description: str
    supplier: str
    suggest_qty: float
    suggest_week: _dt.date
    required_week: _dt.date
    gap_reason: str
    status: str = "待确认"


@dataclass
class ProductionSuggestion:
    suggestion_no: str
    material_no: str
    description: str
    process: str
    suggest_qty: float
    start_week: _dt.date
    due_week: _dt.date
    gap_reason: str
    status: str = "待确认"


@dataclass
class ExceptionRow:
    material_no: str
    week_start: Optional[_dt.date]
    exception_code: str
    severity: str
    message: str


@dataclass
class SuggestionResult:
    results: List[ResultRow] = field(default_factory=list)
    purchases: List[PurchaseSuggestion] = field(default_factory=list)
    productions: List[ProductionSuggestion] = field(default_factory=list)
    exceptions: List[ExceptionRow] = field(default_factory=list)


# ---------------------------------------------------------------- 主流程
def build_outputs(data: InputData, book: RoutingBook, cfg: RunConfig,
                  demands: List[DemandNode], netting: NettingResult,
                  missing_bom: List[Tuple[str, str, float]],
                  alt_skipped: Dict[str, List[str]]) -> SuggestionResult:
    out = SuggestionResult()
    today_week = week_start_of(_dt.date.today())

    # 物料 → 首条需求的父件/项目（追溯用）
    parent_of: Dict[str, str] = {}
    project_of: Dict[str, str] = {}
    demand_week_of: Dict[str, _dt.date] = {}
    for node in demands:
        if node.material_no not in parent_of and node.parent_material_no:
            parent_of[node.material_no] = node.parent_material_no
        project_of.setdefault(node.material_no, node.project_code)
        demand_week_of[node.material_no] = min(
            demand_week_of.get(node.material_no, node.week_start), node.week_start
        )

    # 库存 / 在途按物料留痕（结果表要写入，保证可复现）
    on_hand: Dict[str, float] = defaultdict(float)
    in_transit: Dict[Tuple[str, _dt.date], float] = defaultdict(float)
    for row in data.stock:
        on_hand[row.material_no] += row.stock_summary
        if row.in_transit and row.in_transit > 0:
            eta = row.eta_date or (cfg.snapshot_date or cfg.scope_start)
            week = week_start_of(eta)
            if week < cfg.scope_start:
                week = cfg.scope_start
            in_transit[(row.material_no, week)] += row.in_transit

    # 1) 运算结果：逐物料逐周
    for row in netting.rows:
        item = data.item(row.material_no)
        need_suggestion = row.shortage_qty > 0
        action = ACTION_MAKE if item.in_house else ACTION_BUY
        low_level = data.low_level.get(row.material_no)
        if low_level is None:
            low_level = min(
                (n.level for n in demands if n.material_no == row.material_no), default=0
            )

        release_week = None
        exception_code = ""
        if need_suggestion:
            release_week = suggest_release_week(
                item, action, row.week_start, cfg, book, project_of.get(row.material_no, "")
            )
            if release_week and release_week < today_week:
                exception_code = "逾期"
            elif row.week_start <= today_week + _dt.timedelta(weeks=2):
                exception_code = "紧急"

        out.results.append(ResultRow(
            material_no=row.material_no,
            description=item.description,
            low_level_code=int(low_level or 0),
            week_start=row.week_start,
            bucket_kind=cfg.bucket_kind(row.week_start),
            gross_req_qty=row.gross_req_qty,
            on_hand_qty=round(on_hand.get(row.material_no, 0.0), 6),
            in_transit_qty=round(in_transit.get((row.material_no, row.week_start), 0.0), 6),
            supply_qty=row.supply_qty,
            gap_qty=row.shortage_qty,
            suggested_qty=row.planned_order_qty if need_suggestion else 0.0,
            suggested_release_week=release_week,
            demand_week=demand_week_of.get(row.material_no),
            parent_material_no=parent_of.get(row.material_no, ""),
            project_code=project_of.get(row.material_no, ""),
            action_type=action,
            exception_code=exception_code,
        ))

    # 2) 采购 / 生产建议：按物料汇总缺口，按周拆分下单窗口
    out.purchases, out.productions = _build_suggestions(
        data, book, cfg, netting, today_week, project_of
    )

    # 3) 例外信息
    out.exceptions = _build_exceptions(
        data, cfg, netting, missing_bom, alt_skipped, demands=demands
    )
    return out


# ---------------------------------------------------------------- 建议
def suggest_release_week(item, action: str, required_week: _dt.date,
                         cfg: RunConfig, book: RoutingBook,
                         project_code: str = "") -> _dt.date:
    """外购件按交期倒推下单周；自制件按制程周期倒推开开工周。"""
    if action == ACTION_BUY:
        lead_weeks = _lead_weeks(item)
        return required_week - _dt.timedelta(weeks=lead_weeks)
    # 自制件：制程周期（投产参数表）
    cycle = book.stage_cycle(project_code, item.process) if project_code else 0.0
    if not cycle:
        cycle = 0.0
    return required_week - _dt.timedelta(weeks=int(round(cycle)))


def _lead_weeks(item) -> int:
    """交期（天）→ 提前周数，向上取整；没有交期时按 0 周（会由例外信息提示）。"""
    days = item.lead_days
    if days <= 0:
        return 0
    return int((days + 6) // 7)


def _build_suggestions(data: InputData, book: RoutingBook, cfg: RunConfig,
                       netting: NettingResult, today_week: _dt.date,
                       project_of: Dict[str, str]):
    purchases: List[PurchaseSuggestion] = []
    productions: List[ProductionSuggestion] = []
    buy_seq = 0
    make_seq = 0
    stamp = (cfg.snapshot_date or _dt.date.today()).strftime("%Y%m%d")

    grouped: Dict[str, List[Tuple[_dt.date, float]]] = defaultdict(list)
    for (material_no, week), qty in netting.shortage_by_material_week.items():
        if qty > 0:
            grouped[material_no].append((week, qty))

    for material_no in sorted(grouped):
        item = data.item(material_no)
        project = project_of.get(material_no, "")

        for week, gap in sorted(grouped[material_no]):
            qty = round_to_moq(gap, item.moq, item.min_pack_qty)
            if qty <= 0:
                continue
            reason = "需求 %s 当周供给不足 %.4f" % (week.isoformat(), gap)
            if item.in_house:
                cycle = book.stage_cycle(project, item.process) if project else 0.0
                start = week - _dt.timedelta(weeks=int(round(cycle or 0)))
                make_seq += 1
                productions.append(ProductionSuggestion(
                    suggestion_no="PROD-%s-%03d" % (stamp, make_seq),
                    material_no=material_no,
                    description=item.description,
                    process=item.process,
                    suggest_qty=qty,
                    start_week=start,
                    due_week=week,
                    gap_reason=reason,
                ))
            else:
                lead_weeks = _lead_weeks(item)
                release = week - _dt.timedelta(weeks=lead_weeks)
                buy_seq += 1
                purchases.append(PurchaseSuggestion(
                    suggestion_no="PUR-%s-%03d" % (stamp, buy_seq),
                    material_no=material_no,
                    description=item.description,
                    supplier=item.manufacturer,
                    suggest_qty=qty,
                    suggest_week=release,
                    required_week=week,
                    gap_reason=reason,
                ))
    return purchases, productions


# ---------------------------------------------------------------- 例外
def _pre_scope_demand_exceptions(demands: List[DemandNode],
                                 cfg: RunConfig) -> List[ExceptionRow]:
    """制程/交期倒推到计划期前的需求：不自动参与缺口计算，记例外由 PC 手工调计划。"""
    if not cfg.scope_start:
        return []
    floor = cfg.scope_start
    bucket: Dict[Tuple[str, _dt.date], float] = defaultdict(float)
    for node in demands:
        if node.week_start < floor:
            bucket[(node.material_no, node.week_start)] += node.demand_qty
    rows: List[ExceptionRow] = []
    for (material_no, week_start), qty in sorted(bucket.items()):
        rows.append(ExceptionRow(
            material_no=material_no,
            week_start=week_start,
            exception_code=EXC_OVERDUE,
            severity="中",
            message=(
                "需求周 %s 早于计划期起点 %s（数量 %.4f），系统不自动扣减或补缺口；"
                "请 PC 在投产计划中把需求调整到计划期内（今日所在周及之后）后再运算"
            ) % (week_start.isoformat(), floor.isoformat(), qty),
        ))
    return rows


def _build_exceptions(data: InputData, cfg: RunConfig, netting: NettingResult,
                      missing_bom: List[Tuple[str, str, float]],
                      alt_skipped: Dict[str, List[str]],
                      demands: Optional[List[DemandNode]] = None) -> List[ExceptionRow]:
    rows: List[ExceptionRow] = []
    if demands:
        rows.extend(_pre_scope_demand_exceptions(demands, cfg))

    # 缺 BOM：有投产计划但项目没有 BOM
    for project_code, project_name, qty in missing_bom:
        rows.append(ExceptionRow(
            material_no="",
            week_start=cfg.scope_start,
            exception_code=EXC_MISSING_BOM,
            severity="高",
            message="项目 %s（%s）投产数量 %.4f 无法展开：该项目在 mrp_bom 中无有效 BOM"
                    % (project_code, project_name, qty),
        ))

    # 负库存
    for material_no, qty in _negative_stock_rows(data):
        rows.append(ExceptionRow(
            material_no=material_no,
            week_start=cfg.scope_start,
            exception_code=EXC_NEGATIVE_STOCK,
            severity="高",
            message="物料 %s 快照库存汇总为负（%.4f），按 0 计入供给，请核对账面" % (material_no, qty),
        ))

    # 缺提前期：需要建议但没有交期/制程周期
    for material_no in sorted(netting.first_shortage):
        item = data.item(material_no)
        if item.in_house:
            continue
        if item.delivery_days <= 0 and item.goods_receipt_days <= 0:
            rows.append(ExceptionRow(
                material_no=material_no,
                week_start=netting.first_shortage[material_no],
                exception_code=EXC_MISSING_LEAD,
                severity="中",
                message="物料 %s 缺少交货时间/收货处理时间，下单周次按需求周处理，建议补齐物料主数据"
                        % material_no,
            ))

    # 供应商缺失
    for material_no in sorted(netting.first_shortage):
        item = data.item(material_no)
        if item.in_house:
            continue
        if not item.manufacturer:
            rows.append(ExceptionRow(
                material_no=material_no,
                week_start=netting.first_shortage[material_no],
                exception_code=EXC_NO_SUPPLIER,
                severity="低",
                message="物料 %s 未维护制造商/供应商，采购建议无法直接下发给供应商" % material_no,
            ))

    # 替代组冲突：同组多个料号被同时选中
    for alt_group, skipped in alt_skipped.items():
        if len(skipped) > 1:
            rows.append(ExceptionRow(
                material_no="",
                week_start=cfg.scope_start,
                exception_code=EXC_ALT_CONFLICT,
                severity="低",
                message="替代组 %s 内有 %d 个料号按优先级被跳过：%s；配比请由维护方在 BOM 中确认"
                        % (alt_group, len(skipped), "、".join(sorted(set(skipped))[:10])),
            ))

    return rows


def _negative_stock_rows(data: InputData):
    sums: Dict[str, float] = defaultdict(float)
    for row in data.stock:
        sums[row.material_no] += row.stock_summary
    return [(m, q) for m, q in sorted(sums.items()) if q < 0]
