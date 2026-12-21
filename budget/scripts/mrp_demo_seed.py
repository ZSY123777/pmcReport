# -*- coding: utf-8 -*-
"""UI 验证用临时数据：插入一个 DEMO 运算批次（含 item/result/netting），用完必须跑 --clean 删除。

用法：
    python budget/scripts/mrp_demo_seed.py          # 插入
    python budget/scripts/mrp_demo_seed.py --clean  # 删除
"""
import datetime
import os
import sys
import uuid

import pyodbc

RUN_NO = "DEMO20261216-001"
CONN = (
    "DRIVER={ODBC Driver 17 for SQL Server};SERVER=10.168.0.104,1433;"
    "DATABASE=ProjMTR;UID=ProjmtrUser;PWD=ProjmtrUser2025;Encrypt=no;TrustServerCertificate=yes"
)

# 物料：编码 / 名称 / 单位 / 物料组 / 自制 / level / parent
ITEMS = [
    ("PN-100001", "整机主控板组件 Assembly", "PCS", "半成品", "是", 1, None, 45, 3),
    ("PN-200002", "电源模块 Power Module 12V", "PCS", "半成品", "否", 2, "PN-100001", 30, 2),
    ("PN-300003", "贴片电容 0402 100nF", "PCS", "电子料", "否", 3, "PN-200002", 14, 1),
    ("PN-300004", "贴片电阻 0402 10K", "PCS", "电子料", "否", 3, "PN-200002", 14, 1),
    ("PN-300005", "铝合金外壳 Housing", "SET", "结构件", "是", 2, "PN-100001", 21, 2),
    ("PN-400006", "排线 FPC 20P", "PCS", "电子料", "否", 3, "PN-200002", 18, 1),
    ("PN-400007", "螺丝 M2x6 十字", "PCS", "辅料", "否", 3, "PN-100001", 7, 1),
    ("PN-500008", "显示屏 5.5寸 LCD", "PCS", "电子料", "否", 2, "PN-100001", 35, 2),
]

# 每周（相对首周偏移）毛需求
DEMAND = {
    "PN-100001": [0, 800, 1200, 900, 1500, 600, 1000, 800, 700, 900, 600, 500],
    "PN-200002": [0, 820, 1250, 950, 1560, 620, 1040, 830, 720, 930, 620, 520],
    "PN-300003": [0, 16400, 25000, 19000, 31200, 12400, 20800, 16600, 14400, 18600, 12400, 10400],
    "PN-300004": [0, 8200, 12500, 9500, 15600, 6200, 10400, 8300, 7200, 9300, 6200, 5200],
    "PN-300005": [0, 810, 1230, 930, 1520, 610, 1020, 810, 710, 910, 610, 510],
    "PN-400006": [0, 820, 1250, 950, 1560, 620, 1040, 830, 720, 930, 620, 520],
    "PN-400007": [0, 4000, 6000, 4500, 7500, 3000, 5000, 4000, 3500, 4500, 3000, 2500],
    "PN-500008": [0, 810, 1230, 930, 1520, 610, 1020, 810, 710, 910, 610, 510],
}
ON_HAND = {
    "PN-100001": 320,
    "PN-200002": 90,
    "PN-300003": 24000,
    "PN-300004": 5200,
    "PN-300005": 140,
    "PN-400006": 300,
    "PN-400007": 2600,
    "PN-500008": 60,
}


def monday():
    d = datetime.date.today()
    return d - datetime.timedelta(days=d.weekday())


