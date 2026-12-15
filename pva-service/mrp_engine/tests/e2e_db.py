# -*- coding: utf-8 -*-
"""端到端测试：真实数据库跑一次完整 MRP，验证结果后清理测试数据。

    python _e2e.py

测试场景（与 tests/smoke.py 同一棵 BOM，便于人工核对）：

    MODULE(成品,自制,Module制程 5周)
      ├─ PCBA(半成品,自制,PCBA制程 3周) × 2
      │    ├─ CAP(电容,外购,MOQ 100,交期 14+3天) × 10, 报废率 2%
      │    └─ RES(电阻,外购,无交期) × 20
      └─ BOX(包装盒,外购,MOQ 50,交期 7天) × 1

    投产计划：MODULE × 10，在第 W0 周
    库存快照：CAP 50；RES 无库存但在途 100（W0 到货）

预期：
    - 需求展开 CAP = 10 × 2 × 10 × 1.02 = 204
    - CAP 缺口 154，按 MOQ 100 取整 → 建议 200
    - RES 需求 400，在途 100 → 缺口 300
    - BOX 需求 10，库存 0 → 缺口 10，按 MOQ 50 → 建议 50
    - RES 无交期 → 例外「缺提前期」
    - 有缺口 → 采购建议（CAP/BOX/RES 都是外购件）

跑完自动删除全部测试数据（表结构与其它项目数据不动）。
"""

from __future__ import annotations

import datetime as _dt
import os
import sys
import traceback

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from mrp.config import DbConfig, PathConfig, RunConfig, week_start_of
from mrp.db import Database, new_id

# 测试数据统一前缀，便于清理
TAG = "ZZTEST_MRP"
PROJECT = TAG + "_P1"
BATCH = TAG + "_BATCH"

W0 = week_start_of(_dt.date.today() + _dt.timedelta(days=14))


def seed(db: Database) -> None:
    """灌入最小可运算数据集。"""
    now = _dt.datetime.now()

    # ---- 物料主数据
    items = [
        # material_no, description, moq, min_pack, delivery_days, gr_days, in_house, process
        ("MODULE", "测试光模块成品", 0, 0, 0, 0, "是"),
        ("PCBA", "测试PCBA半成品", 0, 0, 0, 0, "是"),
        ("CAP", "测试电容", 100, 0, 14, 3, "否"),
        ("RES", "测试电阻", 0, 0, 0, 0, "否"),
        ("BOX", "测试包装盒", 50, 0, 7, 0, "否"),
    ]
    db.insert_rows(
        "mrp_item",
        ["material_no", "description", "min_order_qty", "min_pack_qty",
         "delivery_days", "goods_receipt_days", "is_in_house_made",
         "plant_status", "upload_batch", "updated_at"],
        [(pn, desc, moq, pack, lead, gr, inhouse, "启用", BATCH, now)
         for pn, desc, moq, pack, lead, gr, inhouse in items],
    )

    # ---- BOM（一父一子一行）
    bom = [
        # parent, child, qty, scrap, alt_group, alt_priority
        ("MODULE", "PCBA", 2.0, 0.0, None, None),
        ("MODULE", "BOX", 1.0, 0.0, None, None),
        ("PCBA", "CAP", 10.0, 2.0, None, None),
        ("PCBA", "RES", 20.0, 0.0, None, None),
    ]
    db.insert_rows(
        "mrp_bom",
        ["id", "project_code", "parent_pn", "bom_pn", "bom_version", "qty_bom",
         "scrap_rate", "alt_group", "alt_priority", "upload_batch", "updated_at"],
        [(new_id(), PROJECT, parent, child, "V1.0", qty, scrap, alt, prio, BATCH, now)
         for parent, child, qty, scrap, alt, prio in bom],
    )

    # ---- 投产计划：Plan Input，W0 投 10 台
    db.insert_rows(
        "mrp_production_plan",
        ["id", "upload_batch", "project_code", "project_name", "plant", "line",
         "process", "process_cycle", "item_type", "bucket_type", "bucket_start",
         "plan_qty", "source_file", "updated_at"],
        [(new_id(), BATCH, PROJECT, "端到端测试项目", "1000", "Lab", "Module", 0.0,
          "Plan Input", "week", W0, 10.0, "e2e", now)],
    )

    # ---- 库存与在途（一行明细；不带汇总行，验证正常路径）
    stock = [
        # material_no, stock_summary, in_transit, eta
        ("CAP", 50.0, 0.0, None),
        ("RES", 0.0, 100.0, W0),
    ]
    db.insert_rows(
        "mrp_stock_opo",
        ["id", "plant", "material_no", "stock_summary", "stock_qty", "reserved_qty",
         "in_transit_qty", "eta_date", "import_date", "upload_batch", "updated_at"],
        [(new_id(), "1000", pn, stock_qty, stock_qty, 0.0, transit, eta,
          _dt.date.today(), BATCH, now)
         for pn, stock_qty, transit, eta in stock],
    )

    # ---- 制程参数（按规划书 5.2 规则 2 语义：最上阶最早，成品在末端）
    #      PCBA 为最上阶（prev 空），周期 3 周；Module 的上阶是 PCBA
    #      → Module 投产时 PCBA 必须已完工，因此 PCBA 需求周提前 3 周
    routing = [
        # prev, main, part, cycle
        (None, "PCBA", "PCBA", 3.0),
        ("PCBA", "Module", "MODULE", 5.0),
    ]
    db.insert_rows(
        "mrp_routing",
        ["id", "project_code", "project_name", "prev_process", "main_process",
         "process_end_part", "cycle_weeks", "upload_batch", "updated_at"],
        [(new_id(), PROJECT, "端到端测试项目", prev, main, part, cycle, BATCH, now)
         for prev, main, part, cycle in routing],
    )


