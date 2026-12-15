# -*- coding: utf-8 -*-
"""原始数据清洗 —— 规划书 5.2「原始数据清洗」。

核心只有一件事：**剔除物料号为空的工厂小计 / 全局合计行**。
这些行在原始表里紧跟在明细行之后，数值是上方明细的合计；
一旦入库，同一批库存与在途会被重复计入供给，缺口就全部消失了。

同时做列名 strip、工厂/库位校验、以及清洗前后的行数与合计对账。
"""

from __future__ import annotations

import datetime as _dt
import os
from dataclasses import dataclass, field
from typing import Any, Dict, List, Optional, Tuple

from .db import as_decimal, as_text

# 输入表中「物料号」可能出现的列名（含常见错别字/空格变体）
MATERIAL_NO_ALIASES = (
    "物料号",
    "物料编号",
    "物料",
    "MaterialNo",
    "Material No",
    "Material",
    "material_no",
)

# 库存与在途合并表里，可用于对账的数值列
STOCK_SUMMARY_ALIASES = ("库存汇总", "StockSummary", "stock_summary")
IN_TRANSIT_ALIASES = ("在途数量", "InTransitQty", "in_transit_qty")


@dataclass
class CleanResult:
    raw_rows: int = 0
    kept_rows: int = 0
    dropped_rows: int = 0
    dropped: List[Dict[str, Any]] = field(default_factory=list)
    stock_sum_raw: Optional[float] = None
    stock_sum_kept: Optional[float] = None
    in_transit_raw: Optional[float] = None
    in_transit_kept: Optional[float] = None
    warnings: List[str] = field(default_factory=list)

    @property
    def balanced(self) -> Optional[bool]:
        """保留行合计是否等于原始合计；无法对账时返回 None。"""
        if self.stock_sum_raw is None or self.stock_sum_kept is None:
            return None
        return abs(self.stock_sum_raw - self.stock_sum_kept) < 0.01

    def summary_line(self) -> str:
        parts = [
            "原始 %d 行 → 保留 %d 行 → 剔除 %d 行"
            % (self.raw_rows, self.kept_rows, self.dropped_rows)
        ]
        if self.stock_sum_raw is not None:
            parts.append(
                "库存汇总 原始 %s / 保留 %s"
                % (_fmt(self.stock_sum_raw), _fmt(self.stock_sum_kept))
            )
        if self.balanced is False:
            parts.append("⚠ 合计对不上，请核对是否误删明细行")
        return "；".join(parts)

    def to_dict(self) -> Dict[str, Any]:
        return {
            "rawRows": self.raw_rows,
            "keptRows": self.kept_rows,
            "droppedRows": self.dropped_rows,
            "dropped": self.dropped[:200],
            "stockSumRaw": self.stock_sum_raw,
            "stockSumKept": self.stock_sum_kept,
            "inTransitRaw": self.in_transit_raw,
            "inTransitKept": self.in_transit_kept,
            "balanced": self.balanced,
            "warnings": self.warnings,
        }


def _fmt(value: Optional[float]) -> str:
    if value is None:
        return "-"
    return "{:,.4f}".format(value).rstrip("0").rstrip(".")


# ---------------------------------------------------------------- 列名处理
def normalize_columns(columns: List[Any]) -> List[str]:
    """去掉列名首尾空格与不可见字符；重名时补序号，避免 pandas/openpyxl 丢列。"""
    out: List[str] = []
    seen: Dict[str, int] = {}
    for raw in columns:
        name = str(raw).replace("\u3000", " ").replace("\xa0", " ").strip()
        name = " ".join(name.split())
        if not name:
            name = "未命名列"
        if name in seen:
            seen[name] += 1
            name = "%s_%d" % (name, seen[name])
        else:
            seen[name] = 0
        out.append(name)
    return out


def find_column(columns: List[str], aliases: Tuple[str, ...]) -> Optional[str]:
    """按别名找列名：先精确（忽略大小写），再包含匹配。"""
    lowered = [c.lower() for c in columns]
    for alias in aliases:
        key = alias.lower()
        for idx, col in enumerate(lowered):
            if col == key:
                return columns[idx]
    for alias in aliases:
        key = alias.lower()
        for idx, col in enumerate(lowered):
            if key in col:
                return columns[idx]
    return None


