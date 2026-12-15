# -*- coding: utf-8 -*-
"""建表：只读 sql/mrp_schema.sql，不在这里另写一份 DDL。"""

from __future__ import annotations

import os
from typing import Dict, List

from .config import PathConfig
from .db import Database, run_sql_script

# 15 张表（顺序即依赖顺序，仅供自检比对）
MRP_TABLES: List[str] = [
    # 输入 6 张
    "mrp_import_batch",
    "mrp_item",
    "mrp_bom",
    "mrp_production_plan",
    "mrp_stock_opo",
    "mrp_routing",
    # 输出 9 张
    "mrp_run",
    "mrp_demand",
    "mrp_supply",
    "mrp_netting",
    "mrp_pegging",
    "mrp_result",
    "mrp_purchase_suggestion",
    "mrp_production_suggestion",
    "mrp_exception",
]


def init_schema(db: Database, paths: PathConfig) -> Dict[str, object]:
    """执行建表脚本（幂等，全部 IF OBJECT_ID IS NULL）。"""
    sql_path = paths.schema_sql
    if not os.path.exists(sql_path):
        raise FileNotFoundError("建表脚本不存在：%s" % sql_path)
    executed = run_sql_script(db, sql_path)
    existing = existing_tables(db)
    return {
        "sqlFile": sql_path,
        "statements": len(executed),
        "tables": existing,
        "missing": [t for t in MRP_TABLES if t not in existing],
    }


def existing_tables(db: Database) -> List[str]:
    rows = db.query(
        "SELECT name FROM sys.tables WHERE name IN (%s) ORDER BY name"
        % ",".join("?" for _ in MRP_TABLES),
        MRP_TABLES,
    )
    return [str(r.get("name")) for r in rows]