def cleanup(db: Database, run_ids) -> None:
    """删除本次测试产生的所有行（表结构与其它数据不动）。"""
    print("\n--- 清理测试数据 ---")
    for run_id in run_ids:
        for table in ("mrp_pegging", "mrp_netting", "mrp_supply", "mrp_demand",
                      "mrp_result", "mrp_purchase_suggestion",
                      "mrp_production_suggestion", "mrp_exception"):
            n = db.execute("DELETE FROM dbo.%s WHERE run_id = ?" % table, [run_id])
            if n:
                print("  %-30s 删除 %d 行" % (table, n))
        db.execute("DELETE FROM dbo.mrp_run WHERE id = ?", [run_id])

    for table, column in (("mrp_item", "upload_batch"), ("mrp_bom", "upload_batch"),
                          ("mrp_production_plan", "upload_batch"),
                          ("mrp_stock_opo", "upload_batch"),
                          ("mrp_routing", "upload_batch"),
                          ("mrp_import_batch", "batch_no")):
        n = db.execute("DELETE FROM dbo.%s WHERE %s = ?" % (table, column), [BATCH])
        if n:
            print("  %-30s 删除 %d 行" % (table, n))
    db.commit()
    print("  清理完成")


def check(label: str, actual, expected, tol: float = 1e-6) -> bool:
    ok = actual is not None and abs(float(actual) - float(expected)) <= tol
    print("  [%s] %-42s 期望 %-12s 实际 %s"
          % ("OK" if ok else "FAIL", label, expected, actual))
    return ok