# ---------------------------------------------------------------- 主流程
def clean_rows(
    columns: List[str],
    rows: List[Dict[str, Any]],
    *,
    require_plant: bool = False,
    require_location: bool = False,
) -> Tuple[List[Dict[str, Any]], CleanResult]:
    """清洗库存与在途合并表。

    :param columns: 已 normalize 的列名
    :param rows: 原始行（dict 或 list 顺序对齐 columns 的值）
    :param require_plant: 是否强制工厂非空
    :param require_location: 是否强制库位非空
    """
    result = CleanResult()
    material_col = find_column(columns, MATERIAL_NO_ALIASES)
    if material_col is None:
        raise ValueError(
            "找不到「物料号」列，现有列：%s" % ", ".join(columns[:20])
        )

    plant_col = find_column(columns, ("工厂", "Plant", "plant"))
    location_col = find_column(columns, ("库位", "StorageLocation", "storage_location"))
    stock_col = find_column(columns, STOCK_SUMMARY_ALIASES)
    transit_col = find_column(columns, IN_TRANSIT_ALIASES)

    kept: List[Dict[str, Any]] = []
    stock_kept = 0.0
    transit_kept = 0.0

    for idx, row in enumerate(rows):
        if isinstance(row, dict):
            record = dict(row)
        else:
            record = dict(zip(columns, row))
        result.raw_rows += 1

        material_no = as_text(record.get(material_col))
        if not material_no:
            result.dropped_rows += 1
            if len(result.dropped) < 200:
                result.dropped.append(
                    {
                        "rowIndex": idx + 2,  # Excel 行号（表头占 1 行）
                        "reason": "物料号为空（工厂小计 / 全局合计行）",
                        "stockSummary": _num_or_none(record.get(stock_col)) if stock_col else None,
                        "inTransit": _num_or_none(record.get(transit_col)) if transit_col else None,
                    }
                )
            continue

        if require_plant and plant_col and not as_text(record.get(plant_col)):
            result.dropped_rows += 1
            result.warnings.append("第 %d 行工厂为空，已剔除（物料号 %s）" % (idx + 2, material_no))
            continue
        if require_location and location_col and not as_text(record.get(location_col)):
            result.dropped_rows += 1
            result.warnings.append("第 %d 行库位为空，已剔除（物料号 %s）" % (idx + 2, material_no))
            continue

        record[material_col] = material_no
        kept.append(record)
        result.kept_rows += 1
        if stock_col:
            stock_kept += float(as_decimal(record.get(stock_col)) or 0)
        if transit_col:
            transit_kept += float(as_decimal(record.get(transit_col)) or 0)

    result.stock_sum_kept = stock_kept if stock_col else None
    result.in_transit_kept = transit_kept if transit_col else None

    # 原始合计 = 保留 + 被剔除（用同一列全量累加一次，便于对账）
    if stock_col:
        result.stock_sum_raw = sum(
            float(as_decimal((r if isinstance(r, dict) else dict(zip(columns, r))).get(stock_col)) or 0)
            for r in rows
        )
    if transit_col:
        result.in_transit_raw = sum(
            float(as_decimal((r if isinstance(r, dict) else dict(zip(columns, r))).get(transit_col)) or 0)
            for r in rows
        )

    if result.balanced is False:
        result.warnings.append(
            "库存汇总合计：原始 %s ≠ 保留 %s，差额 %s —— 请确认剔除的行确实都是汇总行"
            % (
                _fmt(result.stock_sum_raw),
                _fmt(result.stock_sum_kept),
                _fmt((result.stock_sum_raw or 0) - (result.stock_sum_kept or 0)),
            )
        )
    return kept, result


def _num_or_none(value: Any) -> Optional[float]:
    d = as_decimal(value)
    return None if d is None else float(d)


