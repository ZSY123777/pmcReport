from __future__ import annotations

import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from skills.wms_material_stock import build_wms_material_stock_plan, plan_wms_material_stock


class WmsMaterialStockSkillTest(unittest.TestCase):
    def test_match_keywords(self):
        plan = plan_wms_material_stock("打开 server21 材料库存查询并导出All库存")
        self.assertIsNotNone(plan)
        actions = [s.action for s in plan.steps]
        self.assertIn("wms_login", actions)
        self.assertIn("frame_goto", actions)
        self.assertIn("click_search", actions)
        self.assertIn("require_results_or_finish", actions)
        self.assertIn("click_total_link", actions)
        self.assertIn("download_and_stage", actions)

    def test_material_from_instruction(self):
        plan = plan_wms_material_stock("WMS材料库存 料号：200-1234 导出All库存")
        fill = next(s for s in plan.steps if s.action == "type" and "料号" in (s.description or ""))
        self.assertEqual(fill.text, "200-1234")

    def test_default_plan(self):
        plan = build_wms_material_stock_plan()
        self.assertEqual(len(plan.steps), 15)
        login = next(s for s in plan.steps if s.action == "wms_login")
        self.assertEqual(login.text, "E11073")
        self.assertEqual(login.name, "苏州")
        self.assertTrue(any(s.action == "switch_tab" for s in plan.steps))
        export = next(s for s in plan.steps if s.action == "download_and_stage")
        self.assertEqual(export.text, "导出All库存")
        waits = [s.seconds for s in plan.steps if s.action == "wait"]
        self.assertTrue(all((w or 0) <= 1.0 for w in waits))
        self.assertLessEqual(sum(waits), 3.0)

    def test_ignore_unrelated(self):
        self.assertIsNone(plan_wms_material_stock("打开 SAP 查询销售数据"))


if __name__ == "__main__":
    unittest.main()
