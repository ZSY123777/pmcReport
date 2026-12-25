# -*- coding: utf-8 -*-
"""离线自测：不连数据库，用内存数据跑通「展开 → 供给 → 扣减 → 建议」全链路。

    python -m tests.smoke

用途：改计算逻辑后快速验算，不需要 SQL Server。
"""

from __future__ import annotations

import datetime as _dt
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from mrp.config import RunConfig, week_start_of  # noqa: E402
from mrp.expansion import Expander  # noqa: E402
from mrp.netting import Netter, round_to_moq  # noqa: E402
from mrp.readers import (BomLink, InputData, Item, PlanRow, RoutingRow,  # noqa: E402
                         StockRow, build_indexes)
from mrp.routing import build_book  # noqa: E402
from mrp.suggestion import build_outputs  # noqa: E402
from mrp.supply import build_pool  # noqa: E402


W0 = week_start_of(_dt.date(2027, 1, 4))


def _cfg() -> RunConfig:
    return RunConfig(
        calc_version="6+6 组合执行版",
        snapshot_date=W0 - _dt.timedelta(days=1),
        scope_start=W0,
        scope_end=W0 + _dt.timedelta(weeks=12),
        operator="tester",
    )


def _data() -> InputData:
    """一棵小 BOM：MODULE → (PCBA 2, 包材 1)；PCBA → (电容 10, 电阻 20)。"""
    data = InputData()
    data.items = {
        "MODULE": Item("MODULE", "光模块成品", moq=0, in_house=True, process="Module"),
        "PCBA": Item("PCBA", "PCBA 半成品", moq=0, in_house=True, process="PCBA"),
        "CAP": Item("CAP", "电容", moq=100, delivery_days=14, goods_receipt_days=3,
                    manufacturer="Murata"),
        "RES": Item("RES", "电阻", moq=0, delivery_days=0, goods_receipt_days=0),
        "BOX": Item("BOX", "包装盒", moq=50, delivery_days=7),
    }
    data.bom = [
        BomLink("P1", "MODULE", "PCBA", "V1.0", 2.0, 0.0),
        BomLink("P1", "MODULE", "BOX", "V1.0", 1.0, 0.0),
        BomLink("P1", "PCBA", "CAP", "V1.0", 10.0, 2.0),   # 报废率 2%
        BomLink("P1", "PCBA", "RES", "V1.0", 20.0, 0.0),
    ]
    data.plans = [
        PlanRow("p1", "P1", "测试项目", "1000", "Lab", "Module", 0.0,
                "Plan Input", W0, 10.0),
    ]
    data.stock = [
        StockRow("CAP", "1000", stock_summary=50.0, in_transit=0.0, eta_date=None),
        StockRow("RES", "1000", stock_summary=0.0, in_transit=100.0, eta_date=W0),
    ]
    # 制程链（按规划书 5.2 规则 2 的语义：最上阶在时间上最早，成品在末端）
    #   PCBA 是最上阶（prev 为空），周期 3 周 → Module 的上阶是 PCBA，周期 5 周
    #   因此 Module 投产时，PCBA 必须已经做好 → PCBA 需求周要提前
    data.routing = [
        RoutingRow("P1", "张三", "", "PCBA", "PCBA", 3.0),
        RoutingRow("P1", "张三", "PCBA", "Module", "MODULE", 5.0),
    ]
    build_indexes(data)
    return data


