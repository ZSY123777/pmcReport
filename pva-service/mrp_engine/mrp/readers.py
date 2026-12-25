# -*- coding: utf-8 -*-
"""从库里读 6 张输入表。

读的时候就把「哪一版 BOM 生效」定下来：按 project_code + parent_pn 取最新 bom_version，
避免展开阶段还要反复比较版本字符串。
"""

from __future__ import annotations

import datetime as _dt
from collections import defaultdict
from dataclasses import dataclass, field
from typing import Any, Dict, Iterable, List, Optional, Set

from .config import RunConfig
from .db import Database, as_decimal, as_int, as_text


def normalize_cycle_weeks(v: float | None) -> float:
    """|v|≤7 → ±1；|v|>7 → ±round(|v|/7)。与 Java MrpRoutingCycleWeeks 一致。"""
    if v is None:
        return 0.0
    if v == 0:
        return 0.0
    sign = 1 if v > 0 else -1
    abs_v = abs(v)
    if abs_v <= 7:
        weeks = 1
    else:
        weeks = max(1, int(round(abs_v / 7.0)))
    return float(sign * weeks)


# ---------------------------------------------------------------- 结构
@dataclass
class Item:
    material_no: str
    description: str = ""
    base_unit: str = ""
    moq: float = 0.0
    min_pack_qty: float = 0.0
    delivery_days: int = 0
    goods_receipt_days: int = 0
    assembly_scrap_rate: float = 0.0
    in_house: bool = False          # 厂内自制
    plant_status: str = ""
    process: str = ""
    manufacturer: str = ""
    supplier: str = ""

    @property
    def active(self) -> bool:
        return self.plant_status not in ("停用", "未启用", "N", "否")

    @property
    def lead_days(self) -> int:
        return max(0, self.delivery_days) + max(0, self.goods_receipt_days)


@dataclass
class BomLink:
    project_code: str
    parent_pn: str
    bom_pn: str
    bom_version: str
    qty_bom: float
    scrap_rate: float
    alt_group: str = ""
    alt_priority: Optional[int] = None
    material_phase: str = ""
    pcba_part_no: str = ""
    top_pn: str = ""
    machine_model: str = ""

    @property
    def gross_per_unit(self) -> float:
        """生产 1 单位父件所需的子件数（含报废率）。"""
        return self.qty_bom * (1.0 + self.scrap_rate / 100.0)


@dataclass
class PlanRow:
    id: str
    project_code: str
    project_name: str
    plant: str
    line: str
    process: str
    process_cycle: float
    item_type: str
    week_start: _dt.date
    plan_qty: float
    pc: str = ""
    pm: str = ""
    product_group: str = ""


@dataclass
class StockRow:
    material_no: str
    plant: str
    stock_summary: float
    in_transit: float
    eta_date: Optional[_dt.date]


@dataclass
class RoutingRow:
    project_code: str
    pc: str
    prev_process: str
    main_process: str
    process_end_part: str
    cycle_weeks: float
    machine_model: str = ""


@dataclass
class InputData:
    items: Dict[str, Item] = field(default_factory=dict)
    bom: List[BomLink] = field(default_factory=list)
    plans: List[PlanRow] = field(default_factory=list)
    stock: List[StockRow] = field(default_factory=list)
    routing: List[RoutingRow] = field(default_factory=list)

    # 派生索引
    children: Dict[tuple, List[BomLink]] = field(default_factory=dict)
    root_pn: Dict[str, str] = field(default_factory=dict)
    low_level: Dict[str, int] = field(default_factory=dict)

    def item(self, material_no: str) -> Item:
        found = self.items.get(material_no)
        if found is not None:
            return found
        return Item(material_no=material_no)

    def children_of(self, project_code: str, parent_pn: str) -> List[BomLink]:
        return self.children.get((project_code, parent_pn), [])


# ---------------------------------------------------------------- 读取
def load_all(db: Database, cfg: RunConfig) -> InputData:
    data = InputData()
    data.items = load_items(db)
    data.bom = load_bom(db, cfg.project_scope)
    data.plans = load_plans(db, cfg)
    data.stock = load_stock(db, cfg.snapshot_date)
    data.routing = load_routing(db, cfg.project_scope)

    build_indexes(data)
    return data


