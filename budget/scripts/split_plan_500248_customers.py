# -*- coding: utf-8 -*-
"""将计划输入 500248-2 拆成两套客户：677@70%、699&国际others@30%（仅销售预测+瓶颈物料乘比例）。"""
from __future__ import annotations

import math
import sys
from datetime import datetime
from typing import Any, Dict, List, Optional

sys.path.insert(0, r"d:\new\pmcReport\pva-service\mrp_engine")

from mrp.config import DbConfig
from mrp.db import Database, as_decimal, new_id, to_db


PROJECT = "500248-2"
SOURCE_KIND = "mps_project_long"
SUITE_ROW_SPAN = 15  # ExcelRow 15..29
CUSTOMER_A = "677"
CUSTOMER_B = "699&国际others"
FACTOR_A = 0.7
FACTOR_B = 0.3


def is_qty_metric(metric: Optional[str]) -> bool:
    m = (metric or "").strip()
    if not m:
        return False
    if m.startswith("销售预测"):
        return True
    return m == "瓶颈物料" or "瓶颈物料" in m


def scale_qty(value: Any, factor: float) -> Optional[float]:
    d = as_decimal(value)
    if d is None:
        return None
    v = float(d)
    if v == 0:
        return 0.0
    return float(math.floor(v * factor + 0.5))


def fmt_value_raw(plan_qty: Optional[float], old_raw: Any) -> Optional[str]:
    if plan_qty is None:
        return None
    if old_raw is None or str(old_raw).strip() == "":
        return None
    # 保持与原来类似的展示（整数不带小数）
    if abs(plan_qty - round(plan_qty)) < 1e-9:
        return str(int(round(plan_qty)))
    return str(plan_qty)


def apply_scale(row: Dict[str, Any], factor: float) -> None:
    if not is_qty_metric(row.get("Metric")):
        return
    pq = scale_qty(row.get("PlanQty"), factor)
    if pq is not None:
        row["PlanQty"] = pq
        row["ValueRaw"] = fmt_value_raw(pq, row.get("ValueRaw"))
    m = (row.get("Metric") or "").strip()
    if m.startswith("销售预测"):
        sq = scale_qty(row.get("SalesForecastQty"), factor)
        if sq is not None:
            row["SalesForecastQty"] = sq
    if "瓶颈物料" in m:
        bq = scale_qty(row.get("BottleneckQty"), factor)
        if bq is not None:
            row["BottleneckQty"] = bq


def clone_row(row: Dict[str, Any], suite_seq: int, row_offset: int, customer: str, factor: float) -> Dict[str, Any]:
    out = dict(row)
    out["Id"] = new_id()
    out["SuiteSeq"] = suite_seq
    anchor = int(row.get("SuiteAnchorExcelRow") or 0)
    if suite_seq == 0:
        out["SuiteAnchorExcelRow"] = anchor
    else:
        out["SuiteAnchorExcelRow"] = anchor + SUITE_ROW_SPAN
    if row.get("ExcelRow") is not None:
        out["ExcelRow"] = int(row["ExcelRow"]) + row_offset
    out["Customer"] = customer
    out["UpdatedAt"] = datetime.now()
    apply_scale(out, factor)
    return out


def main() -> int:
    db = Database(DbConfig.from_env())
    db.connect()
    file_id = db.scalar(
        "SELECT TOP 1 FileId FROM dbo.mrp_production_plan "
        "WHERE SourceKind = ? ORDER BY UploadTime DESC",
        [SOURCE_KIND],
    )
    if not file_id:
        print("没有计划输入文件")
        return 1

    cols = [r["name"] for r in db.query(
        "SELECT name FROM sys.columns WHERE object_id = OBJECT_ID('dbo.mrp_production_plan') "
        "ORDER BY column_id"
    )]
    col_sql = ", ".join(f"[{c}]" for c in cols)

    rows: List[Dict[str, Any]] = db.query(
        "SELECT * FROM dbo.mrp_production_plan "
        "WHERE SourceKind = ? AND FileId = ? AND ProjectCode = ? AND SuiteSeq = 0",
        [SOURCE_KIND, int(file_id), PROJECT],
    )
    if not rows:
        print(f"未找到 {PROJECT} SuiteSeq=0")
        return 1

    # 已有第二套则先删
    deleted = db.execute(
        "DELETE FROM dbo.mrp_production_plan "
        "WHERE SourceKind = ? AND FileId = ? AND ProjectCode = ? AND SuiteSeq = 1",
        [SOURCE_KIND, int(file_id), PROJECT],
    )
    if deleted:
        print(f"已删除既有 SuiteSeq=1 行 {deleted} 条")

    updates = 0
    inserts: List[List[Any]] = []

    for row in rows:
        rid = row["Id"]
        metric = row.get("Metric")
        if is_qty_metric(metric):
            scaled = dict(row)
            apply_scale(scaled, FACTOR_A)
            db.execute(
                "UPDATE dbo.mrp_production_plan SET Customer = ?, PlanQty = ?, ValueRaw = ?, "
                "SalesForecastQty = ?, BottleneckQty = ?, UpdatedAt = ? WHERE Id = ?",
                [
                    CUSTOMER_A,
                    scaled.get("PlanQty"),
                    scaled.get("ValueRaw"),
                    scaled.get("SalesForecastQty"),
                    scaled.get("BottleneckQty"),
                    datetime.now(),
                    rid,
                ],
            )
            updates += 1
        else:
            db.execute(
                "UPDATE dbo.mrp_production_plan SET Customer = ?, UpdatedAt = ? WHERE Id = ?",
                [CUSTOMER_A, datetime.now(), rid],
            )
            updates += 1

        new_row = clone_row(row, 1, SUITE_ROW_SPAN, CUSTOMER_B, FACTOR_B)
        inserts.append([to_db(new_row.get(c)) for c in cols])

    placeholders = ", ".join("?" for _ in cols)
    insert_sql = f"INSERT INTO dbo.mrp_production_plan ({col_sql}) VALUES ({placeholders})"
    batch = 200
    for i in range(0, len(inserts), batch):
        db.executemany(insert_sql, inserts[i : i + batch])

    db.commit()
    print(
        f"FileId={file_id} {PROJECT}: Suite0 -> {CUSTOMER_A} SF/BN×{FACTOR_A}, "
        f"Suite1 -> {CUSTOMER_B} SF/BN×{FACTOR_B}, 更新 {updates} 行, 新增 {len(inserts)} 行"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())