def clean(cur):
    cur.execute("SELECT CAST(id AS NVARCHAR(36)) FROM dbo.mrp_run WHERE run_no = ?", RUN_NO)
    row = cur.fetchone()
    if not row:
        print("no demo run, nothing to clean")
        return
    rid = row[0]
    for t in ("mrp_netting", "mrp_result", "mrp_exception", "mrp_demand",
              "mrp_supply", "mrp_pegging", "mrp_purchase_suggestion",
              "mrp_production_suggestion"):
        cur.execute("DELETE FROM dbo.%s WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)" % t, rid)
    cur.execute("DELETE FROM dbo.mrp_run WHERE run_no = ?", RUN_NO)
    codes = [i[0] for i in ITEMS]
    cur.executemany("DELETE FROM dbo.mrp_item WHERE material_no = ?", [(c,) for c in codes])
    print("cleaned demo run + items")


def seed(cur):
    clean(cur)
    w0 = monday()
    run_id = str(uuid.uuid4())
    now = datetime.datetime.now()
    cur.execute(
        "INSERT INTO dbo.mrp_run (id, run_no, calc_version, run_type, run_date, snapshot_date,"
        " scope_start, scope_end, status, operator, started_at, finished_at)"
        " VALUES (CAST(? AS UNIQUEIDENTIFIER), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        run_id, RUN_NO, "6+6 组合执行版", "全量", now, now.date(), w0,
        w0 + datetime.timedelta(weeks=11), "完成", "demo-seed", now, now,
    )

    for code, name, unit, grp, made, lvl, parent, deliv, gr in ITEMS:
        cur.execute(
            "INSERT INTO dbo.mrp_item (material_no, description, base_unit, material_group,"
            " is_in_house_made, delivery_days, goods_receipt_days, plant_status)"
            " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            code, name, unit, grp, made, deliv, gr, "启用",
        )

    for code, name, unit, grp, made, lvl, parent, deliv, gr in ITEMS:
        weeks = DEMAND[code]
        stock = ON_HAND[code]
        opening = stock
        for i, gross in enumerate(weeks):
            ws = w0 + datetime.timedelta(weeks=i)
            if gross == 0 and i > 0:
                continue
            supply = 0
            if i == 2 and code in ("PN-300003", "PN-500008"):
                supply = int(gross * 0.35)
            net = max(0, gross - supply - opening) if gross else 0
            ending = opening + supply - gross
            gap = max(0, -ending)
            if ending < 0:
                ending = 0
            planned = net
            cur.execute(
                "INSERT INTO dbo.mrp_netting (run_id, material_no, week_start, level,"
                " opening_inventory, gross_req_qty, supply_qty, net_req_qty, planned_order_qty,"
                " ending_inventory, shortage_qty)"
                " VALUES (CAST(? AS UNIQUEIDENTIFIER), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                run_id, code, ws, lvl, opening, gross, supply, net, planned, ending, gap,
            )
            cur.execute(
                "INSERT INTO dbo.mrp_result (run_id, material_no, description, low_level_code,"
                " week_start, bucket_kind, gross_req_qty, on_hand_qty, in_transit_qty, supply_qty,"
                " gap_qty, suggested_qty, parent_material_no, project_code, action_type, exception_code)"
                " VALUES (CAST(? AS UNIQUEIDENTIFIER), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                run_id, code, name, lvl, ws, "week", gross, opening if i == 0 else 0, 0,
                supply, gap, planned, parent, "PRJ-A100", "采购" if made == "否" else "自制",
                "缺料" if gap > 0 else None,
            )
            opening = ending

    cur.execute(
        "INSERT INTO dbo.mrp_exception (run_id, material_no, week_start, exception_code, severity, message, created_at)"
        " VALUES (CAST(? AS UNIQUEIDENTIFIER), ?, ?, ?, ?, ?, ?)",
        run_id, "PN-500008", w0 + datetime.timedelta(weeks=4), "需求逾期", "高",
        "该物料交期 35 天，第 4 周需求无法按时到料", now,
    )
    print("seeded run", RUN_NO, "id", run_id)


def main():
    conn = pyodbc.connect(CONN)
    cur = conn.cursor()
    if "--clean" in sys.argv:
        clean(cur)
    else:
        seed(cur)
    conn.commit()
    conn.close()


if __name__ == "__main__":
    main()
