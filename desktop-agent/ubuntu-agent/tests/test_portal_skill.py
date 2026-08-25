from __future__ import annotations

import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from skills.portal_icord import plan_portal_icord


class PortalSkillTest(unittest.TestCase):
    def test_match_icord(self):
        plan = plan_portal_icord("打开 innolight portal 并点击 iCord")
        self.assertIsNotNone(plan)
        self.assertTrue(any(s.action == "login_if_needed" for s in plan.steps))
        self.assertTrue(any(s.action == "click_text" and s.text == "iCoRD" for s in plan.steps))

    def test_match_workorder_export(self):
        plan = plan_portal_icord("登录 iPortal，进入工单信息（苏州），Excel导出")
        self.assertIsNotNone(plan)
        self.assertTrue(any(s.action == "navigate_menu" for s in plan.steps))
        self.assertTrue(any(s.action == "download_and_stage" for s in plan.steps))
        query_click = next(s for s in plan.steps if "查询" in (s.description or ""))
        self.assertEqual(query_click.action, "click")
        self.assertEqual(query_click.target.type, "selector")
        self.assertIn("清除条件", query_click.target.value or "")

    def test_ignore_unrelated(self):
        self.assertIsNone(plan_portal_icord("打开 SAP 查询销售数据"))


if __name__ == "__main__":
    unittest.main()
