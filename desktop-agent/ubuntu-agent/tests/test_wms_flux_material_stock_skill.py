from __future__ import annotations

import unittest

from skills.wms_flux_material_stock import build_wms_flux_material_stock_plan, plan_wms_flux_material_stock


class TestWmsFluxMaterialStockSkill(unittest.TestCase):
    def test_plan_keywords(self):
        plan = plan_wms_flux_material_stock("执行 wms_flux_material_stock 导出")
        self.assertIsNotNone(plan)
        actions = [s.action for s in plan.steps]
        self.assertIn("flux_open_wms_entry", actions)
        self.assertIn("flux_wms_login", actions)
        self.assertIn("flux_export_and_stage", actions)

    def test_build_defaults(self):
        plan = build_wms_flux_material_stock_plan()
        self.assertEqual(len(plan.steps), 10)
        login = next(s for s in plan.steps if s.action == "flux_wms_login")
        self.assertEqual(login.text, "E265P4")
        self.assertEqual(login.credential_id, "WMS_FLUX_PASSWORD")
        plants = next(s for s in plan.steps if s.action == "flux_query_plants")
        self.assertIn("1000", plants.text or "")
        self.assertIn("5001", plants.text or "")


if __name__ == "__main__":
    unittest.main()