class SmokeTest(unittest.TestCase):
    def setUp(self):
        self.cfg = _cfg()
        self.data = _data()
        self.book = build_book(self.data.routing, [("P1", W0, 90.0)])

    # ---------------------------------------------------------- 低层码
    def test_low_level_code(self):
        self.assertEqual(self.data.low_level.get("PCBA"), 1)
        self.assertEqual(self.data.low_level.get("CAP"), 2)
        self.assertEqual(self.data.root_pn.get("P1"), "MODULE")

    # ---------------------------------------------------------- 展开
    def test_expansion_qty(self):
        expander = Expander(self.data, self.book, self.cfg)
        result = expander.expand()

        by_pn = {}
        for node in result.demands:
            by_pn.setdefault(node.material_no, []).append(node)

        # 成品：投产 10
        self.assertAlmostEqual(sum(n.demand_qty for n in by_pn["MODULE"]), 10.0)
        # PCBA：10 × 2 = 20（成品 5 周后投产，PCBA 提前 3 周... 这里只看数量）
        self.assertAlmostEqual(sum(n.demand_qty for n in by_pn["PCBA"]), 20.0)
        # CAP：20 × 10 × 1.02 = 204
        self.assertAlmostEqual(sum(n.demand_qty for n in by_pn["CAP"]), 204.0)
        # RES：20 × 20 = 400
        self.assertAlmostEqual(sum(n.demand_qty for n in by_pn["RES"]), 400.0)

    # ---------------------------------------------------------- 制程偏移
    def test_routing_offsets(self):
        """按规划书 5.2 规则 2 正向累计：下阶投产日 = 上阶投产日 + 上阶周期。

        制程表里「上阶」在时间上更早（产出即下阶投产）：
        - PCBA 是最上阶（prev 为空）→ 绝对偏移 0
        - Module 的上阶是 PCBA，周期 3 周 → 绝对偏移 3

        而成品在链末端，所以相对展开时取相邻两层之差（子−父），恒为负：
        - Module 相对 0（对齐投产计划周）
        - PCBA 相对 −3（必须提前 3 周做好）
        """
        chain = self.book.chain("P1")
        self.assertEqual(chain.offsets.get("PCBA"), 0.0)
        self.assertEqual(chain.offsets.get("Module"), 3.0)

        expander = Expander(self.data, self.book, self.cfg)
        # 子件相对父件：PCBA 相对 MODULE 应提前 3 周
        self.assertEqual(expander._relative_offset("P1", "MODULE", "PCBA"), -3.0)
        # 外购件无制程 → 与父件同周到料
        self.assertEqual(expander._relative_offset("P1", "PCBA", "CAP"), 0.0)

    # ---------------------------------------------------------- 净需求
    def test_netting(self):
        expander = Expander(self.data, self.book, self.cfg)
        expansion = expander.expand()
        pool = build_pool(self.data, self.cfg)
        netting = Netter(self.data, pool, self.cfg).run(expansion.demands)

        # CAP/RES/PCBA 被倒推到计划期前 → 不参与扣减；成品 MODULE 在 W0 才扣减
        caps = [r for r in netting.rows if r.material_no == "CAP" and r.gross_req_qty > 0]
        ress = [r for r in netting.rows if r.material_no == "RES" and r.gross_req_qty > 0]
        self.assertFalse(caps, "计划期外子件需求不应进入净需求")
        self.assertFalse(ress, "计划期外子件需求不应进入净需求")

        mod = [r for r in netting.rows if r.material_no == "MODULE" and r.gross_req_qty > 0]
        self.assertEqual(len(mod), 1)
        self.assertEqual(mod[0].week_start, W0)

        out = build_outputs(
            self.data, self.book, self.cfg, expansion.demands,
            netting, expansion.missing_bom, expander.alt_skipped,
        )
        overdue = [e for e in out.exceptions if e.exception_code == "需求逾期"]
        mats = {e.material_no for e in overdue}
        self.assertTrue({"CAP", "RES", "PCBA"}.issubset(mats))

    def test_round_to_moq(self):
        self.assertEqual(round_to_moq(0, 100), 0.0)
        self.assertEqual(round_to_moq(150, 100), 200.0)
        self.assertEqual(round_to_moq(50, 100), 100.0)
        self.assertEqual(round_to_moq(123, 0, 25), 125.0)
        self.assertEqual(round_to_moq(123, 0, 0), 123.0)

    # ---------------------------------------------------------- 建议
    def test_suggestions(self):
        # 投产周后移，使制程倒推后的子件需求落在计划期内（否则只出「需求逾期」例外）
        data = _data()
        data.plans[0].week_start = W0 + _dt.timedelta(weeks=3)
        build_indexes(data)
        expander = Expander(data, self.book, self.cfg)
        expansion = expander.expand()
        pool = build_pool(data, self.cfg)
        netting = Netter(data, pool, self.cfg).run(expansion.demands)
        out = build_outputs(data, self.book, self.cfg, expansion.demands,
                            netting, expansion.missing_bom, expander.alt_skipped)

        cap_buys = [p for p in out.purchases if p.material_no == "CAP"]
        self.assertTrue(cap_buys, "电容缺料应产生采购建议")
        # 交期 14+3=17 天 → 3 周
        first = cap_buys[0]
        self.assertEqual((first.required_week - first.suggest_week).days, 21)

        # 自制件出生产建议
        makes = {p.material_no for p in out.productions}
        self.assertTrue(makes, "自制件缺料应产生生产建议")

        # 电阻没有交期 → 例外信息里要有「缺提前期」
        codes = {e.exception_code for e in out.exceptions}
        self.assertIn("缺提前期", codes)
        self.assertIn("供应商缺失", codes)

    # ---------------------------------------------------------- 真实用量
    def test_real_usage_qty(self):
        from mrp.bom_rules import real_usage_qty

        self.assertEqual(real_usage_qty(BomLink("P", "A", "X", "V1", 3.0, 0.0)), 3.0)
        alt = BomLink("P", "A", "Y", "V1", 5.0, 0.0, alt_group="G", alt_priority=1)
        self.assertEqual(real_usage_qty(alt), 5.0)
        alt2 = BomLink("P", "A", "Z", "V1", 5.0, 0.0, alt_group="G", alt_priority=2)
        self.assertEqual(real_usage_qty(alt2), 0.0)

    # ---------------------------------------------------------- BOM 细需求
    def test_bom_fine_demand_stage_expansion(self):
        from mrp.bom_fine_demand import expand_from_rough_rows
        from mrp.readers import BomLink, build_indexes
        from mrp.rough_demand import DemandRow

        data = InputData()
        data.bom = [
            BomLink("P1", "502-MOD", "CAP", "V1", 2.0, 0.0,
                    pcba_part_no="Module", machine_model="Model,699"),
            BomLink("P1", "502-MOD", "CAP2", "V1", 5.0, 0.0,
                    alt_group="G", alt_priority=2,
                    pcba_part_no="Module", machine_model="Model,699"),
            BomLink("P1", "260-BOSA", "LENS", "V1", 1.0, 0.0,
                    pcba_part_no="BOSA", machine_model="Model,699"),
        ]
        build_indexes(data)

        row = PlanRow("p1", "P1", "项目", "1000", "Lab", "Module",
                      0.0, "Plan Input", W0, 10.0)
        rough = []
        for stage, pe, qty in (("Module", "Module", 10.0),
                               ("BOSA", "OB", 20.0),
                               ("BOSA", "OE", 20.0)):
            r = DemandRow(
                version="6+6 组合执行版", project_code="P1", machine_model="699",
                project_name="项目", pc="", level=1, kind="制程需求",
                source_metric="销售预测", source_date=W0, stage=stage,
                process_end_part=pe, process_plant="1000", cycle_weeks=1,
                share=1.0, yield_rate=1.0, parent_qty=10.0, demand_qty=qty,
                demand_date=W0, parent_stage="成品需求",
            )
            rough.append(r)

        out = expand_from_rough_rows(rough, data, warnings=[])
        by_mat = {f.material_no: f for f in out}
        # Module 10 × QtyBom 2 = 20；替代组优先级 2 的 CAP2 真实用量 0 不出
        self.assertIn("CAP", by_mat)
        self.assertEqual(by_mat["CAP"].demand_qty, 20.0)
        self.assertNotIn("CAP2", by_mat)
        # BOSA 同阶段 OB/OE 只展开一次（取量大者），不能 20+20 重复
        self.assertIn("LENS", by_mat)
        self.assertEqual(by_mat["LENS"].demand_qty, 20.0)

    # ---------------------------------------------------------- 替代组
    def test_alt_group_picks_one(self):
        data = _data()
        data.bom.append(BomLink("P1", "PCBA", "CAP2", "V1.0", 10.0, 2.0,
                                alt_group="G1", alt_priority=2))
        # 把原 CAP 也放进同一替代组，优先级 1
        for link in data.bom:
            if link.bom_pn == "CAP":
                link.alt_group = "G1"
                link.alt_priority = 1
        build_indexes(data)

        expander = Expander(data, self.book, self.cfg)
        result = expander.expand()
        pns = {n.material_no for n in result.demands}
        self.assertIn("CAP", pns)
        self.assertNotIn("CAP2", pns, "替代组内只应按优先级取一个料号")
        self.assertTrue(expander.alt_skipped.get("G1"))

    # ---------------------------------------------------------- 缺 BOM
    def test_missing_bom_reported(self):
        data = _data()
        data.plans.append(PlanRow("p2", "P_NO_BOM", "没BOM的项目", "1000", "Lab", "Module",
                                 0.0, "Plan Input", W0, 5.0))
        build_indexes(data)
        expander = Expander(data, self.book, self.cfg)
        result = expander.expand()
        self.assertTrue(any(p == "P_NO_BOM" for p, _n, _q in result.missing_bom))


if __name__ == "__main__":
    unittest.main(verbosity=2)