# ---------------------------------------------------------------- Excel 入口
def read_excel_rows(path: str, sheet: Optional[str] = None,
                    header_row: int = 1) -> Tuple[List[str], List[Dict[str, Any]]]:
    """读 xlsx/xls 首个 sheet（或指定 sheet）的全部行。

    只有 openpyxl 能用（不引入 pandas）；.xls 需先另存为 .xlsx。
    """
    if not os.path.exists(path):
        raise FileNotFoundError("文件不存在：%s" % path)
    if path.lower().endswith(".xls"):
        raise ValueError("不支持 .xls，请先用 Excel 另存为 .xlsx 再上传")

    import openpyxl

    wb = openpyxl.load_workbook(path, read_only=True, data_only=True)
    try:
        ws = wb[sheet] if sheet else wb[wb.sheetnames[0]]
        iterator = ws.iter_rows(values_only=True)
        columns: List[str] = []
        for _ in range(max(0, header_row - 1)):
            next(iterator, None)
        header = next(iterator, None)
        if header is None:
            return [], []
        columns = normalize_columns(list(header))
        rows: List[Dict[str, Any]] = []
        for values in iterator:
            if values is None:
                continue
            if all(v is None or str(v).strip() == "" for v in values):
                continue
            rows.append(dict(zip(columns, list(values) + [None] * (len(columns) - len(values)))))
        return columns, rows
    finally:
        wb.close()


def clean_excel(path: str, out_path: str = "", sheet: Optional[str] = None,
                header_row: int = 1) -> Dict[str, Any]:
    """清洗 Excel 并另存为 *_clean.xlsx，返回清洗报告。"""
    columns, rows = read_excel_rows(path, sheet=sheet, header_row=header_row)
    kept, result = clean_rows(columns, rows)

    if not out_path:
        base, ext = os.path.splitext(path)
        out_path = "%s_clean%s" % (base, ext or ".xlsx")
    _write_xlsx(out_path, columns, kept)

    report = result.to_dict()
    report["input"] = path
    report["output"] = out_path
    report["columns"] = columns
    report["summary"] = result.summary_line()
    report["cleanedAt"] = _dt.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    return report


def _write_xlsx(path: str, columns: List[str], rows: List[Dict[str, Any]]) -> None:
    import openpyxl

    wb = openpyxl.Workbook()
    ws = wb.active
    ws.title = "清洗结果"
    ws.append(columns)
    for row in rows:
        ws.append([row.get(c) for c in columns])
    wb.save(path)
    wb.close()


# ---------------------------------------------------------------- 通用列映射
# 把中文表头映射到 mrp_stock_opo 的库字段，供导入链路复用
STOCK_OPO_COLUMN_MAP: Dict[str, Tuple[str, ...]] = {
    "plant": ("工厂", "plant"),
    "material_no": MATERIAL_NO_ALIASES,
    "version": ("版次", "version"),
    "material_desc": ("物料描述", "material_desc"),
    "machine_model": ("机种", "machine_model"),
    "storage_location": ("库位", "storage_location"),
    "location_desc": ("库位描述", "location_desc"),
    "mes_qc_qty": ("MES质检库存", "mes_qc_qty"),
    "stock_qty": ("库存数量", "stock_qty"),
    "reserved_qty": ("预留数量", "reserved_qty"),
    "stock_summary": STOCK_SUMMARY_ALIASES,
    "intercompany_open_qty": ("在外订单-公司间", "在外订单公司间", "intercompany_open_qty"),
    "prpo_pending_qty": ("审核中的PRPO", "审核中的PR/PO", "prpo_pending_qty"),
    "rd_opr_qty": ("RD OPR", "RDOPR", "rd_opr_qty"),
    "po_executing_qty": ("执行中的PO", "po_executing_qty"),
    "unit_price": ("单价", "unit_price"),
    "shipped_qty": ("已发货数量", "shipped_qty"),
    "in_transit_qty": IN_TRANSIT_ALIASES,
    "so_open_qty": ("SO未清", "so_open_qty"),
}


def map_stock_opo_row(record: Dict[str, Any], columns: List[str]) -> Dict[str, Any]:
    """把一行原始记录映射成 mrp_stock_opo 的字段字典。"""
    out: Dict[str, Any] = {}
    for field_name, aliases in STOCK_OPO_COLUMN_MAP.items():
        col = find_column(columns, aliases)
        out[field_name] = record.get(col) if col else None
    return out