def load_items(db: Database) -> Dict[str, Item]:
    items: Dict[str, Item] = {}
    rows = db.query(
        """
        SELECT material_no, description, base_unit, min_order_qty, min_pack_qty,
               delivery_days, goods_receipt_days, assembly_scrap_rate,
               is_in_house_made, plant_status, manufacturer
        FROM dbo.mrp_item
        """
    )
    for row in rows:
        material_no = as_text(row.get("material_no"))
        if not material_no:
            continue
        items[material_no] = Item(
            material_no=material_no,
            description=as_text(row.get("description")),
            base_unit=as_text(row.get("base_unit")),
            moq=float(as_decimal(row.get("min_order_qty"), 0) or 0),
            min_pack_qty=float(as_decimal(row.get("min_pack_qty"), 0) or 0),
            delivery_days=as_int(row.get("delivery_days"), 0) or 0,
            goods_receipt_days=as_int(row.get("goods_receipt_days"), 0) or 0,
            assembly_scrap_rate=float(as_decimal(row.get("assembly_scrap_rate"), 0) or 0),
            in_house=_is_yes(row.get("is_in_house_made")),
            plant_status=as_text(row.get("plant_status")),
            manufacturer=as_text(row.get("manufacturer")),
        )
    return items


def _is_yes(value: Any) -> bool:
    text = as_text(value).upper()
    return text in ("是", "Y", "YES", "TRUE", "1", "厂内自制")


def load_bom(db: Database, projects: List[str]) -> List[BomLink]:
    """按项目取 BOM 最新版本：同一 (project, parent, bom_pn, alt_group) 只留最高版本。

    数据来源优先 ``mrp_bom``；该表为空时回退到瓶颈/BOM 维护的 ``BN_BomMaintain``
    （列名一一对应：ProcessOrPcba → pcba_part_no，ModelName → machine_model）。
    """
    out = _load_bom_from_mrp(db, projects)
    if out:
        return out
    return _load_bom_from_bn(db, projects)


def _load_bom_from_mrp(db: Database, projects: List[str]) -> List[BomLink]:
    where = ""
    params: List[Any] = []
    if projects:
        where = " WHERE project_code IN (%s)" % ",".join("?" for _ in projects)
        params = list(projects)

    raw = db.query(
        """
        SELECT project_code, parent_pn, bom_pn, bom_version, qty_bom, scrap_rate,
               alt_group, alt_priority, material_phase, pcba_part_no, top_pn, machine_model
        FROM dbo.mrp_bom
        %s
        """ % where,
        params,
    )

    # 先算出每个 (project, parent) 的生效版本
    versions: Dict[tuple, str] = {}
    for row in raw:
        key = (as_text(row.get("project_code")), as_text(row.get("parent_pn")))
        version = as_text(row.get("bom_version"))
        current = versions.get(key)
        if current is None or _version_key(version) > _version_key(current):
            versions[key] = version

    out: List[BomLink] = []
    for row in raw:
        project = as_text(row.get("project_code"))
        parent = as_text(row.get("parent_pn"))
        version = as_text(row.get("bom_version"))
        if versions.get((project, parent)) != version:
            continue
        qty = as_decimal(row.get("qty_bom"))
        if qty is None:
            continue
        out.append(
            BomLink(
                project_code=project,
                parent_pn=parent,
                bom_pn=as_text(row.get("bom_pn")),
                bom_version=version,
                qty_bom=float(qty),
                scrap_rate=float(as_decimal(row.get("scrap_rate"), 0) or 0),
                alt_group=as_text(row.get("alt_group")),
                alt_priority=as_int(row.get("alt_priority")),
                material_phase=as_text(row.get("material_phase")),
                pcba_part_no=as_text(row.get("pcba_part_no")),
                top_pn=as_text(row.get("top_pn")),
                machine_model=as_text(row.get("machine_model")),
            )
        )
    return out


def _version_key(version: str) -> tuple:
    """把 V1.10 / V2.1 / 1A / 202611W49 这类版本串转成可比较的元组。"""
    import re

    numbers = [int(n) for n in re.findall(r"\d+", version or "")]
    letters = re.findall(r"[A-Za-z]+", version or "")
    return (tuple(numbers), tuple(letters))