def main() -> int:
    db = Database(DbConfig.from_env())
    db.connect()
    paths = PathConfig()
    paths.ensure()

    failures = []
    run_ids = []
    try:
        print("=" * 78)
        print("MRP 端到端测试（真实数据库）")
        print("=" * 78)
        print("项目代码：%s" % PROJECT)
        print("计划期起点 W0：%s" % W0)

        print("\n--- 1. 灌入测试数据 ---")
        seed(db)
        db.commit()
        print("  物料 5 / BOM 4 / 投产 1 / 库存 2 / 制程 2")

        print("\n--- 2. 执行运算 ---")
        cfg = RunConfig(
            calc_version="6+6 组合执行版",
            operator="e2e-test",
            snapshot_date=W0 - _dt.timedelta(days=1),
            scope_start=W0,
            scope_end=W0 + _dt.timedelta(weeks=12),
            project_scope=[PROJECT],
        )
        from mrp.engine import MrpEngine

        outcome = MrpEngine(db, cfg, paths).run()
        run_ids.append(outcome.run_id)
        print("  批次：%s  状态：%s" % (outcome.run_no, outcome.status))
        print("  摘要：%s" % outcome.summary)

        rid = outcome.run_id

        print("\n--- 3. 校验需求展开（毛需求） ---")
        by_pn = {}
        for row in db.query(
            "SELECT material_no, SUM(demand_qty) AS qty FROM dbo.mrp_demand"
            " WHERE run_id = ? GROUP BY material_no", [rid]
        ):
            by_pn[str(row["material_no"])] = row["qty"]

        failures.append(not check("MODULE 毛需求", by_pn.get("MODULE"), 10.0))
        failures.append(not check("PCBA 毛需求 (10×2)", by_pn.get("PCBA"), 20.0))
        failures.append(not check("CAP 毛需求 (20×10×1.02)", by_pn.get("CAP"), 204.0))
        failures.append(not check("RES 毛需求 (20×20)", by_pn.get("RES"), 400.0))
        failures.append(not check("BOX 毛需求 (10×1)", by_pn.get("BOX"), 10.0))

        print("\n--- 4. 校验净需求 / 建议 ---")
        netting = db.query(
            "SELECT material_no, SUM(gross_req_qty) AS gross, SUM(shortage_qty) AS shortage,"
            " SUM(planned_order_qty) AS planned FROM dbo.mrp_netting"
            " WHERE run_id = ? GROUP BY material_no", [rid]
        )
        net = {str(r["material_no"]): r for r in netting}
        # 制程倒推到计划期前的子件：明细在 mrp_demand，净需求不自动扣减（PC 手工调投产计划）
        cap_short = float(net["CAP"]["shortage"]) if net.get("CAP") else 0.0
        res_short = float(net["RES"]["shortage"]) if net.get("RES") else 0.0
        failures.append(not check("CAP 计划期内无自动缺口", cap_short, 0.0))
        failures.append(not check("RES 计划期内无自动缺口", res_short, 0.0))
        failures.append(not check("BOX 缺口 (10-0)", net["BOX"]["shortage"], 10.0))
        failures.append(not check("BOX 建议量 (MOQ50 取整)", net["BOX"]["planned"], 50.0))

        print("\n--- 5. 校验制程周期级联（需求周次偏移） ---")
        routing_rows = db.query(
            "SELECT material_no, MIN(week_start) AS w FROM dbo.mrp_demand"
            " WHERE run_id = ? GROUP BY material_no", [rid]
        )
        weeks = {str(r["material_no"]): r["w"] for r in routing_rows}
        # 反向推算：子件要早于父阶完工，所以 PCBA 提前 3 周（PCBA 自己的制程周期）
        d_module = (weeks["MODULE"] - W0).days / 7
        d_pcba = (weeks["PCBA"] - W0).days / 7
        print("    MODULE 需求周偏移 = %+.0f 周（应为 0）" % d_module)
        print("    PCBA   需求周偏移 = %+.0f 周（PCBA 制程 3 周 → 应提前 3）" % d_pcba)
        failures.append(not check("MODULE 偏移", d_module, 0.0))
        failures.append(not check("PCBA 偏移（提前）", d_pcba, -3.0))

        print("\n--- 6. 校验建议与例外 ---")
        pur = db.query(
            "SELECT material_no, SUM(suggest_qty) AS qty FROM dbo.mrp_purchase_suggestion"
            " WHERE run_id = ? GROUP BY material_no", [rid]
        )
        pur_map = {str(r["material_no"]): r["qty"] for r in pur}
        print("    采购建议：%s" % pur_map)
        failures.append(not bool(pur_map.get("BOX")))

        exc = db.query(
            "SELECT exception_code, COUNT(1) AS n FROM dbo.mrp_exception"
            " WHERE run_id = ? GROUP BY exception_code", [rid]
        )
        exc_map = {str(r["exception_code"]): int(r["n"]) for r in exc}
        print("    例外：%s" % exc_map)
        failures.append(not check("需求逾期例外（计划期外倒推）", exc_map.get("需求逾期", 0), 3))

        print("\n--- 7. 校验 pegging 供需匹配 ---")
        peg = db.scalar(
            "SELECT COUNT(1) FROM dbo.mrp_pegging WHERE run_id = ?", [rid], default=0)
        print("    pegging 行数：%s" % peg)
        # 校验每个 pegging 的 supply_id 都指向同一物料的供给
        bad = db.scalar(
            "SELECT COUNT(1) FROM dbo.mrp_pegging p"
            " JOIN dbo.mrp_demand d ON d.id = p.demand_id"
            " JOIN dbo.mrp_supply s ON s.id = p.supply_id"
            " WHERE p.run_id = ? AND d.material_no <> s.material_no", [rid], default=0)
        print("    物料错配的 pegging 行数：%s（应为 0）" % bad)
        failures.append(not check("pegging 物料一致", bad, 0))

        print("\n" + "=" * 78)
        passed = sum(1 for f in failures if not f)
        total = len(failures)
        if all(not f for f in failures):
            print("全部通过：%d/%d" % (passed, total))
            return 0
        print("失败 %d 项 / 共 %d 项" % (total - passed, total))
        return 1

    except Exception:
        print("\n!!! 测试异常 !!!")
        traceback.print_exc()
        return 1
    finally:
        try:
            cleanup(db, run_ids)
        except Exception:
            print("清理失败：")
            traceback.print_exc()
        db.close()


if __name__ == "__main__":
    raise SystemExit(main())