def _load_bom_from_bn(db: Database, projects: List[str]) -> List[BomLink]:
    """回退：BOM 维护表 BN_BomMaintain（ProcessOrPcba = 制程端/PCBA 料号，ModelName = 机种）。"""
    where = ""
    params: List[Any] = []
    if projects:
        where = " WHERE ProjectCode IN (%s)" % ",".join("?" for _ in projects)
        params = list(projects)
    try:
        raw = db.query(
            """
            SELECT ProjectCode AS project_code, ParentPn AS parent_pn,
                   BomMaterialNo AS bom_pn, VersionNo AS bom_version,
                   QtyBom AS qty_bom, ScrapRate AS scrap_rate,
                   AltGroup AS alt_group, Priority AS alt_priority,
                   MaterialPhase AS material_phase,
                   ProcessOrPcba AS pcba_part_no, TopPn AS top_pn,
                   ModelName AS machine_model
            FROM dbo.BN_BomMaintain
            %s
            """ % where,
            params,
        )
    except Exception:
        return []

    # 每项目只保留最新版本号（202611W49 / 202612W52 这类）
    latest: Dict[str, str] = {}
    for row in raw:
        project = as_text(row.get("project_code"))
        version = as_text(row.get("bom_version"))
        current = latest.get(project)
        if current is None or _version_key(version) > _version_key(current):
            latest[project] = version

    out: List[BomLink] = []
    for row in raw:
        project = as_text(row.get("project_code"))
        version = as_text(row.get("bom_version"))
        if latest.get(project) != version:
            continue
        qty = as_decimal(row.get("qty_bom"))
        if qty is None:
            continue
        parent = as_text(row.get("parent_pn"))
        child = as_text(row.get("bom_pn"))
        if not parent or not child:
            continue
        out.append(
            BomLink(
                project_code=project,
                parent_pn=parent,
                bom_pn=child,
                bom_version=version,
                qty_bom=float(qty),
                scrap_rate=float(as_decimal(row.get("scrap_rate"), 0) or 0),
                alt_group=as_text(row.get("alt_group")),
                alt_priority=as_int(row.get("alt_priority")),
                material_phase=as_text(row.get("material_phase")),
                pcba_part_no=as_text(row.get("pcba_part_no")),
                top_pn=as_text(row.get("top_pn")),
                machine_model=as_text(row.get("machine_model")),
            )
        )
    return out


def load_plans(db: Database, cfg: RunConfig) -> List[PlanRow]:
    """只读 Plan Input（规划书：MRP 以 Plan Input 作为需求输入）。"""
    params: List[Any] = ["Plan Input", cfg.scope_start, cfg.scope_end]
    where = "WHERE ItemType = ? AND BucketStart BETWEEN ? AND ?"
    if cfg.project_scope:
        where += " AND ProjectCode IN (%s)" % ",".join("?" for _ in cfg.project_scope)
        params.extend(cfg.project_scope)

    rows = db.query(
        """
        SELECT Id AS id, ProjectCode AS project_code, ModelDpMrp AS model_dp_mrp,
               SalesForecastPlant AS sales_forecast_plant, Pc AS pc, RdZhPc AS rd_zh_pc,
               MajorModel AS major_model, ItemType AS item_type, BucketStart AS bucket_start,
               PlanQty AS plan_qty, TotalCycle AS total_cycle
        FROM dbo.mrp_production_plan
        %s
        ORDER BY ProjectCode, BucketStart
        """ % where,
        params,
    )

    out: List[PlanRow] = []
    for row in rows:
        bucket = row.get("bucket_start")
        if not isinstance(bucket, _dt.date):
            continue
        qty = as_decimal(row.get("plan_qty"), 0) or 0
        if float(qty) == 0:
            continue
        out.append(
            PlanRow(
                id=str(row.get("id")),
                project_code=as_text(row.get("project_code")),
                project_name=as_text(row.get("model_dp_mrp")),
                plant=as_text(row.get("sales_forecast_plant")),
                line="",
                process="",
                process_cycle=float(as_decimal(row.get("total_cycle"), 0) or 0),
                item_type=as_text(row.get("item_type")),
                week_start=bucket - _dt.timedelta(days=bucket.weekday()),
                plan_qty=float(qty),
                pc=as_text(row.get("pc")),
                pm=as_text(row.get("rd_zh_pc")),
                product_group=as_text(row.get("major_model")),
            )
        )
    return out


def load_stock(db: Database, snapshot: Optional[_dt.date]) -> List[StockRow]:
    """取快照日当天或之前最近一次导入的库存与在途。"""
    batch = db.scalar(
        """
        SELECT TOP 1 upload_batch
        FROM dbo.mrp_stock_opo
        WHERE (? IS NULL OR import_date <= ?)
        ORDER BY import_date DESC, updated_at DESC
        """,
        [snapshot, snapshot],
    )
    if not batch:
        return []

    rows = db.query(
        """
        SELECT material_no, plant, stock_summary, stock_qty, reserved_qty,
               in_transit_qty, eta_date
        FROM dbo.mrp_stock_opo
        WHERE upload_batch = ?
        """,
        [batch],
    )
    out: List[StockRow] = []
    for row in rows:
        material_no = as_text(row.get("material_no"))
        if not material_no:
            continue
        summary = as_decimal(row.get("stock_summary"))
        if summary is None:
            stock = as_decimal(row.get("stock_qty"), 0) or 0
            reserved = as_decimal(row.get("reserved_qty"), 0) or 0
            summary = stock - reserved
        eta = row.get("eta_date")
        out.append(
            StockRow(
                material_no=material_no,
                plant=as_text(row.get("plant")),
                stock_summary=float(summary or 0),
                in_transit=float(as_decimal(row.get("in_transit_qty"), 0) or 0),
                eta_date=eta if isinstance(eta, _dt.date) else None,
            )
        )
    return out


def load_routing(db: Database, projects: List[str]) -> List[RoutingRow]:
    where = ""
    params: List[Any] = []
    if projects:
        where = " WHERE project_code IN (%s)" % ",".join("?" for _ in projects)
        params = list(projects)
    rows = db.query(
        """
        SELECT project_code, pc, prev_process, main_process, process_end_part,
               cycle_weeks, machine_model
        FROM dbo.mrp_routing
        %s
        """ % where,
        params,
    )
    out: List[RoutingRow] = []
    seen: Set[tuple] = set()
    for row in rows:
        key = (
            as_text(row.get("project_code")),
            as_text(row.get("prev_process")),
            as_text(row.get("main_process")),
            as_text(row.get("process_end_part")),
        )
        if key in seen:
            continue
        seen.add(key)
        out.append(
            RoutingRow(
                project_code=key[0],
                pc=as_text(row.get("pc")),
                prev_process=key[1],
                main_process=key[2],
                process_end_part=key[3],
                cycle_weeks=normalize_cycle_weeks(
                    float(as_decimal(row.get("cycle_weeks"), 0) or 0)
                ),
                machine_model=as_text(row.get("machine_model")),
            )
        )
    return out


def load_yields(db: Database, projects: List[str]) -> List[Tuple[str, _dt.date, float]]:
    """读按周良率（mrp_routing 日期列展开为 bucket_start + yield_rate）。"""
    where = " WHERE bucket_start IS NOT NULL"
    params: List[Any] = []
    if projects:
        where += " AND project_code IN (%s)" % ",".join("?" for _ in projects)
        params = list(projects)
    rows = db.query(
        """
        SELECT project_code, bucket_start, yield_rate
        FROM dbo.mrp_routing
        %s
        """ % where,
        params,
    )
    out: List[Tuple[str, _dt.date, float]] = []
    for row in rows:
        day = row.get("bucket_start")
        if not isinstance(day, _dt.date):
            continue
        rate = as_decimal(row.get("yield_rate"))
        if rate is None:
            continue
        out.append((as_text(row.get("project_code")), day, float(rate)))
    return out


# ---------------------------------------------------------------- 派生
def build_indexes(data: InputData) -> None:
    """建 children / root_pn / low_level 三个索引。"""
    children: Dict[tuple, List[BomLink]] = defaultdict(list)
    for link in data.bom:
        if not link.parent_pn or not link.bom_pn:
            continue
        children[(link.project_code, link.parent_pn)].append(link)
    # 替代组内按优先级升序，展开时先取优先级高的
    for links in children.values():
        links.sort(key=lambda x: (x.alt_priority if x.alt_priority is not None else 999, x.bom_pn))
    data.children = dict(children)

    # 低层码 = MIN(该物料作为 BOM料号 出现时的展开层级)，即同一物料多层出现时取最浅层级
    # 必须**从根件开始**算：从中间层当 0 层会得到偏小的错误层级
    low: Dict[str, int] = {}
    for project_code in {p for (p, _) in children.keys()}:
        parents = {parent for (proj, parent) in children.keys() if proj == project_code}
        childs = {link.bom_pn for link in data.bom if link.project_code == project_code}
        for root in sorted(parents - childs):
            _walk_level(project_code, root, 0, children, low, set())
    data.low_level = low

    # 根件：在某项目里是 parent 但从未作为 bom_pn 出现
    for project_code in {p for (p, _) in children.keys()}:
        all_parents = {parent for (proj, parent) in children.keys() if proj == project_code}
        all_children = {link.bom_pn for link in data.bom if link.project_code == project_code}
        roots = sorted(all_parents - all_children)
        if not roots:
            continue
        # 优先用 top_pn 指定的那个
        tops = {link.top_pn for link in data.bom
                if link.project_code == project_code and link.top_pn}
        pick = next((r for r in roots if r in tops), roots[0])
        data.root_pn[project_code] = pick


def _walk_level(project_code: str, material_no: str, level: int,
                children: Dict[tuple, List[BomLink]], out: Dict[str, int],
                visiting: Set[str], depth: int = 0) -> None:
    """深度优先算低层码：同一物料多层出现时保留**最浅**层级。防环（BOM 循环引用会死循环）。"""
    if depth > 30 or material_no in visiting:
        return
    visiting.add(material_no)
    for link in children.get((project_code, material_no), []):
        child = link.bom_pn
        next_level = level + 1
        if child not in out or next_level < out[child]:
            out[child] = next_level
        _walk_level(project_code, child, next_level, children, out, visiting, depth=depth + 1)
    visiting.discard(material_no)
